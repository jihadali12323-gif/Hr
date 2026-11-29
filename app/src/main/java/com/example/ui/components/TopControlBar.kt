package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.DrawerSection
import com.example.model.FlashMode
import com.example.model.TimerDuration
import com.example.model.VideoStabilizationMode
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlass
import com.example.ui.theme.CameraRed
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.CameraYellow
import java.util.Locale

@Composable
fun TopControlBar(
    uiState: CameraUiState,
    onFlashClick: () -> Unit,
    onToggleLevel: () -> Unit,
    onFormatBadgeClick: () -> Unit,
    onStabilizationClick: () -> Unit,
    onColorStylesToggle: () -> Unit,
    onSettingsToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x66000000),
                        0.72f to Color(0x22000000),
                        1.0f to Color.Transparent,
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .height(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(targetState = uiState.isRecording, label = "topRecordingState") {
            recording ->
            if (recording) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier =
                            Modifier.liquidGlassSurface(
                                shape = RoundedCornerShape(20.dp),
                                cornerRadius = 20.dp,
                            )
                    ) {
                        FlashIconButton(flashMode = uiState.flashMode, onClick = onFlashClick)
                    }

                    val secondsTotal = (uiState.recordingElapsedMs / 1000L).toInt()
                    val mins = secondsTotal / 60
                    val secs = secondsTotal % 60
                    val formattedTime = String.format(Locale.US, "%02d:%02d", mins, secs)

                    Box(
                        modifier =
                            Modifier.clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (uiState.isRecordingPaused) CameraGlass else CameraRed
                                )
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                                .testTag("recording_timer_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (uiState.isRecordingPaused) CameraYellow
                                            else CameraTextPrimary
                                        )
                            )
                            Text(
                                text = formattedTime,
                                style = MaterialTheme.typography.labelLarge,
                                color = CameraTextPrimary,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(44.dp))
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Left & Center-Left existing controls (Level + Format/4K/FPS + Stabilization)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val levelColor by
                            animateColorAsState(
                                targetValue =
                                    if (uiState.showLevel) CameraYellow else CameraTextSecondary,
                                label = "levelToggleColor",
                            )
                        Box(
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .liquidGlassSurface(shape = CircleShape, cornerRadius = 19.dp)
                                    .clickable(onClick = onToggleLevel)
                                    .testTag("level_toggle_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = stringResource(R.string.cd_level_toggle),
                                tint = levelColor,
                                modifier = Modifier.size(19.dp),
                            )
                        }

                        FormatResolutionPill(
                            uiState = uiState,
                            onClick = onFormatBadgeClick,
                        )

                        if (uiState.mode.isVideoMode) {
                            StabilizationPillButton(
                                mode = uiState.stabilizationMode,
                                onClick = onStabilizationClick,
                            )
                        }

                        // iPhone-style Color Change & Styles Palette Toggle
                        val colorActive =
                            uiState.drawerSection == DrawerSection.COLOR_STYLES ||
                                uiState.hasCustomColorStyle
                        Box(
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .liquidGlassSurface(
                                        shape = CircleShape,
                                        cornerRadius = 19.dp,
                                        tintColor =
                                            if (uiState.drawerSection == DrawerSection.COLOR_STYLES)
                                                Color(0x30FFD60A)
                                            else LiquidGlassBackdropTint,
                                    )
                                    .clickable(onClick = onColorStylesToggle)
                                    .testTag("color_styles_toggle_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = stringResource(R.string.cd_filter_toggle),
                                tint = if (colorActive) CameraYellow else CameraTextPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    // Top-Right Liquid Glass Capsule Pill: [ Flash | 6-Dot Menu ]
                    // Matches iOS Camera top-right screenshot design exactly.
                    val settingsActive =
                        uiState.drawerSection == DrawerSection.PRO_CONTROLS ||
                            uiState.hasCustomColorStyle ||
                            uiState.timerDuration != TimerDuration.OFF ||
                            uiState.exposureIndex != 0
                    val settingsCd = stringResource(R.string.cd_settings_toggle)

                    Row(
                        modifier =
                            Modifier.liquidGlassSurface(
                                    shape = RoundedCornerShape(22.dp),
                                    cornerRadius = 22.dp,
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        FlashIconButton(flashMode = uiState.flashMode, onClick = onFlashClick)

                        Box(
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onSettingsToggle)
                                    .semantics { contentDescription = settingsCd }
                                    .testTag("pro_drawer_toggle"),
                            contentAlignment = Alignment.Center,
                        ) {
                            SixDotGridGlyph(
                                color =
                                    if (uiState.drawerSection != DrawerSection.NONE) CameraYellow
                                    else if (settingsActive) CameraYellow.copy(alpha = 0.88f)
                                    else CameraTextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StabilizationPillButton(
    mode: VideoStabilizationMode,
    onClick: () -> Unit,
) {
    val active = mode != VideoStabilizationMode.OFF
    val tint = if (active) CameraYellow else CameraTextPrimary
    val label =
        when (mode) {
            VideoStabilizationMode.OFF -> null
            VideoStabilizationMode.STEADY -> "STD"
            VideoStabilizationMode.HORIZON_LOCK -> "LOCK"
        }
    Row(
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .height(38.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(19.dp),
                    cornerRadius = 19.dp,
                    tintColor =
                        if (mode == VideoStabilizationMode.HORIZON_LOCK) Color(0x30FFD60A)
                        else LiquidGlassBackdropTint,
                )
                .then(
                    if (active) {
                        Modifier.border(
                            width = 1.dp,
                            color = CameraYellow.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(19.dp),
                        )
                    } else {
                        Modifier
                    }
                )
                .clickable(onClick = onClick)
                .padding(horizontal = if (label != null) 10.dp else 9.dp)
                .testTag("stabilization_toggle_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector =
                if (mode == VideoStabilizationMode.HORIZON_LOCK) Icons.Rounded.Lock
                else Icons.Rounded.ScreenRotation,
            contentDescription = stringResource(R.string.cd_stabilization_toggle),
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(shadow = LiquidTextShadow),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = CameraYellow,
            )
        }
    }
}

@Composable
private fun FlashIconButton(
    flashMode: FlashMode,
    onClick: () -> Unit,
) {
    val flashColor by
        animateColorAsState(
            targetValue =
                when (flashMode) {
                    FlashMode.ON -> CameraYellow
                    FlashMode.AUTO -> CameraTextPrimary
                    FlashMode.OFF -> CameraTextPrimary.copy(alpha = 0.85f)
                },
            label = "flashTint",
        )
    val flashIcon =
        when (flashMode) {
            FlashMode.OFF -> Icons.Rounded.FlashOff
            FlashMode.AUTO -> Icons.Rounded.FlashAuto
            FlashMode.ON -> Icons.Rounded.FlashOn
        }

    Box(
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .size(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag("flash_toggle_button"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = flashIcon,
            contentDescription = stringResource(R.string.cd_flash_toggle),
            tint = flashColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun FormatResolutionPill(
    uiState: CameraUiState,
    onClick: () -> Unit,
) {
    val formatCd = stringResource(R.string.cd_format_toggle)
    Box(
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .height(38.dp)
                .liquidGlassSurface(shape = RoundedCornerShape(19.dp), cornerRadius = 19.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 3.dp)
                .semantics { contentDescription = formatCd }
                .testTag("format_badge_button"),
        contentAlignment = Alignment.Center,
    ) {
        if (uiState.mode.isVideoMode) {
            val res = uiState.videoResolution
            val fps =
                if (uiState.mode == CameraMode.SLO_MO) {
                    if (res.targetFps >= 120) res.fpsLabel else "120"
                } else {
                    res.fpsLabel
                }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = res.resLabel,
                    style = MaterialTheme.typography.labelSmall.copy(shadow = LiquidTextShadow),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = CameraTextPrimary,
                )
                Box(
                    modifier =
                        Modifier.clip(RoundedCornerShape(4.dp))
                            .background(CameraTextPrimary)
                            .padding(horizontal = 5.dp, vertical = 0.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = fps,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = CameraBlack,
                    )
                }
            }
        } else {
            val ratioLabel = uiState.effectiveAspectRatio.label
            Text(
                text = ratioLabel,
                style = MaterialTheme.typography.labelSmall.copy(shadow = LiquidTextShadow),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = CameraTextPrimary,
            )
        }
    }
}

/**
 * Crisp 6-dot (2 rows x 3 columns) icon matching the top-right iOS Camera pill in the screenshot.
 */
@Composable
private fun SixDotGridGlyph(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val colStep = size.width / 3.2f
        val rowStep = size.height / 3.2f
        val startX = (size.width - colStep * 2f) / 2f
        val startY = (size.height - rowStep) / 2f
        val dotRadius = 2.0.dp.toPx()
        for (row in 0..1) {
            for (col in 0..2) {
                drawCircle(
                    color = color,
                    radius = dotRadius,
                    center =
                        Offset(
                            x = startX + col * colStep,
                            y = startY + row * rowStep,
                        ),
                )
            }
        }
    }
}
