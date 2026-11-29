package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.RawOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AspectRatioOption
import com.example.model.CameraLensOption
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.DrawerSection
import com.example.model.PhotoResolutionOption
import com.example.model.TimerDuration
import com.example.model.VideoBitrateOption
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import com.example.model.WhiteBalanceMode
import com.example.ui.formatShutterLabel
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraTextMuted
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.LocalAccentColor
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private enum class ProManualTab(val label: String) {
    ISO("ISO"),
    SHUTTER("Shutter"),
    FOCUS("Focus"),
    WB("WB"),
    EV("EV"),
}

@Composable
fun ProDrawerTray(
    uiState: CameraUiState,
    onTimerClick: () -> Unit,
    onAspectRatioClick: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleLevel: () -> Unit,
    onToggleRawCapture: () -> Unit,
    onSelectLens: (CameraLensOption) -> Unit,
    onSelectPhotoResolution: (PhotoResolutionOption) -> Unit,
    onSelectVideoResolution: (VideoResolutionOption) -> Unit,
    onSelectVideoBitrate: (VideoBitrateOption) -> Unit,
    onSelectStabilization: (VideoStabilizationMode) -> Unit,
    onManualIsoChange: (Int) -> Unit,
    onResetIsoAuto: () -> Unit,
    onManualShutterChange: (Long) -> Unit,
    onResetShutterAuto: () -> Unit,
    onManualFocusChange: (Float) -> Unit,
    onResetAutoFocus: () -> Unit,
    onSelectWhiteBalance: (WhiteBalanceMode) -> Unit,
    onExposureChange: (Int) -> Unit,
    onResetAllManual: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccentColor.current
    var activeTab by remember { mutableStateOf(ProManualTab.ISO) }

    AnimatedVisibility(
        visible = uiState.drawerSection == DrawerSection.PRO_CONTROLS && !uiState.isRecording,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        val caps = uiState.capabilities
        val manual = uiState.manualControls

        CinematicGlassPanel(
            shape = RoundedCornerShape(26.dp),
            cornerRadius = 26.dp,
            blurRadius = 22.dp,
            modifier =
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .testTag("pro_drawer_tray"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            // Row 1: Quick Utility Chips (Timer, Ratio, Grid, Level, RAW, All Settings)
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!uiState.mode.isVideoMode) {
                    DrawerControlChip(
                        icon = Icons.Rounded.Timer,
                        label = stringResource(uiState.timerDuration.labelRes),
                        isActive = uiState.timerDuration != TimerDuration.OFF,
                        accent = accent,
                        tag = "drawer_timer_chip",
                        onClick = onTimerClick,
                    )
                }

                if (uiState.mode == CameraMode.PHOTO || uiState.mode == CameraMode.PORTRAIT) {
                    DrawerControlChip(
                        icon = Icons.Rounded.AspectRatio,
                        label = uiState.aspectRatio.label,
                        isActive = uiState.aspectRatio != AspectRatioOption.FOUR_THREE,
                        accent = accent,
                        tag = "drawer_ratio_chip",
                        onClick = onAspectRatioClick,
                    )
                }

                DrawerControlChip(
                    icon = Icons.Rounded.GridOn,
                    label = stringResource(R.string.label_grid),
                    isActive = uiState.showGrid,
                    accent = accent,
                    tag = "drawer_grid_chip",
                    onClick = onToggleGrid,
                )

                DrawerControlChip(
                    icon = Icons.Rounded.Straighten,
                    label = stringResource(R.string.label_level),
                    isActive = uiState.showLevel,
                    accent = accent,
                    tag = "drawer_level_chip",
                    onClick = onToggleLevel,
                )

                if (!uiState.mode.isVideoMode && caps.supportsRawCapture) {
                    DrawerControlChip(
                        icon = Icons.Rounded.RawOn,
                        label = stringResource(R.string.pro_raw),
                        isActive = uiState.rawCaptureEnabled,
                        accent = accent,
                        tag = "drawer_raw_chip",
                        onClick = onToggleRawCapture,
                    )
                }

                DrawerControlChip(
                    icon = Icons.Rounded.Settings,
                    label = stringResource(R.string.settings_title).substringAfter(" "),
                    isActive = false,
                    accent = accent,
                    tag = "drawer_settings_chip",
                    onClick = onOpenSettings,
                )
            }

            // Hardware Lens Selector (when multiple physical/logical lenses exist on current side)
            if (caps.availableLenses.size > 1) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.pro_lens),
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextSecondary,
                    )
                    caps.availableLenses.forEach { lens ->
                        val selected = caps.activeCameraId == lens.cameraId
                        ProPillChip(
                            text = "${lens.label} ${String.format(Locale.US, "%.1fmm", lens.focalLengthMm)}",
                            selected = selected,
                            accent = accent,
                            tag = "lens_chip_${lens.cameraId}",
                            onClick = { onSelectLens(lens) },
                        )
                    }
                }
            }

            // Photo Resolution Selector (Photo / Portrait / Square modes)
            if (!uiState.mode.isVideoMode && caps.supportedPhotoResolutions.size > 1) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.pro_res),
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextSecondary,
                    )
                    caps.supportedPhotoResolutions.forEach { res ->
                        val selected = uiState.selectedPhotoResolution == res
                        ProPillChip(
                            text = res.label,
                            selected = selected,
                            accent = accent,
                            tag = "photo_res_${res.width}x${res.height}",
                            onClick = { onSelectPhotoResolution(res) },
                        )
                    }
                }
            }

            // Hardware-Validated Video Resolution, FPS, Bitrate, and Stabilization
            if (uiState.mode.isVideoMode) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    caps.supportedVideoOptions.forEach { option ->
                        ProPillChip(
                            text = option.displayText,
                            selected = uiState.videoResolution == option,
                            accent = accent,
                            tag = "video_preset_${option.name.lowercase()}",
                            onClick = { onSelectVideoResolution(option) },
                        )
                    }
                }

                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.pro_bitrate),
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextSecondary,
                    )
                    VideoBitrateOption.entries.forEach { br ->
                        ProPillChip(
                            text = br.label,
                            selected = uiState.videoBitrate == br,
                            accent = accent,
                            tag = "bitrate_${br.name.lowercase()}",
                            onClick = { onSelectVideoBitrate(br) },
                        )
                    }
                }

                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoStabilizationMode.entries.forEach { stab ->
                        ProPillChip(
                            text = stringResource(stab.labelRes),
                            selected = uiState.stabilizationMode == stab,
                            accent = accent,
                            tag = "stab_mode_${stab.name.lowercase()}",
                            onClick = { onSelectStabilization(stab) },
                        )
                    }
                }
            }

            // Camera2 Manual Controls Tab Selector: ISO | Shutter | Focus | WB | EV
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x28000000))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProManualTab.entries.forEach { tab ->
                        val isSelected = activeTab == tab
                        val valueBadge =
                            when (tab) {
                                ProManualTab.ISO ->
                                    if (manual.isIsoAuto) "A" else "${manual.isoValue}"
                                ProManualTab.SHUTTER ->
                                    if (manual.isShutterAuto) "A"
                                    else formatShutterLabel(manual.shutterSpeedNs)
                                ProManualTab.FOCUS -> if (manual.isManualFocus) "MF" else "AF"
                                ProManualTab.WB -> manual.whiteBalance.label
                                ProManualTab.EV ->
                                    String.format(Locale.US, "%+.1f", uiState.exposureEv)
                            }
                        val hasOverride =
                            when (tab) {
                                ProManualTab.ISO -> !manual.isIsoAuto
                                ProManualTab.SHUTTER -> !manual.isShutterAuto
                                ProManualTab.FOCUS -> manual.isManualFocus
                                ProManualTab.WB -> manual.whiteBalance != WhiteBalanceMode.AUTO
                                ProManualTab.EV -> uiState.exposureIndex != 0
                            }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier =
                                Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) accent.copy(alpha = 0.22f)
                                        else Color.Transparent
                                    )
                                    .clickable { activeTab = tab }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("pro_tab_${tab.name.lowercase()}"),
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color =
                                    if (isSelected || hasOverride) accent
                                    else CameraTextSecondary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = valueBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                color =
                                    if (hasOverride) accent else CameraTextPrimary.copy(alpha = 0.85f),
                            )
                        }
                    }
                }

                if (manual.hasAnyManualOverride || uiState.exposureIndex != 0) {
                    Box(
                        modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .background(Color(0x24FFFFFF))
                                .clickable(onClick = onResetAllManual)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("pro_reset_all"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_reset),
                            tint = CameraTextPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            // Active Manual Control Detail Panel
            Box(
                modifier =
                    Modifier.widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
            ) {
                when (activeTab) {
                    ProManualTab.ISO -> {
                        if (!caps.supportsManualSensor) {
                            ManualUnsupportedNotice()
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AutoToggleBadge(
                                    label = stringResource(R.string.pro_auto),
                                    isAuto = manual.isIsoAuto,
                                    accent = accent,
                                    tag = "iso_auto_toggle",
                                    onClick = onResetIsoAuto,
                                )
                                Slider(
                                    value = manual.isoValue.toFloat()
                                        .coerceIn(caps.isoMin.toFloat(), caps.isoMax.toFloat()),
                                    onValueChange = { onManualIsoChange(it.roundToInt()) },
                                    valueRange =
                                        caps.isoMin.toFloat()..caps.isoMax.toFloat()
                                            .coerceAtLeast(caps.isoMin + 100f),
                                    colors =
                                        SliderDefaults.colors(
                                            thumbColor = accent,
                                            activeTrackColor = accent,
                                            inactiveTrackColor = CameraGlassBorder,
                                        ),
                                    modifier = Modifier.weight(1f).testTag("pro_iso_slider"),
                                )
                                Text(
                                    text =
                                        if (manual.isIsoAuto) "AUTO"
                                        else "ISO ${manual.isoValue}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (manual.isIsoAuto) CameraTextSecondary else accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    ProManualTab.SHUTTER -> {
                        if (!caps.supportsManualSensor) {
                            ManualUnsupportedNotice()
                        } else {
                            val minLog = ln(caps.exposureTimeMinNs.toDouble().coerceAtLeast(1.0)).toFloat()
                            val maxLog =
                                ln(
                                        caps.exposureTimeMaxNs
                                            .coerceAtMost(500_000_000L)
                                            .toDouble()
                                            .coerceAtLeast(caps.exposureTimeMinNs + 10_000.0)
                                    )
                                    .toFloat()
                            val curLog =
                                ln(manual.shutterSpeedNs.toDouble().coerceAtLeast(1.0))
                                    .toFloat()
                                    .coerceIn(minLog, maxLog)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AutoToggleBadge(
                                    label = stringResource(R.string.pro_auto),
                                    isAuto = manual.isShutterAuto,
                                    accent = accent,
                                    tag = "shutter_auto_toggle",
                                    onClick = onResetShutterAuto,
                                )
                                Slider(
                                    value = curLog,
                                    onValueChange = { v ->
                                        val ns = exp(v.toDouble()).toLong()
                                        onManualShutterChange(ns)
                                    },
                                    valueRange = minLog..maxLog,
                                    colors =
                                        SliderDefaults.colors(
                                            thumbColor = accent,
                                            activeTrackColor = accent,
                                            inactiveTrackColor = CameraGlassBorder,
                                        ),
                                    modifier = Modifier.weight(1f).testTag("pro_shutter_slider"),
                                )
                                Text(
                                    text =
                                        if (manual.isShutterAuto) "AUTO"
                                        else formatShutterLabel(manual.shutterSpeedNs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (manual.isShutterAuto) CameraTextSecondary else accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    ProManualTab.FOCUS -> {
                        if (caps.minFocusDistanceDiopters <= 0f) {
                            ManualUnsupportedNotice()
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AutoToggleBadge(
                                    label = stringResource(R.string.pro_af),
                                    isAuto = !manual.isManualFocus,
                                    accent = accent,
                                    tag = "focus_af_toggle",
                                    onClick = onResetAutoFocus,
                                )
                                Slider(
                                    value =
                                        manual.focusDistanceDiopters.coerceIn(
                                            0f,
                                            caps.minFocusDistanceDiopters,
                                        ),
                                    onValueChange = onManualFocusChange,
                                    valueRange = 0f..caps.minFocusDistanceDiopters,
                                    colors =
                                        SliderDefaults.colors(
                                            thumbColor = accent,
                                            activeTrackColor = accent,
                                            inactiveTrackColor = CameraGlassBorder,
                                        ),
                                    modifier = Modifier.weight(1f).testTag("pro_focus_slider"),
                                )
                                Text(
                                    text =
                                        if (!manual.isManualFocus) "AF"
                                        else if (manual.focusDistanceDiopters < 0.25f) "∞"
                                        else String.format(
                                            Locale.US,
                                            "%.1fD",
                                            manual.focusDistanceDiopters,
                                        ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (!manual.isManualFocus) CameraTextSecondary else accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    ProManualTab.WB -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            caps.supportedWhiteBalances.forEach { wb ->
                                ProPillChip(
                                    text = wb.label,
                                    selected = manual.whiteBalance == wb,
                                    accent = accent,
                                    tag = "wb_${wb.name.lowercase()}",
                                    onClick = { onSelectWhiteBalance(wb) },
                                )
                            }
                        }
                    }

                    ProManualTab.EV -> {
                        val minIdx = caps.exposureMinIndex
                        val maxIdx = caps.exposureMaxIndex
                        if (maxIdx > minIdx) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AutoToggleBadge(
                                    label = "0.0",
                                    isAuto = uiState.exposureIndex == 0,
                                    accent = accent,
                                    tag = "ev_zero_toggle",
                                    onClick = { onExposureChange(0) },
                                )
                                Slider(
                                    value = uiState.exposureIndex.toFloat(),
                                    onValueChange = { onExposureChange(it.toInt()) },
                                    valueRange = minIdx.toFloat()..maxIdx.toFloat(),
                                    colors =
                                        SliderDefaults.colors(
                                            thumbColor = accent,
                                            activeTrackColor = accent,
                                            inactiveTrackColor = CameraGlassBorder,
                                        ),
                                    modifier = Modifier.weight(1f).testTag("drawer_exposure_slider"),
                                )
                                Text(
                                    text = String.format(Locale.US, "%+.1f EV", uiState.exposureEv),
                                    style = MaterialTheme.typography.labelSmall,
                                    color =
                                        if (uiState.exposureIndex == 0) CameraTextSecondary
                                        else accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            ManualUnsupportedNotice()
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ManualUnsupportedNotice() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.pro_manual_unsupported),
            style = MaterialTheme.typography.labelSmall,
            color = CameraTextMuted,
        )
    }
}

@Composable
private fun AutoToggleBadge(
    label: String,
    isAuto: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isAuto) accent else Color(0x26FFFFFF))
                .border(
                    1.dp,
                    if (isAuto) accent else Color(0x55FFFFFF),
                    RoundedCornerShape(12.dp),
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isAuto) CameraBlack else CameraTextPrimary,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ProPillChip(
    text: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) accent.copy(alpha = 0.24f) else Color(0x22FFFFFF))
                .border(
                    width = 1.dp,
                    color = if (selected) accent else Color(0x55FFFFFF),
                    shape = RoundedCornerShape(14.dp),
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 11.dp, vertical = 6.dp)
                .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else CameraTextPrimary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun DrawerControlChip(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .testTag(tag),
    ) {
        Box(
            modifier =
                Modifier.size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) accent.copy(alpha = 0.22f)
                        else Color(0x44FFFFFF).copy(alpha = 0.14f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isActive) accent else Color(0x55FFFFFF),
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) accent else CameraTextPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) accent else CameraTextSecondary,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
