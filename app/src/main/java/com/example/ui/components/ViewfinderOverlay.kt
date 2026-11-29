package com.example.ui.components

import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.media.ColorGradingUtils
import com.example.media.PortraitBlurProcessor
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.DrawerSection
import com.example.model.FocusLockState
import com.example.model.GridStyle
import com.example.model.PortraitBlurStyle
import com.example.model.PortraitLighting
import com.example.model.VideoStabilizationMode
import com.example.model.WhiteBalanceMode
import com.example.ui.formatShutterLabel
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.GridLineColor
import com.example.ui.theme.LocalAccentColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun ViewfinderStage(
    uiState: CameraUiState,
    onPreviewViewReady: (PreviewView) -> Unit,
    onGlassBackdropUpdated: (ImageBitmap?) -> Unit,
    onTapFocus: (x: Float, y: Float, width: Float, height: Float) -> Unit,
    onLongPressFocusLock: (x: Float, y: Float, width: Float, height: Float) -> Unit,
    onUnlockFocus: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccentColor.current
    val currentZoom by rememberUpdatedState(uiState.zoomRatio)
    val minZoom by rememberUpdatedState(uiState.capabilities.minZoomRatio)
    val maxZoom by rememberUpdatedState(uiState.capabilities.maxZoomRatio)
    val currentAperture by rememberUpdatedState(uiState.portraitAperture)
    val currentBlurStyle by rememberUpdatedState(uiState.portraitBlurStyle)
    val currentPortraitFocal by rememberUpdatedState(uiState.portraitFocalPoint)
    val currentMode by rememberUpdatedState(uiState.mode)

    var previewViewLocal by remember { mutableStateOf<PreviewView?>(null) }
    var liveBokehBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(previewViewLocal, uiState.isCapturing) {
        val pv = previewViewLocal ?: return@LaunchedEffect
        while (isActive) {
            val frame = runCatching { pv.bitmap }.getOrNull()
            if (frame != null) {
                val isPortrait = currentMode == CameraMode.PORTRAIT
                val aperture = currentAperture
                val style = currentBlurStyle
                val focal = currentPortraitFocal

                val (glassBlur, portraitBokeh) =
                    withContext(Dispatchers.Default) {
                        try {
                            val glass = PortraitBlurProcessor.createGlassBackdropBlur(frame)
                            val bokeh =
                                if (isPortrait &&
                                    PortraitBlurProcessor.apertureToStrength(aperture) >= 0.04f
                                ) {
                                    PortraitBlurProcessor.createLiveBokehPreview(
                                        source = frame,
                                        aperture = aperture,
                                        style = style,
                                        focusNormX = focal.normalizedX,
                                        focusNormY = focal.normalizedY,
                                    )
                                } else {
                                    null
                                }
                            glass to bokeh
                        } finally {
                            frame.recycle()
                        }
                    }
                onGlassBackdropUpdated(glassBlur)
                liveBokehBitmap = portraitBokeh
            } else {
                liveBokehBitmap = null
            }
            delay(55L)
        }
    }

    val shutterBlinkAlpha = remember { Animatable(0f) }
    LaunchedEffect(uiState.shutterFlashTick) {
        if (uiState.shutterFlashTick > 0L) {
            shutterBlinkAlpha.snapTo(0.85f)
            shutterBlinkAlpha.animateTo(0f, animationSpec = tween(durationMillis = 150))
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(CameraBlack)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            onTapFocus(
                                offset.x,
                                offset.y,
                                size.width.toFloat(),
                                size.height.toFloat(),
                            )
                        },
                        onLongPress = { offset ->
                            onLongPressFocusLock(
                                offset.x,
                                offset.y,
                                size.width.toFloat(),
                                size.height.toFloat(),
                            )
                        },
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val zoomFactor = event.calculateZoom()
                                if (abs(zoomFactor - 1f) > 0.004f) {
                                    val next =
                                        (currentZoom * zoomFactor).coerceIn(minZoom, maxZoom)
                                    onPinchZoom(next)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            if (event.changes.all { !it.pressed }) break
                        }
                    }
                }
                .testTag("camera_viewfinder")
    ) {
        val combinedColorFilter =
            remember(
                uiState.activeFilter,
                uiState.colorGrading,
                uiState.isFilterEnabled,
                uiState.mode,
                uiState.portraitLighting,
            ) {
                ColorGradingUtils.buildColorFilter(
                    filter = uiState.activeFilter,
                    grading = uiState.colorGrading,
                    mode = uiState.mode,
                    portraitLighting = uiState.portraitLighting,
                    isFilterEnabled = uiState.isFilterEnabled,
                )
            }

        val isHorizonLockActive =
            uiState.mode.isVideoMode &&
                uiState.stabilizationMode == VideoStabilizationMode.HORIZON_LOCK
        val isSteadyActive =
            uiState.mode.isVideoMode &&
                uiState.stabilizationMode == VideoStabilizationMode.STEADY

        val targetCounterRoll =
            if (isHorizonLockActive && uiState.hasAccelerometer) -uiState.continuousRollDegrees
            else 0f
        val animatedCounterRoll by
            animateFloatAsState(
                targetValue = targetCounterRoll,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                label = "horizonLockRoll",
            )
        val lockCropScale by
            animateFloatAsState(
                targetValue =
                    when {
                        isHorizonLockActive -> 1.34f
                        isSteadyActive -> 1.08f
                        else -> 1.0f
                    },
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                label = "horizonLockScale",
            )

        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewLocal = this
                    onPreviewViewReady(this)
                }
            },
            update = { pv ->
                if (combinedColorFilter != null) {
                    val paint = Paint().apply { colorFilter = combinedColorFilter }
                    pv.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
                } else {
                    pv.setLayerType(View.LAYER_TYPE_NONE, null)
                }
            },
            modifier =
                Modifier.fillMaxSize().graphicsLayer {
                    rotationZ = animatedCounterRoll
                    scaleX = lockCropScale
                    scaleY = lockCropScale
                },
        )

        // Live Optical Depth-of-Field Bokeh Blur & Portrait Lighting Backdrop
        if (uiState.mode == CameraMode.PORTRAIT) {
            val focusX = uiState.portraitFocalPoint.normalizedX
            val focusY = uiState.portraitFocalPoint.normalizedY
            val bokeh = liveBokehBitmap
            if (bokeh != null) {
                Canvas(
                    modifier =
                        Modifier.fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                ) {
                    drawImage(
                        image = bokeh,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    )
                    val cx = size.width * focusX
                    val cy = size.height * focusY
                    if (uiState.portraitBlurStyle == PortraitBlurStyle.TILT_SHIFT) {
                        val halfBand = size.height * 0.24f
                        val topY = (cy - halfBand).coerceAtLeast(0f)
                        val bottomY = (cy + halfBand).coerceAtMost(size.height)
                        drawRect(
                            brush =
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.22f to Color.Black.copy(alpha = 0.82f),
                                    0.50f to Color.Black,
                                    0.78f to Color.Black.copy(alpha = 0.82f),
                                    1.0f to Color.Transparent,
                                    startY = topY,
                                    endY = bottomY,
                                ),
                            blendMode = BlendMode.DstOut,
                        )
                    } else {
                        val rx = size.width * 0.44f
                        val ry = size.height * 0.48f
                        withTransform({
                            translate(left = cx, top = cy)
                            scale(scaleX = rx, scaleY = ry, pivot = Offset.Zero)
                        }) {
                            drawCircle(
                                brush =
                                    Brush.radialGradient(
                                        0.0f to Color.Black,
                                        0.42f to Color.Black.copy(alpha = 0.94f),
                                        0.74f to Color.Black.copy(alpha = 0.60f),
                                        1.0f to Color.Transparent,
                                        center = Offset.Zero,
                                        radius = 1f,
                                    ),
                                center = Offset.Zero,
                                radius = 1f,
                                blendMode = BlendMode.DstOut,
                            )
                        }
                    }
                }
            }

            when (uiState.portraitLighting) {
                PortraitLighting.CONTOUR,
                PortraitLighting.STAGE,
                PortraitLighting.STAGE_MONO -> {
                    val edgeAlpha =
                        when (uiState.portraitLighting) {
                            PortraitLighting.CONTOUR -> 0.46f
                            PortraitLighting.STAGE -> 0.82f
                            PortraitLighting.STAGE_MONO -> 0.88f
                            else -> 0f
                        }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(
                            brush =
                                Brush.radialGradient(
                                    0.36f to Color.Transparent,
                                    1.0f to Color.Black.copy(alpha = edgeAlpha),
                                    center = Offset(size.width * focusX, size.height * focusY),
                                    radius = size.minDimension * 0.68f,
                                )
                        )
                    }
                }
                PortraitLighting.HIGH_KEY_MONO -> {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(
                            brush =
                                Brush.radialGradient(
                                    0.40f to Color.Transparent,
                                    1.0f to Color.White.copy(alpha = 0.84f),
                                    center = Offset(size.width * focusX, size.height * focusY),
                                    radius = size.minDimension * 0.72f,
                                )
                        )
                    }
                }
                PortraitLighting.NATURAL,
                PortraitLighting.STUDIO -> Unit
            }
        }

        // Aspect Framing Guide when 1:1 Square is selected
        if (uiState.effectiveAspectRatio == AspectRatioOption.SQUARE) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val squareSide = size.width
                val topY = ((size.height - squareSide) * 0.36f).coerceAtLeast(0f)
                val bottomY = (topY + squareSide).coerceAtMost(size.height)
                drawRect(
                    color = Color.Black.copy(alpha = 0.36f),
                    topLeft = Offset.Zero,
                    size = androidx.compose.ui.geometry.Size(size.width, topY),
                )
                drawRect(
                    color = Color.Black.copy(alpha = 0.36f),
                    topLeft = Offset(0f, bottomY),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height - bottomY),
                )
            }
        }

        // Selectable Composition Grid Overlays
        when (uiState.gridStyle) {
            GridStyle.OFF -> Unit
            GridStyle.RULE_OF_THIRDS -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 0.8.dp.toPx()
                    val thirdW = size.width / 3f
                    val thirdH = size.height / 3f
                    drawLine(GridLineColor, Offset(thirdW, 0f), Offset(thirdW, size.height), stroke)
                    drawLine(GridLineColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), stroke)
                    drawLine(GridLineColor, Offset(0f, thirdH), Offset(size.width, thirdH), stroke)
                    drawLine(GridLineColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), stroke)
                }
            }
            GridStyle.GOLDEN_RATIO -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 0.8.dp.toPx()
                    val phiA = 0.382f
                    val phiB = 0.618f
                    drawLine(GridLineColor, Offset(size.width * phiA, 0f), Offset(size.width * phiA, size.height), stroke)
                    drawLine(GridLineColor, Offset(size.width * phiB, 0f), Offset(size.width * phiB, size.height), stroke)
                    drawLine(GridLineColor, Offset(0f, size.height * phiA), Offset(size.width, size.height * phiA), stroke)
                    drawLine(GridLineColor, Offset(0f, size.height * phiB), Offset(size.width, size.height * phiB), stroke)
                }
            }
            GridStyle.SQUARE_4X4 -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 0.75.dp.toPx()
                    for (i in 1..3) {
                        val x = size.width * (i / 4f)
                        val y = size.height * (i / 4f)
                        drawLine(GridLineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                        drawLine(GridLineColor, Offset(0f, y), Offset(size.width, y), stroke)
                    }
                }
            }
            GridStyle.CROSSHAIR -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 0.9.dp.toPx()
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawLine(GridLineColor, Offset(cx, 0f), Offset(cx, size.height), stroke)
                    drawLine(GridLineColor, Offset(0f, cy), Offset(size.width, cy), stroke)
                }
            }
        }

        // Center Crosshair Level (+)
        if (uiState.showLevel) {
            val roll = if (uiState.hasAccelerometer) uiState.rollDegrees else 0f
            val isLevel = abs(roll) < 1.5f
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height * 0.45f
                val span = 22.dp.toPx()
                val innerGap = 5.dp.toPx()
                val baseStroke = 1.25.dp.toPx()
                val activeStroke = 1.8.dp.toPx()

                drawLine(
                    color = CameraTextPrimary.copy(alpha = 0.55f),
                    start = Offset(cx - span, cy),
                    end = Offset(cx + span, cy),
                    strokeWidth = baseStroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = CameraTextPrimary.copy(alpha = 0.55f),
                    start = Offset(cx, cy - span),
                    end = Offset(cx, cy + span),
                    strokeWidth = baseStroke,
                    cap = StrokeCap.Round,
                )

                rotate(degrees = -roll, pivot = Offset(cx, cy)) {
                    val accentColor =
                        if (isLevel) accent else accent.copy(alpha = 0.82f)
                    drawLine(
                        color = accentColor,
                        start = Offset(cx - span * 0.85f, cy),
                        end = Offset(cx - innerGap, cy),
                        strokeWidth = activeStroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = accentColor,
                        start = Offset(cx + innerGap, cy),
                        end = Offset(cx + span * 0.85f, cy),
                        strokeWidth = activeStroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = accentColor,
                        start = Offset(cx, cy - span * 0.85f),
                        end = Offset(cx, cy - innerGap),
                        strokeWidth = activeStroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = accentColor,
                        start = Offset(cx, cy + innerGap),
                        end = Offset(cx, cy + span * 0.85f),
                        strokeWidth = activeStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // Horizon Lock HUD Badge
        if (uiState.mode.isVideoMode &&
            uiState.stabilizationMode == VideoStabilizationMode.HORIZON_LOCK
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height * 0.45f
                val halfBar = 58.dp.toPx()
                drawLine(
                    color = accent.copy(alpha = 0.85f),
                    start = Offset(cx - halfBar, cy),
                    end = Offset(cx - 14.dp.toPx(), cy),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent.copy(alpha = 0.85f),
                    start = Offset(cx + 14.dp.toPx(), cy),
                    end = Offset(cx + halfBar, cy),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            Row(
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = 92.dp)
                        .liquidGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            cornerRadius = 16.dp,
                            tintColor = accent.copy(alpha = 0.20f),
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("horizon_lock_hud"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text =
                        String.format(
                            Locale.US,
                            "HORIZON LOCK · %+.0f°",
                            uiState.continuousRollDegrees,
                        ),
                    style = MaterialTheme.typography.labelSmall.copy(shadow = LiquidTextShadow),
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                )
            }
        }

        // Compact Pro Manual Override Telemetry Pill (visible when Pro overrides are active and drawer closed)
        val manual = uiState.manualControls
        if (manual.hasAnyManualOverride &&
            uiState.drawerSection == DrawerSection.NONE &&
            !uiState.isRecording
        ) {
            val parts =
                buildList {
                    if (!manual.isIsoAuto) add("ISO ${manual.isoValue}")
                    if (!manual.isShutterAuto) add(formatShutterLabel(manual.shutterSpeedNs))
                    if (manual.isManualFocus) add("MF")
                    if (manual.whiteBalance != WhiteBalanceMode.AUTO) add(manual.whiteBalance.label)
                }
            Text(
                text = parts.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall.copy(shadow = LiquidTextShadow),
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = 66.dp)
                        .liquidGlassSurface(shape = RoundedCornerShape(12.dp), cornerRadius = 12.dp)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                        .testTag("pro_telemetry_hud"),
            )
        }

        // Persistent AE/AF Focus Lock Badge
        AnimatedVisibility(
            visible = uiState.isFocusLocked && !uiState.isRecording && !manual.isManualFocus,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut(),
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .padding(
                        top =
                            if (uiState.mode.isVideoMode &&
                                uiState.stabilizationMode == VideoStabilizationMode.HORIZON_LOCK
                            ) {
                                126.dp
                            } else {
                                92.dp
                            }
                    ),
        ) {
            val lockLabel =
                if (uiState.focusLockState == FocusLockState.FOCUSING) "FOCUSING..."
                else if (uiState.mode == CameraMode.PORTRAIT)
                    stringResource(R.string.label_portrait_focus_locked)
                else stringResource(R.string.label_af_ae_lock)

            Row(
                modifier =
                    Modifier.liquidGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            cornerRadius = 16.dp,
                            tintColor = accent.copy(alpha = 0.22f),
                        )
                        .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onUnlockFocus)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("af_ae_lock_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = stringResource(R.string.cd_focus_lock),
                    tint = accent,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = lockLabel,
                    style = MaterialTheme.typography.labelSmall.copy(shadow = LiquidTextShadow),
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                )
            }
        }

        // Focus Reticle
        if (!manual.isManualFocus) {
            val activeFocus = uiState.focusPoint
            if (activeFocus != null) {
                FocusReticleOverlay(
                    normalizedX = activeFocus.normalizedX,
                    normalizedY = activeFocus.normalizedY,
                    focusId = activeFocus.id,
                    isLocked = uiState.isFocusLocked,
                    accent = accent,
                    isSubtleAuto = false,
                )
            } else if (!uiState.isRecording) {
                FocusReticleOverlay(
                    normalizedX = 0.5f,
                    normalizedY = 0.45f,
                    focusId = 0L,
                    isLocked = false,
                    accent = accent,
                    isSubtleAuto = true,
                )
            }
        }

        // Countdown Timer Numeral Overlay
        AnimatedVisibility(
            visible = uiState.countdownRemaining > 0,
            enter = scaleIn(initialScale = 0.7f) + fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center).padding(bottom = 80.dp),
        ) {
            Text(
                text = uiState.countdownRemaining.toString(),
                style = MaterialTheme.typography.displayLarge,
                fontSize = 84.sp,
                color = CameraTextPrimary.copy(alpha = 0.92f),
                modifier = Modifier.testTag("countdown_overlay_text"),
            )
        }

        // Shutter Capture Blink Overlay
        if (shutterBlinkAlpha.value > 0.01f) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = shutterBlinkAlpha.value))
            )
        }

        // Front Camera Screen Flash Overlay
        if (uiState.screenFlashActive) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFFFFF8E8)))
        }
    }
}

