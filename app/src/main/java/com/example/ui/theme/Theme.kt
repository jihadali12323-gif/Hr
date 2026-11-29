package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ApertureDarkColorScheme =
    darkColorScheme(
        primary = CameraYellow,
        onPrimary = CameraBlack,
        secondary = CameraSurfaceElevated,
        onSecondary = CameraTextPrimary,
        tertiary = CameraRed,
        onTertiary = CameraTextPrimary,
        background = CameraBlack,
        onBackground = CameraTextPrimary,
        surface = CameraSurface,
        onSurface = CameraTextPrimary,
        surfaceVariant = CameraSurfaceElevated,
        onSurfaceVariant = CameraTextSecondary,
        outline = CameraGlassBorder,
        error = CameraRed,
        onError = CameraTextPrimary,
    )

@Composable
fun ApertureTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ApertureDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
