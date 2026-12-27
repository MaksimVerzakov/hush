package io.github.maksimverzakov.hush.audio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import io.github.maksimverzakov.hush.MainActivity
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.audio.dsp.SleepSoundSynthesizer
import io.github.maksimverzakov.hush.audio.timer.SleepTimerEngine
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.formatRemainingTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos

/**
 * Foreground media playback service for Hush.
 *
 * Responsibilities:
 * - Synthesizes and streams continuous, gapless stereo audio via [AudioTrack] on a dedicated
 *   audio-priority thread with a [PowerManager.PARTIAL_WAKE_LOCK] held only while playing.
 * - Immediately mutes and pauses playback when [AudioManager.ACTION_AUDIO_BECOMING_NOISY]
 *   fires (e.g., Bluetooth speaker disconnects) so sound never jumps to the phone speaker.
 * - Keeps audio focus across transient interruptions (`AUDIOFOCUS_LOSS_TRANSIENT`, such as
 *   phone calls) and automatically resumes playback on `AUDIOFOCUS_GAIN`.
 * - Persists selected sound, timer choice, and paused remaining milliseconds via
 *   [HushPreferences] so resuming from the lock screen or a Bluetooth speaker button
 *   restores the exact session even after a long pause or process restart.
 * - Throttles lock-screen notification updates to once per minute while > 60s remain and
 *   switches to 1-second updates during the final 1-minute fade-out.
 */
