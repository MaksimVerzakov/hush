package io.github.maksimverzakov.hush

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.ui.HushScreen
import io.github.maksimverzakov.hush.ui.HushViewModel
import io.github.maksimverzakov.hush.ui.theme.HushTheme

class MainActivity : ComponentActivity() {

    private val viewModel: HushViewModel by viewModels {
        HushViewModel.factory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val darkBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(
            statusBarStyle = darkBarStyle,
            navigationBarStyle = darkBarStyle,
        )

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            HushTheme {
                HushScreen(
                    uiState = uiState,
                    onSelectSound = viewModel::selectSound,
                    onTogglePlayback = viewModel::togglePlayback,
                    onSelectTimer = viewModel::selectTimer,
                    onToggleVisualBackground = viewModel::toggleVisualBackground,
                )
            }
        }
    }
}
