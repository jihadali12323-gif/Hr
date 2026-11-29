package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Immutable
data class GlassBackdropState(
    val blurredBitmap: ImageBitmap? = null,
    val rootWidthPx: Float = 0f,
    val rootHeightPx: Float = 0f,
)

val LocalGlassBackdrop = compositionLocalOf { GlassBackdropState() }

// Premium Cinematic Glass-Morphism Design Tokens:
// Semi-transparent obsidian base + frosted directional gradient + delicate architectural hairline borders.
val LiquidGlassSpecularBorder: Brush =
    Brush.linearGradient(
        0.0f to Color(0x66FFFFFF),
        0.28f to Color(0x28FFFFFF),
        0.62f to Color(0x14FFFFFF),
        1.0f to Color(0x42FFFFFF),
    )

val LiquidGlassInnerChromaticRim: Brush =
    Brush.linearGradient(
        0.0f to Color(0x32DCEEFF),
        0.38f to Color(0x12FFFFFF),
        0.72f to Color(0x1C000000),
        1.0f to Color(0x26FFF2D8),
    )

val LiquidGlassSurfaceFill: Brush =
    Brush.linearGradient(
        0.0f to Color(0x26FFFFFF),
        0.34f to Color(0x0DFFFFFF),
        0.68f to Color(0x06FFFFFF),
        1.0f to Color(0x1C04060A),
    )

val LiquidGlassBackdropTint: Color = Color(0x66090C12)

val LiquidTextShadow: Shadow =
    Shadow(
        color = Color(0xC8000000),
        offset = Offset(0f, 1.5f),
        blurRadius = 8f,
    )

/**
 * Reusable Cinematic Glass-Morphism container using Jetpack Compose's native [Modifier.blur]
 * on the sampled live camera backdrop layer beneath a semi-transparent obsidian tint and subtle borders,
 * keeping all foreground controls and typography razor-sharp.
 */
@Composable
fun CinematicGlassPanel(
    shape: Shape,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    blurRadius: Dp = 20.dp,
    borderWidth: Dp = 1.dp,
    tintColor: Color = LiquidGlassBackdropTint,
    borderBrush: Brush = LiquidGlassSpecularBorder,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    var rootBounds by remember { mutableStateOf<Rect?>(null) }

    Box(
        modifier =
            modifier
                .onGloballyPositioned { coords ->
                    rootBounds = coords.boundsInRoot()
                }
                .clip(shape)
                .border(width = borderWidth, brush = borderBrush, shape = shape)
    ) {
        // 1. Live blurred camera backdrop layer processed with Jetpack Compose BlurEffect
        Canvas(
            modifier =
                Modifier.matchParentSize()
                    .blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
        ) {
            val bmp = backdrop.blurredBitmap
            val bounds = rootBounds
            if (bmp != null &&
                bounds != null &&
                backdrop.rootWidthPx > 1f &&
                backdrop.rootHeightPx > 1f &&
                bounds.width > 1f &&
                bounds.height > 1f
            ) {
                val scaleX = bmp.width.toFloat() / backdrop.rootWidthPx
                val scaleY = bmp.height.toFloat() / backdrop.rootHeightPx
                val rawW = bounds.width * scaleX
                val rawH = bounds.height * scaleY
                val centerX = (bounds.left + bounds.width * 0.5f) * scaleX
                val centerY = (bounds.top + bounds.height * 0.5f) * scaleY

                val refractedW = (rawW * 0.90f).roundToInt().coerceIn(2, bmp.width)
                val refractedH = (rawH * 0.90f).roundToInt().coerceIn(2, bmp.height)
                val srcX =
                    (centerX - refractedW * 0.5f)
                        .roundToInt()
                        .coerceIn(0, (bmp.width - refractedW).coerceAtLeast(0))
                val srcY =
                    (centerY - refractedH * 0.5f)
                        .roundToInt()
                        .coerceIn(0, (bmp.height - refractedH).coerceAtLeast(0))

                drawImage(
                    image = bmp,
                    srcOffset = IntOffset(srcX, srcY),
                    srcSize = IntSize(refractedW, refractedH),
                    dstOffset = IntOffset.Zero,
                    dstSize =
                        IntSize(
                            size.width.roundToInt().coerceAtLeast(1),
                            size.height.roundToInt().coerceAtLeast(1),
                        ),
                    alpha = 0.94f,
                )
            } else {
                drawRect(color = Color(0x960D1119))
            }
        }

        // 2. Semi-transparent obsidian tint + frosted gradient + subtle inner bevel & top sheen
        Box(
            modifier =
                Modifier.matchParentSize()
                    .background(tintColor)
                    .background(LiquidGlassSurfaceFill)
                    .drawWithContent {
                        drawContent()
                        val inset = borderWidth.toPx() * 1.4f
                        val r = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
                        drawRoundRect(
                            brush = LiquidGlassInnerChromaticRim,
                            topLeft = Offset(inset, inset),
                            size =
                                Size(
                                    (size.width - inset * 2f).coerceAtLeast(0f),
                                    (size.height - inset * 2f).coerceAtLeast(0f),
                                ),
                            cornerRadius = CornerRadius((r - inset).coerceAtLeast(0f)),
                            style = Stroke(width = 0.85.dp.toPx()),
                        )
                        drawRoundRect(
                            brush =
                                Brush.verticalGradient(
                                    0.0f to Color(0x28FFFFFF),
                                    0.24f to Color.Transparent,
                                    0.85f to Color.Transparent,
                                    1.0f to Color(0x16000000),
                                ),
                            cornerRadius = CornerRadius(r),
                        )
                    }
        )

        // 3. Sharp foreground UI controls
        content()
    }
}

