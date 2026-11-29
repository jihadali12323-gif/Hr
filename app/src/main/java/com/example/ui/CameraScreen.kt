package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.R
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.DrawerSection
import com.example.ui.components.ColorStylesSheet
import com.example.ui.components.GlassBackdropState
import com.example.ui.components.IosShutterButton
import com.example.ui.components.LiquidGlassBackdropTint
import com.example.ui.components.LiquidGlassSpecularBorder
import com.example.ui.components.LiquidGlassSurfaceFill
import com.example.ui.components.LiquidGlassZoomDeck
import com.example.ui.components.LocalGlassBackdrop
import com.example.ui.components.ProDrawerTray
import com.example.ui.components.QuickReviewSheet
import com.example.ui.components.TopControlBar
import com.example.ui.components.ViewfinderStage
import com.example.ui.components.formatZoomLabel
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraSurface
import com.example.ui.theme.CameraTextMuted
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.CameraYellow
import java.util.Locale

@Composable
fun CameraScreen(
    viewModel: CameraViewModel = viewModel(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var audioPermissionPrompted by remember { mutableStateOf(false) }

    val cameraPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasCameraPermission = granted
        }

    val audioPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasAudioPermission = granted
            audioPermissionPrompted = true
            viewModel.onShutterPressed(hasAudioPermission = granted)
        }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    BackHandler(enabled = uiState.drawerSection != DrawerSection.NONE && !uiState.isGalleryOpen) {
        viewModel.closeDrawer()
    }

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    LaunchedEffect(
        hasCameraPermission,
        previewViewRef,
        uiState.isFrontCamera,
        uiState.mode.isVideoMode,
        uiState.mode == CameraMode.SLO_MO,
        uiState.videoResolution,
        uiState.stabilizationMode,
    ) {
        val pv = previewViewRef ?: return@LaunchedEffect
        if (hasCameraPermission) {
            viewModel.bindCamera(lifecycleOwner, pv)
        }
    }

    val handleShutter: () -> Unit = {
        if (
            uiState.mode.isVideoMode &&
                !uiState.isRecording &&
                !hasAudioPermission &&
                !audioPermissionPrompted
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.onShutterPressed(hasAudioPermission = hasAudioPermission)
        }
    }

    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var glassBackdropBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    CompositionLocalProvider(
        LocalGlassBackdrop provides
            GlassBackdropState(
                blurredBitmap = glassBackdropBitmap,
                rootWidthPx = rootSize.width.toFloat(),
                rootHeightPx = rootSize.height.toFloat(),
            )
    ) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(CameraBlack)
                    .onSizeChanged { rootSize = it }
        ) {
            if (!hasCameraPermission) {
                CameraPermissionPrompt(
                    onRequestPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isLandscape = maxWidth > maxHeight
                    if (isLandscape) {
                        LandscapeCameraLayout(
                            uiState = uiState,
                            viewModel = viewModel,
                            onPreviewViewReady = { previewViewRef = it },
                            onGlassBackdropUpdated = { glassBackdropBitmap = it },
                            onShutterClick = handleShutter,
                        )
                    } else {
                        PortraitCameraLayout(
                            uiState = uiState,
                            viewModel = viewModel,
                            onPreviewViewReady = { previewViewRef = it },
                            onGlassBackdropUpdated = { glassBackdropBitmap = it },
                            onShutterClick = handleShutter,
                        )
                    }
                }
            }

            // Full-Screen Quick Review Lightbox
            AnimatedVisibility(
                visible = uiState.isGalleryOpen,
                enter = fadeIn() + slideInVertically { it / 8 },
                exit = fadeOut() + slideOutVertically { it / 8 },
            ) {
                QuickReviewSheet(
                    items = uiState.capturedItems,
                    initialIndex = uiState.gallerySelectedIndex,
                    onClose = viewModel::closeGallery,
                    onDelete = viewModel::deleteMedia,
                )
            }
        }
    }
}

