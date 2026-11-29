package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.model.AppThemeOption
import com.example.model.CameraUiState
import com.example.model.GridStyle
import com.example.model.SaveLocationOption
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraSurface
import com.example.ui.theme.CameraSurfaceElevated
import com.example.ui.theme.CameraTextMuted
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.LocalAccentColor

@Composable
fun SettingsScreen(
    uiState: CameraUiState,
    onClose: () -> Unit,
    onPhotoQualitySelected: (Int) -> Unit,
    onVideoResolutionSelected: (VideoResolutionOption) -> Unit,
    onGridStyleSelected: (GridStyle) -> Unit,
    onDefaultCameraSelected: (Boolean) -> Unit,
    onDefaultStabSelected: (VideoStabilizationMode) -> Unit,
    onSaveLocationSelected: (SaveLocationOption) -> Unit,
    onShutterSoundChanged: (Boolean) -> Unit,
    onTimerSoundChanged: (Boolean) -> Unit,
    onThemeSelected: (AppThemeOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    val accent = LocalAccentColor.current
    val settings = uiState.appSettings
    val caps = uiState.capabilities

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(CameraBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("settings_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier =
                    Modifier.minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(CameraSurfaceElevated)
                        .border(1.dp, CameraGlassBorder, CircleShape)
                        .clickable(onClick = onClose)
                        .testTag("settings_close_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_close_settings),
                    tint = CameraTextPrimary,
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = CameraTextPrimary,
            )
        }

        Column(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Section 1: Photo & Capture
            SettingsSectionCard(title = stringResource(R.string.settings_section_photo)) {
                SettingChipGroup(
                    label = stringResource(R.string.settings_photo_quality),
                    options = listOf(85 to "85% Standard", 95 to "95% High", 100 to "100% Max"),
                    selectedValue = settings.photoQualityPercent,
                    accent = accent,
                    onSelect = onPhotoQualitySelected,
                )

                SettingChipGroup(
                    label = stringResource(R.string.settings_default_camera),
                    options = listOf(false to "Rear Camera", true to "Front Camera"),
                    selectedValue = settings.defaultCameraFront,
                    accent = accent,
                    onSelect = onDefaultCameraSelected,
                )

                SettingChipGroup(
                    label = stringResource(R.string.settings_save_location),
                    options = SaveLocationOption.entries.map { it to it.label },
                    selectedValue = settings.saveLocation,
                    accent = accent,
                    onSelect = onSaveLocationSelected,
                )
            }

            // Section 2: Video & Stabilization (strictly hardware-validated options)
            SettingsSectionCard(title = stringResource(R.string.settings_section_video)) {
                SettingChipGroup(
                    label = stringResource(R.string.settings_video_resolution),
                    options = caps.supportedVideoOptions.map { it to it.displayText },
                    selectedValue = uiState.videoResolution,
                    accent = accent,
                    onSelect = onVideoResolutionSelected,
                )

                SettingChipGroup(
                    label = stringResource(R.string.settings_default_stab),
                    options =
                        VideoStabilizationMode.entries.map {
                            it to stringResource(it.labelRes)
                        },
                    selectedValue = settings.defaultStabilization,
                    accent = accent,
                    onSelect = onDefaultStabSelected,
                )
            }

            // Section 3: Viewfinder, Audio & Theme
            SettingsSectionCard(title = stringResource(R.string.settings_section_interface)) {
                SettingChipGroup(
                    label = stringResource(R.string.settings_grid_style),
                    options = GridStyle.entries.map { it to it.label },
                    selectedValue = settings.gridStyle,
                    accent = accent,
                    onSelect = onGridStyleSelected,
                )

                SettingChipGroup(
                    label = stringResource(R.string.settings_app_theme),
                    options = AppThemeOption.entries.map { it to it.label },
                    selectedValue = settings.appTheme,
                    accent = accent,
                    onSelect = onThemeSelected,
                )

                SettingToggleRow(
                    title = stringResource(R.string.settings_shutter_sound),
                    subtitle = "Play camera shutter audio when taking photos or starting video",
                    checked = settings.shutterSoundEnabled,
                    accent = accent,
                    tag = "setting_shutter_sound",
                    onCheckedChange = onShutterSoundChanged,
                )

                SettingToggleRow(
                    title = stringResource(R.string.settings_timer_sound),
                    subtitle = "Audio tone during 3s / 10s countdown capture",
                    checked = settings.timerSoundEnabled,
                    accent = accent,
                    tag = "setting_timer_sound",
                    onCheckedChange = onTimerSoundChanged,
                )
            }

            // Section 4: About Application & Hardware Diagnostics
            SettingsSectionCard(title = stringResource(R.string.settings_section_about)) {
                Text(
                    text = stringResource(R.string.settings_about_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                )
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} · CameraX + Camera2 Pro Engine",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CameraTextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                HardwareDiagRow("Active Sensor ID", caps.activeCameraId.ifEmpty { "Default" })
                HardwareDiagRow("Camera2 Level", caps.hardwareLevelLabel)
                HardwareDiagRow("Manual ISO / Shutter", if (caps.supportsManualSensor) "Supported" else "Auto Only")
                HardwareDiagRow("Manual Focus (MF)", if (caps.minFocusDistanceDiopters > 0f) "Supported" else "Fixed / AF Only")
                HardwareDiagRow("RAW DNG Capture", if (caps.supportsRawCapture) "Supported" else "JPEG Only")
                HardwareDiagRow("4K UHD Video", if (caps.supports4k) "Supported" else "Up to 1080p/720p")
                HardwareDiagRow("4K 60 FPS Video", if (caps.supports4k60) "Supported" else "Unavailable on sensor")
                HardwareDiagRow("1080P 120 FPS Video", if (caps.supports1080p120) "Supported" else "Unavailable on sensor")
                HardwareDiagRow("Max Hardware FPS", "${caps.maxSupportedFps} FPS")
                HardwareDiagRow("Available Lenses", "${caps.availableLenses.size.coerceAtLeast(1)}")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(CameraSurface)
                .border(1.dp, CameraGlassBorder, RoundedCornerShape(22.dp))
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = CameraTextMuted,
            letterSpacing = 1.sp,
        )
        content()
    }
}

@Composable
private fun <T> SettingChipGroup(
    label: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    accent: Color,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = CameraTextPrimary,
            fontWeight = FontWeight.Medium,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, text) ->
                val selected = value == selectedValue
                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) accent.copy(alpha = 0.22f)
                                else CameraSurfaceElevated
                            )
                            .border(
                                1.dp,
                                if (selected) accent else CameraGlassBorder,
                                RoundedCornerShape(14.dp),
                            )
                            .clickable { onSelect(value) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) accent else CameraTextPrimary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = CameraTextPrimary,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = CameraTextSecondary,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = CameraBlack,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = CameraTextSecondary,
                    uncheckedTrackColor = CameraSurfaceElevated,
                ),
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun HardwareDiagRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = CameraTextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = CameraTextPrimary,
            fontWeight = FontWeight.Medium,
        )
    }
}
