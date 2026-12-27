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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import io.github.maksimverzakov.hush.MainActivity
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.audio.dsp.SleepSoundSynthesizer
import io.github.maksimverzakov.hush.audio.timer.SleepTimerEngine
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.formatRemainingTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos

/**
 * Foreground media playback service for Hush.
 *
 * Responsibilities:
 * - Synthesizes and streams continuous, gapless stereo audio via [AudioTrack] on a dedicated
 *   audio-priority thread with a [PowerManager.PARTIAL_WAKE_LOCK] held only while playing.
 * - Immediately silences and pauses playback when [AudioManager.ACTION_AUDIO_BECOMING_NOISY]
 *   fires (e.g., Bluetooth speaker disconnects) so sound never jumps to the phone speaker.
 * - Runs a monotonic [SleepTimerEngine] with a 1-minute fade-out that stays accurate with the
 *   screen locked or app closed.
 * - Publishes lock-screen media controls and remaining timer readout via [MediaSessionCompat]
 *   and a [MediaStyle] foreground notification.
 */
class HushPlaybackService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val synthesizer = SleepSoundSynthesizer(sampleRate = SAMPLE_RATE)
    private val timerEngine = SleepTimerEngine(clockMs = SystemClock::elapsedRealtime)

    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var preferences: HushPreferences
    private var wakeLock: PowerManager.WakeLock? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered: Boolean = false
    private var isInForeground: Boolean = false

    private val audioThreadRunning = AtomicBoolean(false)
    @Volatile
    private var immediateSilenceRequested: Boolean = false
    private var audioThread: Thread? = null

    private var selectedSound: SoundType = SoundType.WHITE_NOISE
    private var isPlaying: Boolean = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPlaying) {
                // Bluetooth speaker disconnected: silence immediately so noise never jumps to phone
                pausePlayback(immediateSilence = true)
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (isPlaying) {
                    pausePlayback(immediateSilence = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                synthesizer.setDuckingGain(DUCKING_GAIN)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                synthesizer.setDuckingGain(1f)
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
                publishStateAndNotification()
                mainHandler.postDelayed(this, TIMER_UI_TICK_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)
        preferences = HushPreferences(this)

        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            WAKELOCK_TAG,
        ).apply {
            setReferenceCounted(false)
        }

        val currentSnapshot = PlaybackRepository.snapshot.value
        selectedSound = currentSnapshot.selectedSound
        synthesizer.setSound(selectedSound)
        if (currentSnapshot.selectedTimer != SleepTimerOption.ENDLESS) {
            timerEngine.selectOption(currentSnapshot.selectedTimer, currentlyPlaying = false)
        }

        createNotificationChannel()
        initMediaSession()
        PlaybackRepository.isServiceActive = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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
                        }
                    }

                // Always enter foreground promptly when started via startForegroundService
                promoteToForeground()
                startPlayback()
            }

            ACTION_PAUSE -> {
                pausePlayback(immediateSilence = false)
            }

            ACTION_TOGGLE -> {
                if (isPlaying) {
                    pausePlayback(immediateSilence = false)
                } else {
                    promoteToForeground()
                    startPlayback()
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

            ACTION_SELECT_TIMER -> {
                intent.getStringExtra(EXTRA_TIMER)
                    ?.let { name -> SleepTimerOption.entries.firstOrNull { it.name == name } }
                    ?.let { newTimer ->
                        timerEngine.selectOption(newTimer, currentlyPlaying = isPlaying)
                        synthesizer.setTimerFadeGain(timerEngine.currentFadeGain())
                        rescheduleTimerTick()
                        publishStateAndNotification()
                    }
            }

            ACTION_STOP -> {
                stopPlaybackAndService()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(timerUiTickRunnable)
        unregisterNoisyReceiver()
        stopAudioThread(immediateSilence = true)
        abandonAudioFocus()
        releaseWakeLock()
        mediaSession.isActive = false
        mediaSession.release()
        PlaybackRepository.isServiceActive = false
        PlaybackRepository.update { it.copy(isPlaying = false) }
        super.onDestroy()
    }

    private fun initMediaSession() {
        mediaSession = MediaSessionCompat(this, MEDIA_SESSION_TAG).apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    promoteToForeground()
                    startPlayback()
                }

                override fun onPause() {
                    pausePlayback(immediateSilence = false)
                }

                override fun onStop() {
                    stopPlaybackAndService()
                }
            })
            setSessionActivity(createOpenAppPendingIntent())
        }
    }

    private fun startPlayback() {
        if (isPlaying) {
            publishStateAndNotification()
            return
        }

        if (!requestAudioFocus()) {
            // Audio focus denied (e.g. active phone call); cleanly exit foreground
            stopPlaybackAndService()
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
        rescheduleTimerTick()
        promoteToForeground()
        publishStateAndNotification()
    }

    private fun pausePlayback(immediateSilence: Boolean) {
        if (!isPlaying) return
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onPlaybackPaused()
        unregisterNoisyReceiver()
        stopAudioThread(immediateSilence = immediateSilence)
        abandonAudioFocus()
        releaseWakeLock()

        // Keep lock-screen notification visible (swipeable) so user can tap Play to resume
        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            isInForeground = false
        }
        publishStateAndNotification()
    }

    private fun handleTimerExpired() {
        if (!isPlaying) return
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onTimerExpired()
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
        isPlaying = false
        mainHandler.removeCallbacks(timerUiTickRunnable)
        timerEngine.onPlaybackPaused()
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

        val track = AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(targetBufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val scratchFloat = FloatArray(FRAMES_PER_CHUNK * 2)
        val pcmBuffer = ShortArray(FRAMES_PER_CHUNK * 2)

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
                    break
                }
            }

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
            // Brief settle margin so AudioFlinger finishes ramping the mixer output to exact zero
            try {
                Thread.sleep(MIXER_SETTLE_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            track.pause()
            track.flush()
        } catch (_: IllegalStateException) {
            // AudioTrack may throw if audio server resets; service will stay stable
        } finally {
            try {
                track.stop()
            } catch (_: IllegalStateException) {
                // Ignore if already stopped
            }
            track.release()
        }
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

    private fun updateMediaSessionState() {
        val soundTitle = getString(selectedSound.labelRes)
        val statusSubtitle = buildTimerStatusText()

        val metadata = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, soundTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, statusSubtitle)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, soundTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, statusSubtitle)
            .build()
        mediaSession.setMetadata(metadata)

        val playbackState = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                    PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_STOP,
            )
            .setState(
                if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                if (isPlaying) 1f else 0f,
            )
            .build()
        mediaSession.setPlaybackState(playbackState)
    }

    private fun buildNotification(): Notification {
        val soundTitle = getString(selectedSound.labelRes)
        val statusSubtitle = buildTimerStatusText()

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

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_hush)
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
            .addAction(toggleAction)
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0),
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
            else ->
                getString(R.string.timer_remaining_label, formatRemainingTime(remSec))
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
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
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

        const val ACTION_PLAY = "io.github.maksimverzakov.hush.action.PLAY"
        const val ACTION_PAUSE = "io.github.maksimverzakov.hush.action.PAUSE"
        const val ACTION_TOGGLE = "io.github.maksimverzakov.hush.action.TOGGLE"
        const val ACTION_SELECT_SOUND = "io.github.maksimverzakov.hush.action.SELECT_SOUND"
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
