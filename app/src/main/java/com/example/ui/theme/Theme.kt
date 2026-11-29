package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.model.AppThemeOption

val LocalAccentColor = compositionLocalOf { CameraYellow }

private fun colorSchemeFor(themeOption: AppThemeOption) =
    when (themeOption) {
        AppThemeOption.OBSIDIAN_GOLD ->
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
        AppThemeOption.CINEMA_ORANGE ->
            darkColorScheme(
                primary = CinemaOrangeAccent,
                onPrimary = CameraBlack,
                secondary = CameraSurfaceElevated,
                onSecondary = CameraTextPrimary,
                tertiary = CameraRed,
                onTertiary = CameraTextPrimary,
                background = CameraBlack,
                onBackground = CameraTextPrimary,
                surface = Color(0xFF151210),
                onSurface = CameraTextPrimary,
                surfaceVariant = Color(0xFF231D19),
                onSurfaceVariant = CameraTextSecondary,
                outline = CameraGlassBorder,
                error = CameraRed,
                onError = CameraTextPrimary,
            )
        AppThemeOption.CHARCOAL_SLATE ->
            darkColorScheme(
                primary = CharcoalSlateAccent,
                onPrimary = CameraBlack,
                secondary = CameraSurfaceElevated,
                onSecondary = CameraTextPrimary,
                tertiary = CameraRed,
                onTertiary = CameraTextPrimary,
                background = Color(0xFF07090D),
                onBackground = CameraTextPrimary,
                surface = Color(0xFF12161E),
                onSurface = CameraTextPrimary,
                surfaceVariant = Color(0xFF1D2430),
                onSurfaceVariant = CameraTextSecondary,
                outline = CameraGlassBorder,
                error = CameraRed,
                onError = CameraTextPrimary,
            )
    }

@Composable
fun ApertureTheme(
    themeOption: AppThemeOption = AppThemeOption.OBSIDIAN_GOLD,
    content: @Composable () -> Unit,
) {
    val accent =
        when (themeOption) {
            AppThemeOption.OBSIDIAN_GOLD -> CameraYellow
            AppThemeOption.CINEMA_ORANGE -> CinemaOrangeAccent
            AppThemeOption.CHARCOAL_SLATE -> CharcoalSlateAccent
        }
    CompositionLocalProvider(LocalAccentColor provides accent) {
        MaterialTheme(
            colorScheme = colorSchemeFor(themeOption),
            typography = Typography,
            content = content,
        )
    }
}
