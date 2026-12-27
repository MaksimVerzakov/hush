package io.github.maksimverzakov.hush

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.ui.HushScreen
import io.github.maksimverzakov.hush.ui.HushViewModel
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import io.github.maksimverzakov.hush.ui.theme.isDarkThemeActive

class MainActivity : ComponentActivity() {

    private val viewModel: HushViewModel by viewModels {
        HushViewModel.factory(application)
    }

    private var hasAskedNotificationPermission = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Playback works regardless of whether notifications are granted; granting enables
        // lock-screen media controls and countdown display on Android 13+.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val useDarkTheme = isDarkThemeActive(uiState.themeMode)

            DisposableEffect(useDarkTheme) {
                val barStyle = if (useDarkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                onDispose {}
            }

            HushTheme(themeMode = uiState.themeMode) {
                HushScreen(
                    uiState = uiState,
                    onSelectSound = viewModel::selectSound,
                    onTogglePlayback = {
                        requestNotificationPermissionIfNeeded()
                        viewModel.togglePlayback()
                    },
                    onOpenTimerSheet = viewModel::openTimerSheet,
                    onDismissTimerSheet = viewModel::dismissTimerSheet,
                    onSelectTimer = viewModel::selectTimer,
                    onCycleThemeMode = viewModel::cycleThemeMode,
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (hasAskedNotificationPermission || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            hasAskedNotificationPermission = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