class HushPlaybackService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val synthesizer = SleepSoundSynthesizer(sampleRate = SAMPLE_RATE)
    private val timerEngine = SleepTimerEngine(clockMs = SystemClock::elapsedRealtime)

    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var preferences: HushPreferences
    private lateinit var artworkRenderer: NotificationArtworkRenderer
    private var wakeLock: PowerManager.WakeLock? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var resumeOnAudioFocusGain: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private var isInForeground: Boolean = false

    private val audioThreadRunning = AtomicBoolean(false)
    @Volatile
    private var immediateSilenceRequested: Boolean = false
    private var audioThread: Thread? = null

    private var selectedSound: SoundType = SoundType.WHITE_NOISE
    private var isPlaying: Boolean = false
    private var lastNotifiedMinuteBucket: Long = -1L
    private var lastNotifiedInFadeWindow: Boolean = false

    @VisibleForTesting
    internal var lastPublishedMetadata: MediaMetadataCompat? = null
        private set

    @VisibleForTesting
    internal var lastPublishedPlaybackState: PlaybackStateCompat? = null
        private set

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPlaying) {
                // Bluetooth speaker disconnected: mute immediately so noise never jumps to phone
                resumeOnAudioFocusGain = false
                pausePlayback(immediateSilence = true)
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnAudioFocusGain = false
                if (isPlaying) {
                    pausePlayback(immediateSilence = false, keepAudioFocus = false)
                } else {
                    abandonAudioFocus()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlaying) {
                    // Keep our place in Android's audio focus queue so we resume when the interruption ends
                    resumeOnAudioFocusGain = true
                    pausePlayback(immediateSilence = false, keepAudioFocus = true)
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                synthesizer.setDuckingGain(DUCKING_GAIN)
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                synthesizer.setDuckingGain(1f)
                if (resumeOnAudioFocusGain && !isPlaying) {
                    resumeOnAudioFocusGain = false
                    promoteToForeground()
                    startPlayback(requestFocus = false)
                }
            }
        }
    }

    private val timerUiTickRunnable = object : Runnable {
        override fun run() {
            if (!isPlaying) return
            if (timerEngine.isExpired()) {
                handleTimerExpired()
                return
            }
            if (timerEngine.option != SleepTimerOption.ENDLESS) {
                publishStateOnly()
                val remSec = timerEngine.currentRemainingSeconds()
                if (remSec != null) {
                    val inFadeWindow = remSec <= SleepTimerOption.FADE_OUT_DURATION_SECONDS
                    val minuteBucket = ceil(remSec / 60.0).toLong()
                    if (inFadeWindow || minuteBucket != lastNotifiedMinuteBucket || lastNotifiedInFadeWindow != inFadeWindow) {
                        lastNotifiedMinuteBucket = minuteBucket
                        lastNotifiedInFadeWindow = inFadeWindow
                        updateMediaSessionAndNotification()
                    }
                }
                mainHandler.postDelayed(this, TIMER_UI_TICK_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)
        preferences = HushPreferences(this)
        artworkRenderer = NotificationArtworkRenderer(this)

        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            WAKELOCK_TAG,
        ).apply {
            setReferenceCounted(false)
        }

        // Always restore persisted sound, timer option, and paused remaining time so Play
        // brings back the exact session even after Android kills a paused process.
        selectedSound = preferences.loadSound()
        synthesizer.setSound(selectedSound)
        val savedTimer = preferences.loadTimerOption()
        val savedRemainingMs = preferences.loadPausedRemainingMs()
        timerEngine.restore(savedTimer, savedRemainingMs)

        createNotificationChannel()
        initMediaSession()
        PlaybackRepository.isServiceActive = true
        publishStateOnly()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            // MediaButtonReceiver starts this service via startForegroundService on API 26+
            if (!isInForeground) {
                promoteToForeground()
            }
            MediaButtonReceiver.handleIntent(mediaSession, intent)
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_PLAY -> {
                intent.getStringExtra(EXTRA_SOUND)
                    ?.let { name -> SoundType.entries.firstOrNull { it.name == name } }
                    ?.let { incomingSound ->
                        selectedSound = incomingSound
                        synthesizer.setSound(incomingSound)
                        preferences.saveSound(incomingSound)
                    }

                intent.getStringExtra(EXTRA_TIMER)
                    ?.let { name -> SleepTimerOption.entries.firstOrNull { it.name == name } }
                    ?.let { incomingTimer ->
                        if (incomingTimer != timerEngine.option) {
                            timerEngine.selectOption(incomingTimer, currentlyPlaying = false)
                            preferences.saveTimerOption(incomingTimer)
                            preferences.savePausedRemainingMs(null)
                        }
                    }

                // Always enter foreground promptly when started via startForegroundService
                resumeOnAudioFocusGain = false
                promoteToForeground()
                startPlayback(requestFocus = true)
            }

            ACTION_PAUSE -> {
                resumeOnAudioFocusGain = false
                pausePlayback(immediateSilence = false, keepAudioFocus = false)
            }

            ACTION_TOGGLE -> {
                resumeOnAudioFocusGain = false
                if (isPlaying) {
                    pausePlayback(immediateSilence = false, keepAudioFocus = false)
                } else {
                    promoteToForeground()
                    startPlayback(requestFocus = true)
                }
            }

            ACTION_SELECT_SOUND -> {
                intent.getStringExtra(EXTRA_SOUND)
                    ?.let { name -> SoundType.entries.firstOrNull { it.name == name } }
                    ?.let { newSound ->
                        selectedSound = newSound
                        synthesizer.setSound(newSound)
                        preferences.saveSound(newSound)
                        publishStateAndNotification()
                    }
            }

            ACTION_PREVIOUS_SOUND -> stepSound(-1)

            ACTION_NEXT_SOUND -> stepSound(1)

            ACTION_SELECT_TIMER -> {
                intent.getStringExtra(EXTRA_TIMER)
                    ?.let { name -> SleepTimerOption.entries.firstOrNull { it.name == name } }
                    ?.let { newTimer ->
                        timerEngine.selectOption(newTimer, currentlyPlaying = isPlaying)
                        preferences.saveTimerOption(newTimer)
                        preferences.savePausedRemainingMs(if (isPlaying) null else timerEngine.currentRemainingMs())
                        synthesizer.setTimerFadeGain(timerEngine.currentFadeGain())
                        resetNotificationThrottle()
                        rescheduleTimerTick()
                        publishStateAndNotification()
                    }
            }

            ACTION_STOP -> {
                resumeOnAudioFocusGain = false
                stopPlaybackAndService()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(timerUiTickRunnable)
        if (isPlaying) {
            timerEngine.onPlaybackPaused()
            preferences.savePausedRemainingMs(timerEngine.currentRemainingMs())
        }
        unregisterNoisyReceiver()
        stopAudioThread(immediateSilence = true)
        abandonAudioFocus()
        releaseWakeLock()
        mediaSession.isActive = false
        mediaSession.release()
        artworkRenderer.clear()
        PlaybackRepository.isServiceActive = false
        PlaybackRepository.update { it.copy(isPlaying = false) }
        super.onDestroy()
    }

    private fun initMediaSession() {
        mediaSession = MediaSessionCompat(this, MEDIA_SESSION_TAG).apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    resumeOnAudioFocusGain = false
                    promoteToForeground()
                    startPlayback(requestFocus = true)
                }

                override fun onPause() {
                    resumeOnAudioFocusGain = false
                    pausePlayback(immediateSilence = false, keepAudioFocus = false)
                }

                override fun onStop() {
                    resumeOnAudioFocusGain = false
                    stopPlaybackAndService()
                }

                override fun onSkipToPrevious() {
                    stepSound(-1)
                }

                override fun onSkipToNext() {
                    stepSound(1)
                }

                override fun onSeekTo(pos: Long) {
                    handleSeekTo(pos)
                }
            })
            setMediaButtonReceiver(
                MediaButtonReceiver.buildMediaButtonPendingIntent(
                    this@HushPlaybackService,
                    PlaybackStateCompat.ACTION_PLAY_PAUSE,
                ),
            )
            setSessionActivity(createOpenAppPendingIntent())
        }
    }

    private fun startPlayback(requestFocus: Boolean) {
        if (isPlaying) {
            publishStateAndNotification()
            return
        }

        if (requestFocus && !hasAudioFocus && !requestAudioFocus()) {
            // Audio focus denied (e.g. active phone call); stay paused cleanly without lying about state
            if (isInForeground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                isInForeground = false
            }
            publishStateAndNotification()
            return
        }

        isPlaying = true
        immediateSilenceRequested = false
        timerEngine.onPlaybackStarted()
        synthesizer.setSound(selectedSound)
        synthesizer.setDuckingGain(1f)
        synthesizer.setTimerFadeGain(timerEngine.currentFadeGain())
        synthesizer.resetEnvelopeForStart()
        synthesizer.setPlaying(true)

        acquireWakeLock()
        registerNoisyReceiver()
        mediaSession.isActive = true

        startAudioThread()
        resetNotificationThrottle()
        rescheduleTimerTick()
        promoteToForeground()
        publishStateAndNotification()
    }

    private fun pausePlayback(immediateSilence: Boolean, keepAudioFocus: Boolean = false) {
        if (!isPlaying) return
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onPlaybackPaused()
        preferences.savePausedRemainingMs(timerEngine.currentRemainingMs())
        unregisterNoisyReceiver()
        stopAudioThread(immediateSilence = immediateSilence)
        if (!keepAudioFocus) {
            abandonAudioFocus()
        }
        releaseWakeLock()

        // Keep lock-screen notification visible (swipeable) so user can tap Play to resume
        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            isInForeground = false
        }
        publishStateAndNotification()
    }

    private fun handleUnexpectedAudioError() {
        if (!isPlaying) return
        resumeOnAudioFocusGain = false
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onPlaybackPaused()
        preferences.savePausedRemainingMs(timerEngine.currentRemainingMs())
        unregisterNoisyReceiver()
        audioThreadRunning.set(false)
        audioThread = null
        abandonAudioFocus()
        releaseWakeLock()

        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            isInForeground = false
        }
        publishStateAndNotification()
    }

    private fun handleTimerExpired() {
        if (!isPlaying) return
        resumeOnAudioFocusGain = false
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onTimerExpired()
        preferences.savePausedRemainingMs(null)
        unregisterNoisyReceiver()
        stopAudioThread(immediateSilence = true)
        abandonAudioFocus()
        releaseWakeLock()

        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        mediaSession.isActive = false
        publishStateOnly()
        stopSelf()
    }

    private fun stopPlaybackAndService() {
        resumeOnAudioFocusGain = false
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onPlaybackPaused()
        preferences.savePausedRemainingMs(timerEngine.currentRemainingMs())
        unregisterNoisyReceiver()
        stopAudioThread(immediateSilence = true)
        abandonAudioFocus()
        releaseWakeLock()

        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        notificationManager.cancel(NOTIFICATION_ID)
        mediaSession.isActive = false
        publishStateOnly()
        stopSelf()
    }

    private fun startAudioThread() {
        if (audioThreadRunning.get()) return
        audioThreadRunning.set(true)

        val thread = Thread(
            {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                runAudioLoop()
            },
            "HushAudioThread",
        )
        audioThread = thread
        thread.start()
    }

    private fun stopAudioThread(immediateSilence: Boolean) {
        immediateSilenceRequested = immediateSilence
        synthesizer.setPlaying(false)
        audioThreadRunning.set(false)
        val thread = audioThread
        audioThread = null
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(AUDIO_THREAD_JOIN_TIMEOUT_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    private fun runAudioLoop() {
        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(FRAMES_PER_CHUNK * BYTES_PER_STEREO_FRAME)

        // ~250ms ring buffer protects against overnight CPU scaling / Bluetooth A2DP jitter
        val targetBufferBytes = maxOf(minBufBytes * 4, SAMPLE_RATE / 4 * BYTES_PER_STEREO_FRAME)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val audioFormat = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(targetBufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: RuntimeException) {
            if (audioThreadRunning.get()) {
                mainHandler.post { handleUnexpectedAudioError() }
            }
            return
        }

        val scratchFloat = FloatArray(FRAMES_PER_CHUNK * 2)
        val pcmBuffer = ShortArray(FRAMES_PER_CHUNK * 2)
        var unexpectedError = false

        try {
            track.setVolume(1f)
            track.play()
            while (audioThreadRunning.get()) {
                if (timerEngine.isExpired()) {
                    synthesizer.setTimerFadeGain(0f)
                    mainHandler.post { handleTimerExpired() }
                    break
                }

                synthesizer.setTimerFadeGain(timerEngine.currentFadeGain())
                synthesizer.renderStereoPcm16(pcmBuffer, FRAMES_PER_CHUNK, scratchFloat)

                val written = track.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    if (audioThreadRunning.get()) {
                        unexpectedError = true
                    }
                    break
                }
            }

            if (!unexpectedError) {
                // Ramp AudioTrack hardware mixer volume smoothly to 0 BEFORE pausing/flushing so the
                // ~250ms ring buffer is never hard-chopped mid-cycle (eliminates sub-bass click/glitch).
                val fadeSteps = if (immediateSilenceRequested) NOISY_FADE_STEPS else GRACEFUL_FADE_STEPS
                val fadeStepMs = if (immediateSilenceRequested) NOISY_FADE_STEP_MS else GRACEFUL_FADE_STEP_MS
                for (step in 1..fadeSteps) {
                    val gain = (0.5 * (1.0 + cos(PI * step.toDouble() / fadeSteps.toDouble()))).toFloat()
                        .coerceIn(0f, 1f)
                    track.setVolume(gain)
                    try {
                        Thread.sleep(fadeStepMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
                track.setVolume(0f)
                try {
                    Thread.sleep(MIXER_SETTLE_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                track.pause()
                track.flush()
            }
        } catch (_: RuntimeException) {
            if (audioThreadRunning.get()) {
                unexpectedError = true
            }
        } finally {
            try {
                track.stop()
            } catch (_: IllegalStateException) {
                // Ignore if already stopped
            }
            track.release()
            if (unexpectedError) {
                mainHandler.post { handleUnexpectedAudioError() }
            }
        }
    }

    private fun resetNotificationThrottle() {
        lastNotifiedMinuteBucket = -1L
        lastNotifiedInFadeWindow = false
    }

    private fun rescheduleTimerTick() {
        mainHandler.removeCallbacks(timerUiTickRunnable)
        if (isPlaying && timerEngine.option != SleepTimerOption.ENDLESS) {
            mainHandler.postDelayed(timerUiTickRunnable, TIMER_UI_TICK_MS)
        }
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        isInForeground = true
    }

    private fun publishStateAndNotification() {
        publishStateOnly()
        updateMediaSessionAndNotification()
    }

    private fun updateMediaSessionAndNotification() {
        updateMediaSessionState()
        notificationManager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun publishStateOnly() {
        PlaybackRepository.set(
            PlaybackSnapshot(
                selectedSound = selectedSound,
                isPlaying = isPlaying,
                selectedTimer = timerEngine.option,
                remainingSeconds = timerEngine.currentRemainingSeconds(),
            ),
        )
    }

    private fun stepSound(delta: Int) {
        val nextSound = selectedSound.stepped(delta)
        selectedSound = nextSound
        synthesizer.setSound(nextSound)
        preferences.saveSound(nextSound)
        publishStateAndNotification()
    }

    @VisibleForTesting
    internal fun handleSeekTo(elapsedMs: Long) {
        if (timerEngine.option == SleepTimerOption.ENDLESS) return
        timerEngine.seekToElapsedMs(elapsedMs)
        preferences.savePausedRemainingMs(
            if (isPlaying) null else timerEngine.currentRemainingMs(),
        )
        synthesizer.setTimerFadeGain(timerEngine.currentFadeGain())
        resetNotificationThrottle()
        rescheduleTimerTick()
        publishStateAndNotification()
    }

    private fun updateMediaSessionState() {
        val soundTitle = getString(selectedSound.notificationLabelRes)
        val statusSubtitle = buildTimerStatusText()
        val artwork = artworkRenderer.getArtwork(selectedSound)
        val totalDurationMs = timerEngine.totalDurationMs()
        val elapsedMs = timerEngine.currentElapsedMs()

        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, soundTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, statusSubtitle)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, soundTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, statusSubtitle)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artwork)
        if (totalDurationMs != null) {
            metadataBuilder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, totalDurationMs)
        }
        val metadata = metadataBuilder.build()
        lastPublishedMetadata = metadata
        mediaSession.setMetadata(metadata)

        var actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT
        if (totalDurationMs != null) {
            actions = actions or PlaybackStateCompat.ACTION_SEEK_TO
        }

        val playbackState = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(
                if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                elapsedMs ?: PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                if (isPlaying) 1f else 0f,
                SystemClock.elapsedRealtime(),
            )
            .build()
        lastPublishedPlaybackState = playbackState
        mediaSession.setPlaybackState(playbackState)
    }

    private fun buildNotification(): Notification {
        val soundTitle = getString(selectedSound.notificationLabelRes)
        val statusSubtitle = buildTimerStatusText()
        val artwork = artworkRenderer.getArtwork(selectedSound)

        val previousAction = NotificationCompat.Action(
            R.drawable.ic_skip_previous,
            getString(R.string.action_previous_sound),
            createServicePendingIntent(ACTION_PREVIOUS_SOUND, REQUEST_CODE_PREVIOUS),
        )
        val toggleAction = if (isPlaying) {
            NotificationCompat.Action(
                R.drawable.ic_pause,
                getString(R.string.action_pause),
                createServicePendingIntent(ACTION_PAUSE, REQUEST_CODE_PAUSE),
            )
        } else {
            NotificationCompat.Action(
                R.drawable.ic_play,
                getString(R.string.action_play),
                createServicePendingIntent(ACTION_PLAY, REQUEST_CODE_PLAY),
            )
        }
        val nextAction = NotificationCompat.Action(
            R.drawable.ic_skip_next,
            getString(R.string.action_next_sound),
            createServicePendingIntent(ACTION_NEXT_SOUND, REQUEST_CODE_NEXT),
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_hush)
            .setLargeIcon(artwork)
            .setContentTitle(soundTitle)
            .setContentText(statusSubtitle)
            .setSubText(getString(R.string.app_name))
            .setContentIntent(createOpenAppPendingIntent())
            .setDeleteIntent(createServicePendingIntent(ACTION_STOP, REQUEST_CODE_STOP))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(previousAction)
            .addAction(toggleAction)
            .addAction(nextAction)
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun buildTimerStatusText(): String {
        val option = timerEngine.option
        val remSec = timerEngine.currentRemainingSeconds()
        return when {
            !isPlaying && option == SleepTimerOption.ENDLESS ->
                getString(R.string.notification_paused_endless)
            !isPlaying && remSec != null ->
                getString(R.string.notification_paused_timer, formatRemainingTime(remSec))
            option == SleepTimerOption.ENDLESS || remSec == null ->
                getString(R.string.timer_endless)
            remSec in 1L..SleepTimerOption.FADE_OUT_DURATION_SECONDS ->
                getString(R.string.notification_fading_out, formatRemainingTime(remSec))
            else -> formatNotificationMinutesLeft(remSec)
        }
    }

    private fun formatNotificationMinutesLeft(remainingSeconds: Long): String {
        val totalMinutes = ceil(remainingSeconds / 60.0).toLong().coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) {
            getString(R.string.notification_hours_minutes_left, hours, minutes)
        } else {
            getString(R.string.notification_minutes_left, minutes)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun createOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createServicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, HushPlaybackService::class.java).setAction(action)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action == ACTION_PLAY) {
            PendingIntent.getForegroundService(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getService(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    private fun requestAudioFocus(): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
            .build()
        audioFocusRequest = request
        val granted = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        try {
            unregisterReceiver(noisyReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        noisyReceiverRegistered = false
    }

    private fun acquireWakeLock() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) {
            lock.acquire()
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) {
            lock.release()
        }
    }

    companion object {
        private const val SAMPLE_RATE = SleepSoundSynthesizer.DEFAULT_SAMPLE_RATE
        private const val FRAMES_PER_CHUNK = 1_024
        private const val BYTES_PER_STEREO_FRAME = 4 // 2 channels * 16-bit PCM
        private const val GRACEFUL_FADE_STEPS = 18 // 18 * 5ms = 90ms smooth cosine mixer fade-out
        private const val GRACEFUL_FADE_STEP_MS = 5L
        private const val NOISY_FADE_STEPS = 5 // 5 * 3ms = 15ms ultra-fast clickless mute on BT disconnect
        private const val NOISY_FADE_STEP_MS = 3L
        private const val MIXER_SETTLE_MS = 20L
        private const val AUDIO_THREAD_JOIN_TIMEOUT_MS = 600L
        private const val TIMER_UI_TICK_MS = 1_000L
        private const val DUCKING_GAIN = 0.25f

        private const val NOTIFICATION_CHANNEL_ID = "hush_playback"
        private const val NOTIFICATION_ID = 1001
        private const val MEDIA_SESSION_TAG = "HushMediaSession"
        private const val WAKELOCK_TAG = "Hush:PlaybackWakeLock"

        private const val REQUEST_CODE_OPEN_APP = 100
        private const val REQUEST_CODE_PLAY = 101
        private const val REQUEST_CODE_PAUSE = 102
        private const val REQUEST_CODE_STOP = 103
        private const val REQUEST_CODE_PREVIOUS = 104
        private const val REQUEST_CODE_NEXT = 105

        const val ACTION_PLAY = "io.github.maksimverzakov.hush.action.PLAY"
        const val ACTION_PAUSE = "io.github.maksimverzakov.hush.action.PAUSE"
        const val ACTION_TOGGLE = "io.github.maksimverzakov.hush.action.TOGGLE"
        const val ACTION_SELECT_SOUND = "io.github.maksimverzakov.hush.action.SELECT_SOUND"
        const val ACTION_PREVIOUS_SOUND = "io.github.maksimverzakov.hush.action.PREVIOUS_SOUND"
        const val ACTION_NEXT_SOUND = "io.github.maksimverzakov.hush.action.NEXT_SOUND"
        const val ACTION_SELECT_TIMER = "io.github.maksimverzakov.hush.action.SELECT_TIMER"
        const val ACTION_STOP = "io.github.maksimverzakov.hush.action.STOP"

        const val EXTRA_SOUND = "extra_sound"
        const val EXTRA_TIMER = "extra_timer"

        fun createPlayIntent(
            context: Context,
            sound: SoundType,
            timer: SleepTimerOption,
        ): Intent = Intent(context, HushPlaybackService::class.java).apply {
            action = ACTION_PLAY
            putExtra(EXTRA_SOUND, sound.name)
            putExtra(EXTRA_TIMER, timer.name)
        }

        fun createPauseIntent(context: Context): Intent =
            Intent(context, HushPlaybackService::class.java).setAction(ACTION_PAUSE)

        fun createSelectSoundIntent(context: Context, sound: SoundType): Intent =
            Intent(context, HushPlaybackService::class.java).apply {
                action = ACTION_SELECT_SOUND
                putExtra(EXTRA_SOUND, sound.name)
            }

        fun createSelectTimerIntent(context: Context, timer: SleepTimerOption): Intent =
            Intent(context, HushPlaybackService::class.java).apply {
                action = ACTION_SELECT_TIMER
                putExtra(EXTRA_TIMER, timer.name)
            }
    }
}
