package io.github.maksimverzakov.hush.audio.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.PowerManager
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.model.ThemeMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

/**
 * Verifies HushPreferences and HushPlaybackService lifecycle, lock-screen notification
 * content, wake-lock hygiene, and immediate pause on Bluetooth disconnect
 * (`ACTION_AUDIO_BECOMING_NOISY`).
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
    fun preferencesPersistSoundAndThemeModeWithSafeDefaults() {
        val prefs = HushPreferences(context)
        assertEquals(SoundType.WHITE_NOISE, prefs.loadSound())
        assertEquals(ThemeMode.DARK, prefs.loadThemeMode())

        prefs.saveSound(SoundType.AIRCRAFT_CABIN)
        prefs.saveThemeMode(ThemeMode.LIGHT)

        val reloaded = HushPreferences(context)
        assertEquals(SoundType.AIRCRAFT_CABIN, reloaded.loadSound())
        assertEquals(ThemeMode.LIGHT, reloaded.loadThemeMode())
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
        val text = notification.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertTrue("Expected lock-screen countdown text, got '$text'", text.contains("left"))
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)

        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull("Expected PARTIAL_WAKE_LOCK while playing", wakeLock)
        assertTrue("WakeLock must be held while actively playing", wakeLock!!.isHeld)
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
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertFalse(
            "Playback must pause immediately when Bluetooth speaker disconnects",
            PlaybackRepository.snapshot.value.isPlaying,
        )

        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull(wakeLock)
        assertFalse("WakeLock must be released on Bluetooth disconnect pause", wakeLock!!.isHeld)

        val notification = latestPostedNotification()
        assertEquals("Rain", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Paused · Endless", notification.extras.getString(Notification.EXTRA_TEXT))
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
        val text = notification.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertTrue("Expected 30-minute timer on lock screen, got '$text'", text.contains("left"))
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

    private fun latestPostedNotification(): Notification {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val notifications = shadowOf(notificationManager).allNotifications
        assertTrue("Expected at least one notification to be posted", notifications.isNotEmpty())
        return notifications.last()
    }
}