@Composable
private fun FocusReticleOverlay(
    normalizedX: Float,
    normalizedY: Float,
    focusId: Long,
    isLocked: Boolean,
    accent: Color,
    isSubtleAuto: Boolean = false,
) {
    val reticleScale = remember(focusId) { Animatable(if (isSubtleAuto) 1f else 1.22f) }
    LaunchedEffect(focusId) {
        if (!isSubtleAuto) {
            reticleScale.animateTo(
                targetValue = 1f,
                animationSpec =
                    spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
            )
        }
    }

    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val boxDp = 98.dp
        val boxPx = with(density) { boxDp.toPx() }
        val centerX = normalizedX * constraints.maxWidth
        val centerY = normalizedY * constraints.maxHeight

        Canvas(
            modifier =
                Modifier.offset {
                        IntOffset(
                            x = (centerX - boxPx / 2f).roundToInt(),
                            y = (centerY - boxPx / 2f).roundToInt(),
                        )
                    }
                    .size(boxDp)
        ) {
            val s = reticleScale.value
            val len = size.width * s
            val o = (size.width - len) / 2f
            val corner = 18.dp.toPx()
            val stroke = if (isSubtleAuto) 1.4.dp.toPx() else 2.2.dp.toPx()
            val bracketColor =
                when {
                    isLocked -> accent.copy(alpha = 0.96f)
                    isSubtleAuto -> Color.White.copy(alpha = 0.24f)
                    else -> Color.White.copy(alpha = 0.94f)
                }

            drawLine(bracketColor, Offset(o, o), Offset(o + corner, o), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(o, o), Offset(o, o + corner), stroke, StrokeCap.Round)

            drawLine(bracketColor, Offset(o + len - corner, o), Offset(o + len, o), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(o + len, o), Offset(o + len, o + corner), stroke, StrokeCap.Round)

            drawLine(bracketColor, Offset(o, o + len - corner), Offset(o, o + len), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(o, o + len), Offset(o + corner, o + len), stroke, StrokeCap.Round)

            drawLine(bracketColor, Offset(o + len - corner, o + len), Offset(o + len, o + len), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(o + len, o + len - corner), Offset(o + len, o + len), stroke, StrokeCap.Round)
        }
    }
}
