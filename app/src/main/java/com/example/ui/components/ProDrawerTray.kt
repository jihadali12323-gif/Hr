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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.DrawerSection
import com.example.model.PhotoFilter
import com.example.model.TimerDuration
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.CameraYellow
import java.util.Locale

@Composable
fun ProDrawerTray(
    uiState: CameraUiState,
    onTimerClick: () -> Unit,
    onAspectRatioClick: () -> Unit,
    onSelectVideoResolution: (VideoResolutionOption) -> Unit,
    onSelectStabilization: (VideoStabilizationMode) -> Unit,
    onExposureChange: (Int) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleLevel: () -> Unit,
    onSelectFilter: (PhotoFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = uiState.drawerSection == DrawerSection.PRO_CONTROLS && !uiState.isRecording,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        shape = RoundedCornerShape(26.dp),
                        cornerRadius = 26.dp,
                    )
                    .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!uiState.mode.isVideoMode) {
                    DrawerControlChip(
                        icon = Icons.Rounded.Timer,
                        label = stringResource(uiState.timerDuration.labelRes),
                        isActive = uiState.timerDuration != TimerDuration.OFF,
                        tag = "drawer_timer_chip",
                        onClick = onTimerClick,
                    )
                }

                if (uiState.mode == CameraMode.PHOTO || uiState.mode == CameraMode.PORTRAIT) {
                    DrawerControlChip(
                        icon = Icons.Rounded.AspectRatio,
                        label = uiState.aspectRatio.label,
                        isActive = uiState.aspectRatio != AspectRatioOption.FOUR_THREE,
                        tag = "drawer_ratio_chip",
                        onClick = onAspectRatioClick,
                    )
                }

                DrawerControlChip(
                    icon = Icons.Rounded.GridOn,
                    label = stringResource(R.string.label_grid),
                    isActive = uiState.showGrid,
                    tag = "drawer_grid_chip",
                    onClick = onToggleGrid,
                )

                DrawerControlChip(
                    icon = Icons.Rounded.Straighten,
                    label = stringResource(R.string.label_level),
                    isActive = uiState.showLevel,
                    tag = "drawer_level_chip",
                    onClick = onToggleLevel,
                )

                val evFormatted = String.format(Locale.US, "%+.1f", uiState.exposureEv)
                DrawerControlChip(
                    icon = Icons.Rounded.Exposure,
                    label = "${stringResource(R.string.label_exposure)} $evFormatted",
                    isActive = uiState.exposureIndex != 0,
                    tag = "drawer_ev_chip",
                    onClick = { onExposureChange(0) },
                )
            }

            // Video Resolution & FPS picker (4K 120fps / 4K 60fps / 1080P 60fps / etc.)
            if (uiState.mode.isVideoMode) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoResolutionOption.entries.forEach { option ->
                        val selected = uiState.videoResolution == option
                        Box(
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) CameraYellow.copy(alpha = 0.24f)
                                        else Color(0x22FFFFFF)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) CameraYellow else Color(0x55FFFFFF),
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .clickable { onSelectVideoResolution(option) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                                    .testTag("video_preset_${option.name.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${option.resLabel} · ${option.fpsLabel} FPS",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) CameraYellow else CameraTextPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }

                // Video Stabilization & S26 Horizon Lock selector
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoStabilizationMode.entries.forEach { stab ->
                        val selected = uiState.stabilizationMode == stab
                        Box(
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) CameraYellow.copy(alpha = 0.24f)
                                        else Color(0x22FFFFFF)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) CameraYellow else Color(0x55FFFFFF),
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .clickable { onSelectStabilization(stab) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                                    .testTag("stab_mode_${stab.name.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(stab.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) CameraYellow else CameraTextPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Photographic Styles / Filters strip
            if (!uiState.mode.isVideoMode) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhotoFilter.entries.forEach { filter ->
                        FilterSwatchItem(
                            filter = filter,
                            selected = uiState.activeFilter == filter,
                            onClick = { onSelectFilter(filter) },
                        )
                    }
                }
            }

            // Exposure EV fine slider inside Settings sheet
            val minIdx = uiState.capabilities.exposureMinIndex
            val maxIdx = uiState.capabilities.exposureMaxIndex
            if (maxIdx > minIdx) {
                Row(
                    modifier =
                        Modifier.widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "%+.1f EV", uiState.exposureEv),
                        style = MaterialTheme.typography.labelMedium,
                        color =
                            if (uiState.exposureIndex == 0) CameraTextSecondary else CameraYellow,
                    )
                    Slider(
                        value = uiState.exposureIndex.toFloat(),
                        onValueChange = { onExposureChange(it.toInt()) },
                        valueRange = minIdx.toFloat()..maxIdx.toFloat(),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = CameraYellow,
                                activeTrackColor = CameraYellow,
                                inactiveTrackColor = CameraGlassBorder,
                            ),
                        modifier = Modifier.weight(1f).testTag("drawer_exposure_slider"),
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerControlChip(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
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
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) CameraYellow.copy(alpha = 0.22f)
                        else Color(0x44FFFFFF).copy(alpha = 0.14f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isActive) CameraYellow else Color(0x55FFFFFF),
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) CameraYellow else CameraTextPrimary,
                modifier = Modifier.size(19.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) CameraYellow else CameraTextSecondary,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun FilterSwatchItem(
    filter: PhotoFilter,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val swatchGradient = listOf(Color(filter.swatchStartHex), Color(filter.swatchEndHex))

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(4.dp)
                .testTag("filter_swatch_${filter.name.lowercase()}"),
    ) {
        Box(
            modifier =
                Modifier.size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(swatchGradient))
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) CameraYellow else Color(0x55FFFFFF),
                        shape = RoundedCornerShape(10.dp),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier.size(14.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f))
            )
        }
        Text(
            text = stringResource(filter.labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) CameraYellow else CameraTextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
