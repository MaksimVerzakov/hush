package io.github.maksimverzakov.hush

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import io.github.maksimverzakov.hush.audio.service.HushPlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Verifies the merged manifest of the built app (including any permissions contributed by
 * third-party or AndroidX libraries) matches SECURITY.md §1 & §2.
 */
@RunWith(RobolectricTestRunner::class)
class MergedManifestTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun builtAppRequestsOnlyApprovedOfflinePermissions() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()

        assertEquals(
            setOf(
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
                "android.permission.WAKE_LOCK",
                "android.permission.POST_NOTIFICATIONS",
                // AndroidX ContextCompat internal permission for non-exported dynamic receivers
                "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            ),
            requested,
        )
    }

    @Test
    fun playbackServiceIsPrivateMediaPlaybackForegroundService() {
        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, HushPlaybackService::class.java),
            0,
        )
        assertFalse("HushPlaybackService must not be exported", serviceInfo.exported)
        assertTrue(
            "HushPlaybackService must declare foregroundServiceType=mediaPlayback",
            (serviceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) != 0,
        )
    }

    @Test
    fun applicationDisablesCloudBackup() {
        val flags = context.applicationInfo.flags
        assertEquals(
            "SECURITY.md §1: android:allowBackup must be false",
            0,
            flags and ApplicationInfo.FLAG_ALLOW_BACKUP,
        )
    }

    @Test
    fun mediaButtonReceiverIsRegisteredForBluetoothControls() {
        val receiverInfo = context.packageManager.getReceiverInfo(
            ComponentName(context, androidx.media.session.MediaButtonReceiver::class.java),
            0,
        )
        assertTrue("MediaButtonReceiver must be exported to receive hardware media buttons", receiverInfo.exported)
    }
}
