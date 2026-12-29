package io.github.maksimverzakov.hush.audio.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.media.session.MediaButtonReceiver
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSystemClock

/**
 * Verifies HushPreferences and HushPlaybackService lifecycle:
 * - Persisting sound, timer, and paused remaining time across service/process restarts
 * - Auto-resuming after transient audio focus loss (phone call / brief interruption)
 * - Immediate pause & wake-lock release on Bluetooth disconnect (`ACTION_AUDIO_BECOMING_NOISY`)
 * - Lock-screen notification metadata & minute-throttled countdown formatting
 */
@RunWith(RobolectricTestRunner::class)
class HushPlaybackServiceTest {

    private lateinit var context: Context
    private var serviceController: ServiceController<HushPlaybackService>? = null

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PlaybackRepository.set(PlaybackSnapshot())
        PlaybackRepository.isServiceActive = false
        val audioManager = context.getSystemService(AudioManager::class.java)
        shadowOf(audioManager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    @After
    fun tearDown() {
        serviceController?.destroy()
        serviceController = null
        PlaybackRepository.set(PlaybackSnapshot())
        PlaybackRepository.isServiceActive = false
    }

    @Test
    fun preferencesPersistSoundTimerRemainingAndVisualBackgroundWithSafeDefaults() {
        val prefs = HushPreferences(context)
        assertEquals(SoundType.WHITE_NOISE, prefs.loadSound())
        assertEquals(SleepTimerOption.THIRTY_MINUTES, prefs.loadTimerOption())
        assertEquals(null, prefs.loadPausedRemainingMs())
        assertTrue(prefs.loadVisualBackgroundEnabled())

        prefs.saveTimerOption(SleepTimerOption.ENDLESS)
        assertEquals(SleepTimerOption.ENDLESS, prefs.loadTimerOption())

        prefs.saveSound(SoundType.WOMB)
        prefs.saveTimerOption(SleepTimerOption.THIRTY_MINUTES)
        prefs.savePausedRemainingMs(1_719_000L)
        prefs.saveVisualBackgroundEnabled(false)

        val reloaded = HushPreferences(context)
        assertEquals(SoundType.WOMB, reloaded.loadSound())
        assertEquals(SleepTimerOption.THIRTY_MINUTES, reloaded.loadTimerOption())
        assertEquals(1_719_000L, reloaded.loadPausedRemainingMs())
        assertFalse(reloaded.loadVisualBackgroundEnabled())
    }

    @Test
    fun controllerIdleLaunchRestoresSavedTimerPresetFullDurationAndPausedRemaining() {
        val prefs = HushPreferences(context)
        prefs.saveSound(SoundType.RAIN)
        prefs.saveTimerOption(SleepTimerOption.ONE_HOUR)
        prefs.savePausedRemainingMs(null)

        val freshController = ServicePlaybackController(context)
        assertEquals(SoundType.RAIN, freshController.snapshot.value.selectedSound)
        assertEquals(SleepTimerOption.ONE_HOUR, freshController.snapshot.value.selectedTimer)
        assertEquals(3_600L, freshController.snapshot.value.remainingSeconds)

        // When paused mid-countdown before process restart, idle launch restores remaining time
        PlaybackRepository.set(PlaybackSnapshot())
        prefs.savePausedRemainingMs(1_080_000L)
        val resumedController = ServicePlaybackController(context)
        assertEquals(SleepTimerOption.ONE_HOUR, resumedController.snapshot.value.selectedTimer)
        assertEquals(1_080L, resumedController.snapshot.value.remainingSeconds)
    }

    @Test
    fun playActionStartsForegroundPublishesLockScreenNotificationAndAcquiresWakeLock() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.BROWN_NOISE,
                timer = SleepTimerOption.TWO_HOURS,
            ),
            0,
            1,
        )

        val snapshot = PlaybackRepository.snapshot.value
        assertTrue("Service should report active playback", snapshot.isPlaying)
        assertEquals(SoundType.BROWN_NOISE, snapshot.selectedSound)
        assertEquals(SleepTimerOption.TWO_HOURS, snapshot.selectedTimer)
        assertNotNull(snapshot.remainingSeconds)
        assertTrue(PlaybackRepository.isServiceActive)

        val notification = latestPostedNotification()
        assertEquals("Brown noise", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("2 hours", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertNotNull("Expected the pixel picture of the sound", notification.getLargeIcon())
        assertEquals("Expected Prev, Play/Pause, Next notification actions", 3, notification.actions?.size)

        val metadata = service.lastPublishedMetadata
        assertNotNull("Expected MediaMetadata on session", metadata)
        assertEquals("Brown noise", metadata!!.getString(MediaMetadataCompat.METADATA_KEY_TITLE))
        assertEquals("2 hours", metadata.getString(MediaMetadataCompat.METADATA_KEY_ARTIST))
        assertNotNull(
            "Expected the pixel picture of the sound",
            metadata.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART),
        )
        assertEquals(
            SleepTimerOption.TWO_HOURS.durationSeconds!! * 1_000L,
            metadata.getLong(MediaMetadataCompat.METADATA_KEY_DURATION),
        )

        val playbackState = service.lastPublishedPlaybackState
        assertNotNull("Expected PlaybackState on session", playbackState)
        assertTrue(
            "Expected ACTION_SKIP_TO_PREVIOUS",
            (playbackState!!.actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS) != 0L,
        )
        assertTrue(
            "Expected ACTION_SKIP_TO_NEXT",
            (playbackState.actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT) != 0L,
        )
        assertTrue(
            "Expected ACTION_SEEK_TO for timed wave progress",
            (playbackState.actions and PlaybackStateCompat.ACTION_SEEK_TO) != 0L,
        )
        assertEquals(PlaybackStateCompat.STATE_PLAYING, playbackState.state)
        assertTrue("Expected non-negative elapsed position", playbackState.position >= 0L)

        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull("Expected PARTIAL_WAKE_LOCK while playing", wakeLock)
        assertTrue("WakeLock must be held while actively playing", wakeLock!!.isHeld)
    }

    @Test
    fun transientAudioFocusLossPausesAndAutomaticallyResumesOnGain() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.RAIN,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )
        assertTrue(PlaybackRepository.snapshot.value.isPlaying)

        val audioManager = context.getSystemService(AudioManager::class.java)
        val focusListener = shadowOf(audioManager).lastAudioFocusRequest.listener
        assertNotNull("Expected audio focus listener to be registered", focusListener)

        // Simulate brief 3-second interruption (phone call / navigation prompt)
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Should pause during transient interruption", PlaybackRepository.snapshot.value.isPlaying)

        // Interruption ends -> Android sends AUDIOFOCUS_GAIN -> playback MUST resume automatically
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Should automatically resume on AUDIOFOCUS_GAIN", PlaybackRepository.snapshot.value.isPlaying)
    }

    @Test
    fun processDeathThenNotificationPlayRestoresSavedSoundTimerAndRemainingTime() {
        // Persist Rain + 30 min timer with 28:39 (1,719,000 ms) remaining before process death
        val prefs = HushPreferences(context)
        prefs.saveSound(SoundType.RAIN)
        prefs.saveTimerOption(SleepTimerOption.THIRTY_MINUTES)
        prefs.savePausedRemainingMs(1_719_000L)

        // Simulate fresh service startup after process kill with bare ACTION_PLAY (like tapping Play on notification)
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_PLAY),
            0,
            1,
        )

        val snapshot = PlaybackRepository.snapshot.value
        assertTrue(snapshot.isPlaying)
        assertEquals(SoundType.RAIN, snapshot.selectedSound)
        assertEquals(SleepTimerOption.THIRTY_MINUTES, snapshot.selectedTimer)
        val remaining = snapshot.remainingSeconds ?: 0L
        assertTrue(
            "Expected restored remaining time near 1719s (not reset to 1800s), got $remaining",
            remaining in 1_715L..1_719L,
        )
    }

    @Test
    fun bluetoothBecomingNoisyBroadcastImmediatelyPausesAndReleasesWakeLock() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.RAIN,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )
        assertTrue(PlaybackRepository.snapshot.value.isPlaying)

        // Simulate JBL Bluetooth speaker disconnecting / powering off
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(
            "Playback must pause immediately when Bluetooth speaker disconnects",
            PlaybackRepository.snapshot.value.isPlaying,
        )

        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull(wakeLock)
        assertFalse("WakeLock must be released on Bluetooth disconnect pause", wakeLock!!.isHeld)

        val notification = latestPostedNotification()
        assertEquals("Rain", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Endless", notification.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun switchingSoundAndTimerWhilePlayingUpdatesNotificationAndState() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.WHITE_NOISE,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )

        service.onStartCommand(
            HushPlaybackService.createSelectSoundIntent(context, SoundType.WOMB),
            0,
            2,
        )
        service.onStartCommand(
            HushPlaybackService.createSelectTimerIntent(context, SleepTimerOption.THIRTY_MINUTES),
            0,
            3,
        )

        val snapshot = PlaybackRepository.snapshot.value
        assertTrue(snapshot.isPlaying)
        assertEquals(SoundType.WOMB, snapshot.selectedSound)
        assertEquals(SleepTimerOption.THIRTY_MINUTES, snapshot.selectedTimer)

        val notification = latestPostedNotification()
        assertEquals("Womb", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("30 min", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(
            SleepTimerOption.THIRTY_MINUTES.durationSeconds!! * 1_000L,
            service.lastPublishedMetadata!!.getLong(MediaMetadataCompat.METADATA_KEY_DURATION),
        )
    }

    @Test
    fun previousAndNextActionsCycleSoundsCircularlyWithFullNotificationNames() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.WHITE_NOISE,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )
        assertEquals("White noise", latestPostedNotification().extras.getString(Notification.EXTRA_TITLE))

        // Endless timer omits duration and seek action so no fake progress bar is shown
        assertEquals(0L, service.lastPublishedMetadata!!.getLong(MediaMetadataCompat.METADATA_KEY_DURATION))
        assertEquals(
            0L,
            service.lastPublishedPlaybackState!!.actions and PlaybackStateCompat.ACTION_SEEK_TO,
        )

        // Previous from White noise wraps circularly to Plane
        service.onStartCommand(
            Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_PREVIOUS_SOUND),
            0,
            2,
        )
        assertEquals(SoundType.PLANE, PlaybackRepository.snapshot.value.selectedSound)
        assertEquals("Plane", latestPostedNotification().extras.getString(Notification.EXTRA_TITLE))

        // Next from Plane wraps back to White noise, then Pink noise, then Brown noise
        service.onStartCommand(
            Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_NEXT_SOUND),
            0,
            3,
        )
        assertEquals(SoundType.WHITE_NOISE, PlaybackRepository.snapshot.value.selectedSound)
        assertEquals("White noise", latestPostedNotification().extras.getString(Notification.EXTRA_TITLE))

        service.onStartCommand(
            Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_NEXT_SOUND),
            0,
            4,
        )
        assertEquals(SoundType.PINK_NOISE, PlaybackRepository.snapshot.value.selectedSound)
        assertEquals("Pink noise", latestPostedNotification().extras.getString(Notification.EXTRA_TITLE))

        service.onStartCommand(
            Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_NEXT_SOUND),
            0,
            5,
        )
        assertEquals(SoundType.BROWN_NOISE, PlaybackRepository.snapshot.value.selectedSound)
        assertEquals("Brown noise", latestPostedNotification().extras.getString(Notification.EXTRA_TITLE))

        // Short in-app labels stay concise while notification labels keep "noise"
        assertEquals("White", context.getString(SoundType.WHITE_NOISE.labelRes))
        assertEquals("Pink", context.getString(SoundType.PINK_NOISE.labelRes))
        assertEquals("Brown", context.getString(SoundType.BROWN_NOISE.labelRes))
    }

    @Test
    fun seekingTimedPlaybackUpdatesRemainingCountdownAndPlaybackPosition() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.RAIN,
                timer = SleepTimerOption.THIRTY_MINUTES,
            ),
            0,
            1,
        )

        // Scrub to 20 minutes elapsed (10 minutes remaining)
        service.handleSeekTo(20L * 60L * 1_000L)

        val remaining = PlaybackRepository.snapshot.value.remainingSeconds ?: 0L
        assertTrue("Expected ~600s remaining after seek, got $remaining", remaining in 598L..600L)
        val position = service.lastPublishedPlaybackState!!.position
        assertTrue("Expected ~1,200,000ms playback position, got $position", position in 1_199_000L..1_201_000L)
        assertEquals("30 min", latestPostedNotification().extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun stopActionStopsPlaybackAndReleasesWakeLock() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.FAN,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )

        service.onStartCommand(
            Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_STOP),
            0,
            2,
        )

        assertFalse(PlaybackRepository.snapshot.value.isPlaying)
        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull(wakeLock)
        assertFalse("WakeLock must be released on stop", wakeLock!!.isHeld)
        assertTrue("Service should stop itself on ACTION_STOP", shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun audioFocusDeniedStaysPausedAndDoesNotHoldWakeLock() {
        val audioManager = context.getSystemService(AudioManager::class.java)
        shadowOf(audioManager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.WHITE_NOISE,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )

        assertFalse("Playback must remain paused when audio focus is denied", PlaybackRepository.snapshot.value.isPlaying)
        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertTrue("WakeLock must not be held when audio focus is denied", wakeLock == null || !wakeLock.isHeld)
    }

    @Test
    fun permanentAudioFocusLossDoesNotAutoResumeOnSubsequentGain() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.PINK_NOISE,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )
        assertTrue(PlaybackRepository.snapshot.value.isPlaying)

        val audioManager = context.getSystemService(AudioManager::class.java)
        val focusListener = shadowOf(audioManager).lastAudioFocusRequest.listener

        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Permanent focus loss must pause playback", PlaybackRepository.snapshot.value.isPlaying)
        assertFalse("WakeLock must be released on permanent focus loss", ShadowPowerManager.getLatestWakeLock()!!.isHeld)

        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Permanent focus loss must not auto-resume on later gain", PlaybackRepository.snapshot.value.isPlaying)
    }

    @Test
    fun manualPauseDuringTransientFocusLossCancelsAutoResume() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.CAR,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )
        val audioManager = context.getSystemService(AudioManager::class.java)
        val focusListener = shadowOf(audioManager).lastAudioFocusRequest.listener

        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(PlaybackRepository.snapshot.value.isPlaying)

        service.onStartCommand(HushPlaybackService.createPauseIntent(context), 0, 2)
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(
            "Manual pause during transient focus loss must prevent auto-resume",
            PlaybackRepository.snapshot.value.isPlaying,
        )
    }

    @Test
    fun transientCanDuckKeepsPlaybackActiveThroughGain() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.PLANE,
                timer = SleepTimerOption.ENDLESS,
            ),
            0,
            1,
        )
        val audioManager = context.getSystemService(AudioManager::class.java)
        val focusListener = shadowOf(audioManager).lastAudioFocusRequest.listener

        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Ducking should keep playback active", PlaybackRepository.snapshot.value.isPlaying)

        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(PlaybackRepository.snapshot.value.isPlaying)
    }

    @Test
    fun pauseActionPreservesRemainingTimeAndReleasesWakeLock() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.RAIN,
                timer = SleepTimerOption.THIRTY_MINUTES,
            ),
            0,
            1,
        )
        service.handleSeekTo(5L * 60L * 1_000L)

        service.onStartCommand(HushPlaybackService.createPauseIntent(context), 0, 2)

        assertFalse(PlaybackRepository.snapshot.value.isPlaying)
        assertFalse("WakeLock must be released on pause", ShadowPowerManager.getLatestWakeLock()!!.isHeld)
        val savedRemainingMs = HushPreferences(context).loadPausedRemainingMs()
        assertNotNull("Paused remaining countdown should be persisted", savedRemainingMs)
        assertTrue(
            "Expected ~25 min remaining saved, got $savedRemainingMs",
            savedRemainingMs!! in (24L * 60L * 1_000L)..(25L * 60L * 1_000L),
        )
    }

    @Test
    fun quickPauseAndPlayKeepsPlayingOnOneAudioThread() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()
        val play = HushPlaybackService.createPlayIntent(context, SoundType.RAIN, SleepTimerOption.ENDLESS)

        service.onStartCommand(play, 0, 1)
        repeat(3) {
            service.onStartCommand(HushPlaybackService.createPauseIntent(context), 0, 2)
            assertFalse(PlaybackRepository.snapshot.value.isPlaying)
            service.onStartCommand(play, 0, 3)
            assertTrue(PlaybackRepository.snapshot.value.isPlaying)
        }

        // The paused threads fade out and end by themselves. Only the last one goes on.
        val deadline = System.nanoTime() + 5_000_000_000L
        while (audioThreads().size > 1 && System.nanoTime() < deadline) Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, audioThreads().size)
        assertTrue(PlaybackRepository.snapshot.value.isPlaying)

        service.onStartCommand(Intent(context, HushPlaybackService::class.java).setAction(HushPlaybackService.ACTION_STOP), 0, 4)
        assertEquals("Stop returns only when the sound is gone", 0, audioThreads().size)
    }

    @Test
    fun pauseFadesOutSoftlyAndPlayDuringTheFadeKeepsTheSameSound() {
        val service = playingService()
        val thread = audioThreads().single()

        service.onStartCommand(HushPlaybackService.createPauseIntent(context), 0, 2)
        assertFalse(PlaybackRepository.snapshot.value.isPlaying)
        Thread.sleep(500)
        assertEquals("The sound should still be fading", listOf(thread), audioThreads())

        service.onStartCommand(HushPlaybackService.createPlayIntent(context, SoundType.RAIN, SleepTimerOption.ENDLESS), 0, 3)
        Thread.sleep(2_000)
        assertEquals("Play should bring the same sound back", listOf(thread), audioThreads())

        service.onStartCommand(HushPlaybackService.createPauseIntent(context), 0, 4)
        thread.join(5_000)
        assertFalse("The sound should end after the fade", thread.isAlive)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Nothing is left to mute", isListeningForDisconnect())
    }

    @Test
    fun speakerDisconnectDuringThePauseFadeSilencesAtOnce() {
        val service = playingService()
        service.onStartCommand(HushPlaybackService.createPauseIntent(context), 0, 2)
        assertTrue(isListeningForDisconnect())

        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("The fade must not move to the phone's speaker", 0, audioThreads().size)
        assertFalse(isListeningForDisconnect())
    }

    @Test
    fun lostAudioFocusSkipsTheSoftFade() {
        playingService()
        val thread = audioThreads().single()
        val request = shadowOf(context.getSystemService(AudioManager::class.java)).lastAudioFocusRequest
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        thread.join(1_000)
        assertFalse("A call must not hear a long fade", thread.isAlive)
    }

    private fun playingService(): HushPlaybackService {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        return controller.get().also {
            it.onStartCommand(HushPlaybackService.createPlayIntent(context, SoundType.RAIN, SleepTimerOption.ENDLESS), 0, 1)
        }
    }

    private fun isListeningForDisconnect() = shadowOf(RuntimeEnvironment.getApplication())
        .registeredReceivers.any { it.intentFilter.hasAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY) }

    private fun audioThreads() = Thread.getAllStackTraces().keys.filter { it.name == "HushAudioThread" && it.isAlive }

    @Test
    fun timerExpiryStopsPlaybackClearsSavedRemainingAndStopsService() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        service.onStartCommand(
            HushPlaybackService.createPlayIntent(
                context = context,
                sound = SoundType.BROWN_NOISE,
                timer = SleepTimerOption.THIRTY_MINUTES,
            ),
            0,
            1,
        )
        assertTrue(PlaybackRepository.snapshot.value.isPlaying)

        // Advance past the 30-minute countdown and flush scheduled UI tick on main looper
        ShadowSystemClock.advanceBy(Duration.ofMinutes(31))
        shadowOf(Looper.getMainLooper()).runToEndOfTasks()

        assertFalse("Playback must stop when timer expires", PlaybackRepository.snapshot.value.isPlaying)
        assertEquals(
            "Expired timer should reset to preset duration for next session",
            SleepTimerOption.THIRTY_MINUTES.durationSeconds,
            PlaybackRepository.snapshot.value.remainingSeconds,
        )
        assertNull(
            "Paused remaining time must be cleared after clean timer expiry",
            HushPreferences(context).loadPausedRemainingMs(),
        )
        assertFalse("WakeLock must be released on timer expiry", ShadowPowerManager.getLatestWakeLock()!!.isHeld)
        assertTrue("Service should stop itself after timer expiry", shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun mediaButtonColdStartPauseDoesNotTrapServiceInForeground() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()

        val pauseButtonIntent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
        service.onStartCommand(pauseButtonIntent, 0, 1)
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(PlaybackRepository.snapshot.value.isPlaying)
        assertTrue(
            "Cold-start PAUSE media button should stop service instead of staying in foreground",
            shadowOf(service).isStoppedBySelf,
        )
    }

    @Test
    fun speakerPlayButtonStartsPlaybackAfterAndroidStoppedThePausedService() {
        val playKeys = listOf(
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK,
        )
        for (keyCode in playKeys) {
            val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
            serviceController = controller
            val service = controller.get()

            // One button press arrives as a key press and a key release
            for ((index, keyAction) in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).withIndex()) {
                val buttonIntent = Intent(Intent.ACTION_MEDIA_BUTTON)
                    .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(keyAction, keyCode))
                service.onStartCommand(buttonIntent, 0, index + 1)
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

            assertTrue("Key $keyCode should start playback", PlaybackRepository.snapshot.value.isPlaying)
            assertFalse("Key $keyCode must not stop the service", shadowOf(service).isStoppedBySelf)
            controller.destroy()
            serviceController = null
        }
    }

    @Test
    fun speakerButtonReceiverCarriesNoFixedKey() {
        serviceController = Robolectric.buildService(HushPlaybackService::class.java).create()

        // A key stored here would replace the real one, turning one press into Play then Pause
        val fixedKeyIntent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
        assertNull(
            PendingIntent.getBroadcast(
                context,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                fixedKeyIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_MUTABLE,
            ),
        )
    }

    @Test
    fun mediaSessionCallbackHandlesPlaySkipSeekPauseAndStop() {
        val controller = Robolectric.buildService(HushPlaybackService::class.java).create()
        serviceController = controller
        val service = controller.get()
        val callback = service.mediaSessionCallback

        // Initial playback state must already expose media actions on cold start
        val initialActions = service.lastPublishedPlaybackState?.actions ?: 0L
        assertTrue(
            "Cold-start MediaSession must advertise ACTION_PLAY",
            (initialActions and PlaybackStateCompat.ACTION_PLAY) != 0L,
        )

        callback.onPlay()
        assertTrue("onPlay should start playback", PlaybackRepository.snapshot.value.isPlaying)

        callback.onSkipToNext()
        assertEquals(SoundType.PINK_NOISE, PlaybackRepository.snapshot.value.selectedSound)

        callback.onSkipToPrevious()
        assertEquals(SoundType.WHITE_NOISE, PlaybackRepository.snapshot.value.selectedSound)

        service.onStartCommand(
            HushPlaybackService.createSelectTimerIntent(context, SleepTimerOption.THIRTY_MINUTES),
            0,
            2,
        )
        callback.onSeekTo(10L * 60L * 1_000L)
        val remaining = PlaybackRepository.snapshot.value.remainingSeconds ?: 0L
        assertTrue("Expected ~20 min remaining after seek, got $remaining", remaining in 1_198L..1_200L)

        callback.onPause()
        assertFalse("onPause should pause playback", PlaybackRepository.snapshot.value.isPlaying)

        callback.onStop()
        assertTrue("onStop should stop service", shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun servicePlaybackControllerDispatchesOnlyWhenServiceActiveOrOnPlay() {
        val app = RuntimeEnvironment.getApplication()
        val shadowApp = shadowOf(app)
        val controller = ServicePlaybackController(context)

        // Idle: sound & timer selections persist locally without starting the service
        controller.selectSound(SoundType.FAN)
        controller.selectTimer(SleepTimerOption.FOUR_HOURS)
        assertNull(shadowApp.nextStartedService)
        assertEquals(SoundType.FAN, HushPreferences(context).loadSound())
        assertEquals(SleepTimerOption.FOUR_HOURS, HushPreferences(context).loadTimerOption())

        // Toggling playback while paused dispatches ACTION_PLAY with chosen sound and timer
        controller.togglePlayback()
        val playIntent = shadowApp.nextStartedService
        assertNotNull(playIntent)
        assertEquals(HushPlaybackService.ACTION_PLAY, playIntent.action)
        assertEquals(SoundType.FAN.name, playIntent.getStringExtra(HushPlaybackService.EXTRA_SOUND))
        assertEquals(SleepTimerOption.FOUR_HOURS.name, playIntent.getStringExtra(HushPlaybackService.EXTRA_TIMER))

        // Active service: sound & timer selections and pause toggle dispatch intents to service
        PlaybackRepository.isServiceActive = true
        PlaybackRepository.update { it.copy(isPlaying = true) }

        controller.selectSound(SoundType.WOMB)
        val soundIntent = shadowApp.nextStartedService
        assertEquals(HushPlaybackService.ACTION_SELECT_SOUND, soundIntent.action)
        assertEquals(SoundType.WOMB.name, soundIntent.getStringExtra(HushPlaybackService.EXTRA_SOUND))

        controller.selectTimer(SleepTimerOption.ENDLESS)
        val timerIntent = shadowApp.nextStartedService
        assertEquals(HushPlaybackService.ACTION_SELECT_TIMER, timerIntent.action)
        assertEquals(SleepTimerOption.ENDLESS.name, timerIntent.getStringExtra(HushPlaybackService.EXTRA_TIMER))

        controller.togglePlayback()
        val pauseIntent = shadowApp.nextStartedService
        assertEquals(HushPlaybackService.ACTION_PAUSE, pauseIntent.action)
    }

    private fun latestPostedNotification(): Notification {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val notifications = shadowOf(notificationManager).allNotifications
        assertTrue("Expected at least one notification to be posted", notifications.isNotEmpty())
        return notifications.last()
    }
}
