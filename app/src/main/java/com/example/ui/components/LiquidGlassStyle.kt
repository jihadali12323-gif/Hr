package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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

// Authentic iOS 26 / 27 Refractive Blurry Liquid Glass tokens:
// Deeply frosted backdrop blur + convex lens refraction + inner chromatic rim + specular highlight.
val LiquidGlassSpecularBorder: Brush =
    Brush.linearGradient(
        0.0f to Color(0xFAFFFFFF),
        0.24f to Color(0x66FFFFFF),
        0.50f to Color(0x22FFFFFF),
        0.76f to Color(0x5CFFFFFF),
        1.0f to Color(0xEAFFFFFF),
    )

val LiquidGlassInnerChromaticRim: Brush =
    Brush.linearGradient(
        0.0f to Color(0x68DCEEFF),
        0.36f to Color(0x20FFFFFF),
        0.66f to Color(0x26000000),
        1.0f to Color(0x5EFFF0D4),
    )

val LiquidGlassSurfaceFill: Brush =
    Brush.linearGradient(
        0.0f to Color(0x46FFFFFF),
        0.32f to Color(0x1CFFFFFF),
        0.68f to Color(0x10FFFFFF),
        1.0f to Color(0x34FFFFFF),
    )

val LiquidGlassBackdropTint: Color = Color(0x380D1119)

val LiquidTextShadow: Shadow =
    Shadow(
        color = Color(0xC0000000),
        offset = Offset(0f, 1.5f),
        blurRadius = 8f,
    )

/**
 * Applies genuine blurry, frosted, convex refractive iOS 26/27 Liquid Glass styling.
 * Samples and refracts the live blurred camera backdrop behind the element's root coordinates,
 * layered with translucent frosted haze, inner chromatic edge bevel, and diagonal specular rim.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape,
    cornerRadius: Dp = 22.dp,
    borderWidth: Dp = 1.4.dp,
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

                // Subtle 0.90x convex lens magnification on the sampled blur for optical refraction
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
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    alpha = 0.94f,
                )
            } else {
                // Fallback frosted dark obsidian base when camera preview frame isn't available yet
                drawRect(color = Color(0x7A121620))
            }

            // Frosted milky haze + translucent glass tint for readability & milky depth
            drawRect(color = tintColor)
            drawRect(brush = LiquidGlassSurfaceFill)

            drawContent()

            val inset = borderWidth.toPx() * 1.45f
            val r = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)

            // Inner convex chromatic refraction rim
            drawRoundRect(
                brush = LiquidGlassInnerChromaticRim,
                topLeft = Offset(inset, inset),
                size = Size(
                    (size.width - inset * 2f).coerceAtLeast(0f),
                    (size.height - inset * 2f).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius((r - inset).coerceAtLeast(0f)),
                style = Stroke(width = 1.35.dp.toPx()),
            )

            // Top-edge liquid caustic sheen
            drawRoundRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to Color(0x46FFFFFF),
                        0.26f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1.0f to Color(0x24FFFFFF),
                    ),
                cornerRadius = CornerRadius(r),
            )
        }
        .border(width = borderWidth, brush = LiquidGlassSpecularBorder, shape = shape)
}