@Composable
private fun PortraitCameraLayout(
    uiState: CameraUiState,
    viewModel: CameraViewModel,
    onPreviewViewReady: (PreviewView) -> Unit,
    onGlassBackdropUpdated: (ImageBitmap?) -> Unit,
    onShutterClick: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(CameraBlack)) {
        // Full-bleed live camera feed behind both the top bar and translucent Liquid Glass dome
        ViewfinderStage(
            uiState = uiState,
            onPreviewViewReady = onPreviewViewReady,
            onGlassBackdropUpdated = onGlassBackdropUpdated,
            onTapFocus = viewModel::onViewfinderTap,
            onLongPressFocusLock = viewModel::onViewfinderLongPress,
            onUnlockFocus = viewModel::unlockFocus,
            onPinchZoom = viewModel::setZoomRatio,
            modifier = Modifier.fillMaxSize(),
        )

        // Top Bar + Expandable Liquid Glass Settings & Color Styles Drawers
        Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            TopControlBar(
                uiState = uiState,
                onFlashClick = viewModel::cycleFlash,
                onToggleLevel = viewModel::toggleLevel,
                onFormatBadgeClick = viewModel::cycleTopFormatBadge,
                onStabilizationClick = viewModel::cycleStabilizationMode,
                onColorStylesToggle = { viewModel.toggleDrawer(DrawerSection.COLOR_STYLES) },
                onSettingsToggle = { viewModel.toggleDrawer(DrawerSection.PRO_CONTROLS) },
            )

            ProDrawerTray(
                uiState = uiState,
                onTimerClick = viewModel::cycleTimer,
                onAspectRatioClick = { viewModel.setAspectRatio(uiState.aspectRatio.next()) },
                onSelectVideoResolution = viewModel::setVideoResolution,
                onSelectStabilization = viewModel::setStabilizationMode,
                onExposureChange = viewModel::setExposureIndex,
                onToggleGrid = viewModel::toggleGrid,
                onToggleLevel = viewModel::toggleLevel,
                onSelectFilter = viewModel::setFilter,
            )

            ColorStylesSheet(
                uiState = uiState,
                onSelectFilter = viewModel::setFilter,
                onUpdateGrading = viewModel::updateColorGrading,
                onReset = viewModel::resetColorStyle,
                onClose = viewModel::closeDrawer,
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = uiState.statusBanner != null,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
            ) {
                uiState.statusBanner?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = CameraBlack,
                        fontWeight = FontWeight.SemiBold,
                        modifier =
                            Modifier.clip(RoundedCornerShape(16.dp))
                                .background(CameraYellow)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("status_banner"),
                    )
                }
            }
        }

        // Bottom Liquid Glass Zoom Pill / Semi-Circular Curved Wheel + Portrait Blur + Bottom Controls
        if (uiState.countdownRemaining == 0) {
            LiquidGlassZoomDeck(
                uiState = uiState,
                onZoomSelected = viewModel::setZoomRatio,
                onZoomPresetSelected = viewModel::animateZoomTo,
                onZoomDragStart = viewModel::onZoomDragStart,
                onZoomDragEnd = viewModel::onZoomDragEnd,
                onToggleDial = viewModel::setZoomDialExpanded,
                onSelectMode = viewModel::selectMode,
                onSelectPortraitLighting = viewModel::setPortraitLighting,
                onSelectPortraitBlurStyle = viewModel::setPortraitBlurStyle,
                onPortraitApertureChange = viewModel::setPortraitAperture,
                onTogglePortraitDepth = viewModel::togglePortraitDepthSlider,
                onShutterClick = onShutterClick,
                onFlipCamera = viewModel::flipCamera,
                onOpenGallery = { viewModel.openGallery(0) },
                onTogglePauseRecording = viewModel::togglePauseRecording,
                onCaptureVideoSnapshot = viewModel::captureVideoSnapshot,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun LandscapeCameraLayout(
    uiState: CameraUiState,
    viewModel: CameraViewModel,
    onPreviewViewReady: (PreviewView) -> Unit,
    onGlassBackdropUpdated: (ImageBitmap?) -> Unit,
    onShutterClick: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize().background(CameraBlack)) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            ViewfinderStage(
                uiState = uiState,
                onPreviewViewReady = onPreviewViewReady,
                onGlassBackdropUpdated = onGlassBackdropUpdated,
                onTapFocus = viewModel::onViewfinderTap,
                onLongPressFocusLock = viewModel::onViewfinderLongPress,
                onUnlockFocus = viewModel::unlockFocus,
                onPinchZoom = viewModel::setZoomRatio,
            )

            Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                TopControlBar(
                    uiState = uiState,
                    onFlashClick = viewModel::cycleFlash,
                    onToggleLevel = viewModel::toggleLevel,
                    onFormatBadgeClick = viewModel::cycleTopFormatBadge,
                    onStabilizationClick = viewModel::cycleStabilizationMode,
                    onColorStylesToggle = { viewModel.toggleDrawer(DrawerSection.COLOR_STYLES) },
                    onSettingsToggle = { viewModel.toggleDrawer(DrawerSection.PRO_CONTROLS) },
                )
                ProDrawerTray(
                    uiState = uiState,
                    onTimerClick = viewModel::cycleTimer,
                    onAspectRatioClick = { viewModel.setAspectRatio(uiState.aspectRatio.next()) },
                    onSelectVideoResolution = viewModel::setVideoResolution,
                    onSelectStabilization = viewModel::setStabilizationMode,
                    onExposureChange = viewModel::setExposureIndex,
                    onToggleGrid = viewModel::toggleGrid,
                    onToggleLevel = viewModel::toggleLevel,
                    onSelectFilter = viewModel::setFilter,
                )
                ColorStylesSheet(
                    uiState = uiState,
                    onSelectFilter = viewModel::setFilter,
                    onUpdateGrading = viewModel::updateColorGrading,
                    onReset = viewModel::resetColorStyle,
                    onClose = viewModel::closeDrawer,
                )
            }

            // Landscape Liquid Glass Zoom Slider Pill
            if (uiState.countdownRemaining == 0) {
                Row(
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 14.dp)
                            .widthIn(max = 340.dp)
                            .liquidGlassSurface(
                                shape = RoundedCornerShape(24.dp),
                                cornerRadius = 24.dp,
                            )
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${formatZoomLabel(uiState.zoomRatio)}x",
                        style = MaterialTheme.typography.labelLarge,
                        color = CameraYellow,
                    )
                    Slider(
                        value = uiState.zoomRatio,
                        onValueChange = viewModel::setZoomRatio,
                        valueRange =
                            uiState.capabilities.minZoomRatio..uiState.capabilities.maxZoomRatio
                                .coerceAtLeast(uiState.capabilities.minZoomRatio + 0.5f),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = CameraYellow,
                                activeTrackColor = CameraYellow,
                                inactiveTrackColor = CameraGlassBorder,
                            ),
                        modifier = Modifier.weight(1f).testTag("landscape_zoom_slider"),
                    )
                }
            }
        }

        // Trailing Liquid Glass Shutter & Mode Rail for Tablets / Landscape Phones
        Column(
            modifier =
                Modifier.width(142.dp)
                    .fillMaxHeight()
                    .background(Color(0xAA0D0D11))
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = 16.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CameraMode.entries.forEach { mode ->
                    val selected = mode == uiState.mode
                    val raw = stringResource(mode.labelRes)
                    val title =
                        raw.lowercase(Locale.getDefault()).replaceFirstChar {
                            it.titlecase(Locale.getDefault())
                        }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) CameraYellow else CameraTextSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier =
                            Modifier.clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !uiState.isRecording) {
                                    viewModel.selectMode(mode)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            IosShutterButton(
                isVideoMode = uiState.mode.isVideoMode,
                isRecording = uiState.isRecording,
                isCountdownActive = uiState.countdownRemaining > 0,
                enabled = uiState.cameraAvailable && !uiState.isCapturing,
                onClick = onShutterClick,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val latest = uiState.capturedItems.firstOrNull()
                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LiquidGlassBackdropTint)
                            .background(LiquidGlassSurfaceFill)
                            .border(1.25.dp, LiquidGlassSpecularBorder, RoundedCornerShape(12.dp))
                            .clickable(enabled = !uiState.isRecording) { viewModel.openGallery(0) }
                            .testTag("landscape_gallery_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (latest != null) {
                        AsyncImage(
                            model = latest.uri,
                            contentDescription = stringResource(R.string.cd_gallery_preview),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.cd_gallery_preview),
                            tint = CameraTextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(LiquidGlassBackdropTint)
                            .background(LiquidGlassSurfaceFill)
                            .border(1.25.dp, LiquidGlassSpecularBorder, CircleShape)
                            .clickable(enabled = !uiState.isRecording) { viewModel.flipCamera() }
                            .testTag("landscape_flip_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cached,
                        contentDescription = stringResource(R.string.cd_flip_camera),
                        tint = CameraTextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionPrompt(onRequestPermission: () -> Unit) {
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(CameraBlack)
                .padding(24.dp)
                .statusBarsPadding()
                .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier.widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(CameraSurface)
                    .border(1.dp, CameraGlassBorder, RoundedCornerShape(28.dp))
                    .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier.size(72.dp)
                        .clip(CircleShape)
                        .background(CameraYellow.copy(alpha = 0.14f))
                        .border(1.5.dp, CameraYellow.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = CameraYellow,
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.titleLarge,
                color = CameraTextPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.permission_description),
                style = MaterialTheme.typography.bodyLarge,
                color = CameraTextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.audio_permission_note),
                style = MaterialTheme.typography.bodyMedium,
                color = CameraTextMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRequestPermission,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = CameraYellow,
                        contentColor = CameraBlack,
                    ),
                shape = RoundedCornerShape(24.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .height(50.dp)
                        .testTag("grant_camera_permission_button"),
            ) {
                Text(
                    text = stringResource(R.string.permission_grant_button),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
