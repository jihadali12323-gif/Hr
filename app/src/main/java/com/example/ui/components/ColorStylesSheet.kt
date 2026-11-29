package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CameraUiState
import com.example.model.ColorGradingConfig
import com.example.model.DrawerSection
import com.example.model.PhotoFilter
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.LocalAccentColor
import kotlin.math.roundToInt

@Composable
fun ColorStylesSheet(
    uiState: CameraUiState,
    onSelectFilter: (PhotoFilter) -> Unit,
    onToggleFilterEnabled: (Boolean) -> Unit,
    onUpdateGrading: (tone: Float, warmth: Float, saturation: Float, intensity: Float) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccentColor.current
    AnimatedVisibility(
        visible = uiState.drawerSection == DrawerSection.COLOR_STYLES && !uiState.isRecording,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        val grading = uiState.colorGrading
        val haptic = LocalHapticFeedback.current
        val enabled = uiState.isFilterEnabled

        CinematicGlassPanel(
            shape = RoundedCornerShape(26.dp),
            cornerRadius = 26.dp,
            blurRadius = 22.dp,
            modifier =
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .testTag("color_styles_sheet"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            // Header row: Title + Filter ON/OFF Toggle + Reset + Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.label_color_studio),
                        style = MaterialTheme.typography.labelLarge.copy(shadow = LiquidTextShadow),
                        color = CameraTextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text =
                            if (enabled) stringResource(uiState.activeFilter.labelRes)
                            else stringResource(R.string.label_filter_bypassed),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (enabled) accent else CameraTextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        modifier =
                            Modifier.clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (enabled) accent.copy(alpha = 0.16f)
                                    else Color(0x22FFFFFF)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleFilterEnabled(!enabled)
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("filter_bypass_toggle"),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (enabled) "ON" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (enabled) CameraBlack else CameraTextPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier =
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .background(if (enabled) accent else Color(0x28FFFFFF))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleFilterEnabled(!enabled)
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                                .testTag("filter_on_off_button"),
                    )

                    if (uiState.hasCustomColorStyle) {
                        Box(
                            modifier =
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x24FFFFFF))
                                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onReset()
                                    }
                                    .padding(horizontal = 7.dp, vertical = 5.dp)
                                    .testTag("color_styles_reset"),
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

                    Text(
                        text = stringResource(R.string.action_done),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        modifier =
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .background(accent.copy(alpha = 0.18f))
                                .clickable(onClick = onClose)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("color_styles_done"),
                    )
                }
            }

            // 2D Interactive Tone x Warmth Control Pad + Intensity & Vibrance Sliders
            Row(
                modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToneWarmthPad(
                    grading = grading,
                    accent = accent,
                    onUpdatePad = { newWarmth, newTone ->
                        onUpdateGrading(
                            newTone,
                            newWarmth,
                            grading.saturation,
                            grading.intensity,
                        )
                    },
                    modifier = Modifier.size(132.dp),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text =
                                "${stringResource(R.string.label_warmth)} ${(grading.warmth * 100).roundToInt()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CameraTextSecondary,
                            fontSize = 10.sp,
                        )
                        Text(
                            text =
                                "${stringResource(R.string.label_tone)} ${(grading.tone * 100).roundToInt()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CameraTextSecondary,
                            fontSize = 10.sp,
                        )
                    }

                    Text(
                        text =
                            "${stringResource(R.string.label_intensity)} ${(grading.intensity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextPrimary,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                    )
                    Slider(
                        value = grading.intensity,
                        onValueChange = { v ->
                            onUpdateGrading(grading.tone, grading.warmth, grading.saturation, v)
                        },
                        valueRange = 0f..1f,
                        colors =
                            SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = CameraGlassBorder,
                            ),
                        modifier = Modifier.height(28.dp).testTag("color_intensity_slider"),
                    )

                    Text(
                        text =
                            "${stringResource(R.string.label_saturation)} ${(grading.saturation * 100).roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextPrimary,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                    )
                    Slider(
                        value = grading.saturation,
                        onValueChange = { v ->
                            onUpdateGrading(grading.tone, grading.warmth, v, grading.intensity)
                        },
                        valueRange = -1f..1f,
                        colors =
                            SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = CameraGlassBorder,
                            ),
                        modifier = Modifier.height(28.dp).testTag("color_saturation_slider"),
                    )
                }
            }

            // Cinematic Filters Carousel (Natural, Cinematic, Golden Hour, Teal & Orange, Cool Matte, Warm Film, Bleach Bypass, Mono Classic + Extras)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhotoFilter.entries.forEach { filter ->
                    ColorStyleChip(
                        filter = filter,
                        selected = enabled && uiState.activeFilter == filter,
                        accent = accent,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectFilter(filter)
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ToneWarmthPad(
    grading: ColorGradingConfig,
    accent: Color,
    onUpdatePad: (warmth: Float, tone: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnUpdate by rememberUpdatedState(onUpdatePad)
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(18.dp))
                .border(1.2.dp, LiquidGlassSpecularBorder, RoundedCornerShape(18.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val w = ((offset.x / size.width) * 2f - 1f).coerceIn(-1f, 1f)
                        val t = (1f - (offset.y / size.height) * 2f).coerceIn(-1f, 1f)
                        latestOnUpdate(w, t)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val w = ((change.position.x / size.width) * 2f - 1f).coerceIn(-1f, 1f)
                        val t = (1f - (change.position.y / size.height) * 2f).coerceIn(-1f, 1f)
                        latestOnUpdate(w, t)
                    }
                }
                .testTag("tone_warmth_pad")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        0.0f to Color(0xCC2C699A),
                        0.5f to Color(0x993E4148),
                        1.0f to Color(0xCCD97724),
                    )
            )
            drawRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to Color(0x5CEEE6D8),
                        0.5f to Color.Transparent,
                        1.0f to Color(0xA60B0C10),
                    )
            )

            val midX = size.width / 2f
            val midY = size.height / 2f
            val lineColor = Color.White.copy(alpha = 0.25f)
            drawLine(lineColor, Offset(midX, 0f), Offset(midX, size.height), strokeWidth = 1.dp.toPx())
            drawLine(lineColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.dp.toPx())

            val px = ((grading.warmth + 1f) / 2f).coerceIn(0.06f, 0.94f) * size.width
            val py = ((1f - grading.tone) / 2f).coerceIn(0.06f, 0.94f) * size.height
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = 11.dp.toPx(),
                center = Offset(px, py),
            )
            drawCircle(
                color = accent,
                radius = 8.dp.toPx(),
                center = Offset(px, py),
            )
            drawCircle(
                color = Color.White,
                radius = 9.dp.toPx(),
                center = Offset(px, py),
                style = Stroke(width = 1.8.dp.toPx()),
            )
        }
    }
}

@Composable
private fun ColorStyleChip(
    filter: PhotoFilter,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 3.dp)
                .testTag("style_chip_${filter.name.lowercase()}"),
    ) {
        Box(
            modifier =
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(filter.swatchStartHex), Color(filter.swatchEndHex))
                        )
                    )
                    .border(
                        width = if (selected) 2.2.dp else 1.dp,
                        color = if (selected) accent else Color(0x66FFFFFF),
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier =
                        Modifier.size(12.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.85f))
                )
            }
        }
        Text(
            text = stringResource(filter.labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = if (selected) accent else CameraTextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
