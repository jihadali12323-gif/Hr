package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.CameraScreen
import com.example.ui.CameraViewModel
import com.example.ui.theme.ApertureTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            val cameraViewModel: CameraViewModel = viewModel()
            val uiState by cameraViewModel.uiState.collectAsStateWithLifecycle()
            ApertureTheme(themeOption = uiState.appSettings.appTheme) {
                CameraScreen(viewModel = cameraViewModel)
            }
        }
    }
}