/**
 * Compact modifier for inline glass-morphism pills, toggles, and HUD capsules.
 * Samples and refracts the live blurred camera backdrop behind the element's root coordinates,
 * layered with semi-transparent obsidian haze, subtle inner rim, and hairline gradient border.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape,
    cornerRadius: Dp = 22.dp,
    borderWidth: Dp = 0.95.dp,
    tintColor: Color = LiquidGlassBackdropTint,
): Modifier = composed {
    val backdrop = LocalGlassBackdrop.current
    var rootBounds by remember { mutableStateOf<Rect?>(null) }

    this.onGloballyPositioned { coords ->
            rootBounds = coords.boundsInRoot()
        }
        .clip(shape)
        .drawWithContent {
            val bmp = backdrop.blurredBitmap
            val bounds = rootBounds
            if (bmp != null &&
                bounds != null &&
                backdrop.rootWidthPx > 1f &&
                backdrop.rootHeightPx > 1f &&
                bounds.width > 1f &&
                bounds.height > 1f
            ) {
                val scaleX = bmp.width.toFloat() / backdrop.rootWidthPx
                val scaleY = bmp.height.toFloat() / backdrop.rootHeightPx
                val rawW = bounds.width * scaleX
                val rawH = bounds.height * scaleY
                val centerX = (bounds.left + bounds.width * 0.5f) * scaleX
                val centerY = (bounds.top + bounds.height * 0.5f) * scaleY

                val refractedW = (rawW * 0.90f).roundToInt().coerceIn(2, bmp.width)
                val refractedH = (rawH * 0.90f).roundToInt().coerceIn(2, bmp.height)
                val srcX =
                    (centerX - refractedW * 0.5f)
                        .roundToInt()
                        .coerceIn(0, (bmp.width - refractedW).coerceAtLeast(0))
                val srcY =
                    (centerY - refractedH * 0.5f)
                        .roundToInt()
                        .coerceIn(0, (bmp.height - refractedH).coerceAtLeast(0))

                drawImage(
                    image = bmp,
                    srcOffset = IntOffset(srcX, srcY),
                    srcSize = IntSize(refractedW, refractedH),
                    dstOffset = IntOffset.Zero,
                    dstSize =
                        IntSize(
                            size.width.roundToInt().coerceAtLeast(1),
                            size.height.roundToInt().coerceAtLeast(1),
                        ),
                    alpha = 0.94f,
                )
            } else {
                drawRect(color = Color(0x960D1119))
            }

            // Semi-transparent obsidian haze + soft frosted sheen
            drawRect(color = tintColor)
            drawRect(brush = LiquidGlassSurfaceFill)

            drawContent()

            val inset = borderWidth.toPx() * 1.4f
            val r = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)

            // Subtle inner chromatic bevel
            drawRoundRect(
                brush = LiquidGlassInnerChromaticRim,
                topLeft = Offset(inset, inset),
                size =
                    Size(
                        (size.width - inset * 2f).coerceAtLeast(0f),
                        (size.height - inset * 2f).coerceAtLeast(0f),
                    ),
                cornerRadius = CornerRadius((r - inset).coerceAtLeast(0f)),
                style = Stroke(width = 0.8.dp.toPx()),
            )

            // Top-edge cinematic sheen
            drawRoundRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to Color(0x26FFFFFF),
                        0.24f to Color.Transparent,
                        0.84f to Color.Transparent,
                        1.0f to Color(0x16000000),
                    ),
                cornerRadius = CornerRadius(r),
            )
        }
        .border(width = borderWidth, brush = LiquidGlassSpecularBorder, shape = shape)
}
