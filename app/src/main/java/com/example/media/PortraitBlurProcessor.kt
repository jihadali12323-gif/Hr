package com.example.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.PortraitBlurStyle
import com.example.model.PortraitLighting
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object PortraitBlurProcessor {

    /**
     * Converts an f-stop aperture (f/1.4 .. f/16.0) into a normalized blur strength (1.0 .. 0.0).
     */
    fun apertureToStrength(aperture: Float): Float {
        val clamped = aperture.coerceIn(1.4f, 16f)
        val logMin = ln(1.4f)
        val logMax = ln(16f)
        return (1f - ((ln(clamped) - logMin) / (logMax - logMin))).coerceIn(0f, 1f)
    }

    /**
     * Multi-pass separable anisotropic box blur (2 passes approximate a smooth Gaussian optical blur).
     */
    fun smoothOpticalBlur(
        source: Bitmap,
        radiusX: Int,
        radiusY: Int,
        passes: Int = 2,
        highlightBloom: Float = 0f,
    ): Bitmap {
        val rx = radiusX.coerceIn(1, 36)
        val ry = radiusY.coerceIn(1, 36)
        val w = source.width
        val h = source.height
        val pix = IntArray(w * h)
        source.getPixels(pix, 0, w, 0, 0, w, h)

        val temp = IntArray(w * h)
        val divX = rx * 2 + 1
        val divY = ry * 2 + 1

        repeat(passes.coerceIn(1, 3)) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOffset = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -rx..rx) {
                    val px = pix[rowOffset + i.coerceIn(0, w - 1)]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (x in 0 until w) {
                    temp[rowOffset + x] =
                        (0xFF shl 24) or
                            ((rSum / divX) shl 16) or
                            ((gSum / divX) shl 8) or
                            (bSum / divX)

                    val outIdx = (x - rx).coerceIn(0, w - 1)
                    val inIdx = (x + rx + 1).coerceIn(0, w - 1)
                    val pOut = pix[rowOffset + outIdx]
                    val pIn = pix[rowOffset + inIdx]
                    rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                    gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                    bSum += (pIn and 0xFF) - (pOut and 0xFF)
                }
            }

            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -ry..ry) {
                    val py = temp[i.coerceIn(0, h - 1) * w + x]
                    rSum += (py shr 16) and 0xFF
                    gSum += (py shr 8) and 0xFF
                    bSum += py and 0xFF
                }
                for (y in 0 until h) {
                    var r = rSum / divY
                    var g = gSum / divY
                    var b = bSum / divY
                    if (highlightBloom > 0.01f) {
                        val luma = (r * 77 + g * 150 + b * 29) shr 8
                        if (luma > 165) {
                            val boost = ((luma - 165) * highlightBloom * 0.48f).roundToInt()
                            r = (r + boost).coerceAtMost(255)
                            g = (g + boost).coerceAtMost(255)
                            b = (b + boost).coerceAtMost(255)
                        }
                    }
                    pix[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

                    val outIdx = (y - ry).coerceIn(0, h - 1)
                    val inIdx = (y + ry + 1).coerceIn(0, h - 1)
                    val pOut = temp[outIdx * w + x]
                    val pIn = temp[inIdx * w + x]
                    rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                    gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                    bSum += (pIn and 0xFF) - (pOut and 0xFF)
                }
            }
        }

        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Petzval-style rotational swirl bokeh around the focal center.
     */
    private fun swirlOpticalBlur(
        source: Bitmap,
        strength: Float,
        focusNormX: Float,
        focusNormY: Float,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val cx = w * focusNormX.coerceIn(0.12f, 0.88f)
        val cy = h * focusNormY.coerceIn(0.12f, 0.85f)
        val maxDist = hypot(w.toFloat(), h.toFloat()) * 0.55f
        val maxAngle = (0.14f + strength * 0.24f)
        val samples = 7
        val halfSamples = samples / 2

        for (y in 0 until h) {
            val dy = y - cy
            val rowOffset = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val dist = sqrt(dx * dx + dy * dy)
                val distNorm = (dist / maxDist).coerceIn(0f, 1f)
                val arcSpan = maxAngle * distNorm * distNorm
                if (arcSpan < 0.008f) {
                    out[rowOffset + x] = src[rowOffset + x]
                    continue
                }
                var rAcc = 0
                var gAcc = 0
                var bAcc = 0
                for (s in -halfSamples..halfSamples) {
                    val angle = (s.toFloat() / halfSamples) * arcSpan
                    val c = cos(angle)
                    val sn = sin(angle)
                    val sx = (cx + dx * c - dy * sn).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dx * sn + dy * c).roundToInt().coerceIn(0, h - 1)
                    val px = src[sy * w + sx]
                    rAcc += (px shr 16) and 0xFF
                    gAcc += (px shr 8) and 0xFF
                    bAcc += px and 0xFF
                }
                out[rowOffset + x] =
                    (0xFF shl 24) or
                        ((rAcc / samples) shl 16) or
                        ((gAcc / samples) shl 8) or
                        (bAcc / samples)
            }
        }
        val swirled = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        val softened = smoothOpticalBlur(swirled, 2, 2, passes = 1)
        if (softened !== swirled) swirled.recycle()
        return softened
    }

    /**
     * Radial zoom motion streaks radiating outward from the locked focal point.
     */
    private fun radialZoomBlur(
        source: Bitmap,
        strength: Float,
        focusNormX: Float,
        focusNormY: Float,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val cx = w * focusNormX.coerceIn(0.12f, 0.88f)
        val cy = h * focusNormY.coerceIn(0.12f, 0.85f)
        val radialScale = 0.08f + strength * 0.16f
        val taps = 7

        for (y in 0 until h) {
            val dy = y - cy
            val rowOffset = y * w
            for (x in 0 until w) {
                val dx = x - cx
                var rAcc = 0
                var gAcc = 0
                var bAcc = 0
                for (i in 0 until taps) {
                    val t = i.toFloat() / (taps - 1).toFloat()
                    val scale = 1f - t * radialScale
                    val sx = (cx + dx * scale).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dy * scale).roundToInt().coerceIn(0, h - 1)
                    val px = src[sy * w + sx]
                    rAcc += (px shr 16) and 0xFF
                    gAcc += (px shr 8) and 0xFF
                    bAcc += px and 0xFF
                }
                out[rowOffset + x] =
                    (0xFF shl 24) or
                        ((rAcc / taps) shl 16) or
                        ((gAcc / taps) shl 8) or
                        (bAcc / taps)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun generateStyledBlurBitmap(
        source: Bitmap,
        strength: Float,
        style: PortraitBlurStyle,
        focusNormX: Float,
        focusNormY: Float,
        highQuality: Boolean,
    ): Bitmap {
        val targetW =
            when (style) {
                PortraitBlurStyle.SWIRL, PortraitBlurStyle.RADIAL_ZOOM ->
                    if (highQuality) 220 else 132
                else -> if (highQuality) 280 else 168
            }
        val targetH =
            ((targetW.toFloat() / source.width) * source.height).roundToInt().coerceIn(96, 520)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)

        val baseRadius =
            if (highQuality) (4 + strength * 14f).roundToInt() else (3 + strength * 10f).roundToInt()

        val result =
            when (style) {
                PortraitBlurStyle.CREAMY ->
                    smoothOpticalBlur(
                        source = scaled,
                        radiusX = baseRadius,
                        radiusY = baseRadius,
                        passes = 2,
                        highlightBloom = 0.45f * strength,
                    )
                PortraitBlurStyle.TILT_SHIFT ->
                    smoothOpticalBlur(
                        source = scaled,
                        radiusX = (baseRadius * 0.9f).roundToInt().coerceAtLeast(2),
                        radiusY = (baseRadius * 0.9f).roundToInt().coerceAtLeast(2),
                        passes = 2,
                    )
                PortraitBlurStyle.ANAMORPHIC ->
                    smoothOpticalBlur(
                        source = scaled,
                        radiusX = (baseRadius * 1.9f).roundToInt().coerceAtLeast(4),
                        radiusY = (baseRadius * 0.45f).roundToInt().coerceAtLeast(1),
                        passes = 2,
                        highlightBloom = 0.35f * strength,
                    )
                PortraitBlurStyle.DREAMY_GLOW ->
                    smoothOpticalBlur(
                        source = scaled,
                        radiusX = (baseRadius * 1.15f).roundToInt().coerceAtLeast(3),
                        radiusY = (baseRadius * 1.15f).roundToInt().coerceAtLeast(3),
                        passes = 3,
                        highlightBloom = 0.85f,
                    )
                PortraitBlurStyle.SWIRL ->
                    swirlOpticalBlur(
                        source = scaled,
                        strength = strength,
                        focusNormX = focusNormX,
                        focusNormY = focusNormY,
                    )
                PortraitBlurStyle.RADIAL_ZOOM ->
                    radialZoomBlur(
                        source = scaled,
                        strength = strength,
                        focusNormX = focusNormX,
                        focusNormY = focusNormY,
                    )
            }

        if (scaled !== source && scaled !== result) {
            scaled.recycle()
        }
        return result
    }

    /**
     * Generates a lightweight, deeply frosted blurred ImageBitmap for live Liquid Glass UI panels.
     */
    fun createGlassBackdropBlur(source: Bitmap): ImageBitmap? {
        if (source.width <= 0 || source.height <= 0) return null
        val targetW = 112
        val targetH =
            ((targetW.toFloat() / source.width) * source.height).roundToInt().coerceIn(72, 224)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val blurred =
            smoothOpticalBlur(
                source = scaled,
                radiusX = 11,
                radiusY = 11,
                passes = 3,
                highlightBloom = 0.22f,
            )
        if (scaled !== source && scaled !== blurred) {
            scaled.recycle()
        }
        return blurred.asImageBitmap()
    }

    /**
     * Generates a smooth downscaled blurred ImageBitmap for live Portrait viewfinder bokeh.
     */
    fun createLiveBokehPreview(
        source: Bitmap,
        aperture: Float,
        style: PortraitBlurStyle,
        focusNormX: Float,
        focusNormY: Float,
    ): ImageBitmap? {
        val strength = apertureToStrength(aperture)
        if (strength < 0.04f || source.width <= 0 || source.height <= 0) return null
        val blurred =
            generateStyledBlurBitmap(
                source = source,
                strength = strength,
                style = style,
                focusNormX = focusNormX,
                focusNormY = focusNormY,
                highQuality = false,
            )
        return blurred.asImageBitmap()
    }

    /**
     * Composites optical depth-of-field bokeh onto a captured full-resolution portrait bitmap.
     */
    fun applyPortraitBokehToCanvas(
        canvas: Canvas,
        source: Bitmap,
        aperture: Float,
        style: PortraitBlurStyle,
        focusNormX: Float,
        focusNormY: Float,
        lighting: PortraitLighting,
        paint: Paint,
    ) {
        val strength = apertureToStrength(aperture)
        val w = source.width
        val h = source.height
        val cx = w * focusNormX.coerceIn(0.12f, 0.88f)
        val cy = h * focusNormY.coerceIn(0.12f, 0.85f)

        if (strength >= 0.04f) {
            val blurredSmall =
                generateStyledBlurBitmap(
                    source = source,
                    strength = strength,
                    style = style,
                    focusNormX = focusNormX,
                    focusNormY = focusNormY,
                    highQuality = true,
                )

            val blurredLayer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val blurCanvas = Canvas(blurredLayer)
            blurCanvas.drawBitmap(
                blurredSmall,
                null,
                Rect(0, 0, w, h),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = paint.colorFilter
                },
            )
            blurredSmall.recycle()

            val maskPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                    shader =
                        if (style == PortraitBlurStyle.TILT_SHIFT) {
                            val halfBand = h * 0.24f
                            val topY = (cy - halfBand).coerceAtLeast(0f)
                            val bottomY = (cy + halfBand).coerceAtMost(h.toFloat())
                            LinearGradient(
                                0f,
                                topY,
                                0f,
                                bottomY,
                                intArrayOf(
                                    0x00000000,
                                    0xD0000000.toInt(),
                                    0xFF000000.toInt(),
                                    0xD0000000.toInt(),
                                    0x00000000,
                                ),
                                floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
                                Shader.TileMode.CLAMP,
                            )
                        } else {
                            // Elliptical portrait focal zone (taller vertically for head-and-shoulders framing)
                            val radiusX = w * 0.44f
                            val radiusY = h * 0.48f
                            val gradient =
                                RadialGradient(
                                    0f,
                                    0f,
                                    1f,
                                    intArrayOf(
                                        0xFF000000.toInt(),
                                        0xF0000000.toInt(),
                                        0x99000000.toInt(),
                                        0x00000000,
                                    ),
                                    floatArrayOf(0.0f, 0.42f, 0.74f, 1.0f),
                                    Shader.TileMode.CLAMP,
                                )
                            val matrix = Matrix().apply {
                                setScale(radiusX, radiusY)
                                postTranslate(cx, cy)
                            }
                            gradient.setLocalMatrix(matrix)
                            gradient
                        }
                }
            blurCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), maskPaint)

            canvas.drawBitmap(blurredLayer, 0f, 0f, null)
            blurredLayer.recycle()
        }

        // Apply Studio / Contour / Stage / High-Key backdrop lighting falloff
        when (lighting) {
            PortraitLighting.CONTOUR,
            PortraitLighting.STAGE,
            PortraitLighting.STAGE_MONO -> {
                val edgeAlpha =
                    when (lighting) {
                        PortraitLighting.CONTOUR -> 0x7A
                        PortraitLighting.STAGE -> 0xD8
                        PortraitLighting.STAGE_MONO -> 0xE6
                        else -> 0x00
                    }
                val vignettePaint =
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader =
                            RadialGradient(
                                cx,
                                cy,
                                min(w, h) * 0.68f,
                                intArrayOf(0x00000000, (edgeAlpha shl 24)),
                                floatArrayOf(0.36f, 1f),
                                Shader.TileMode.CLAMP,
                            )
                    }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignettePaint)
            }
            PortraitLighting.HIGH_KEY_MONO -> {
                val highKeyPaint =
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader =
                            RadialGradient(
                                cx,
                                cy,
                                min(w, h) * 0.72f,
                                intArrayOf(0x00FFFFFF, 0xD8FFFFFF.toInt()),
                                floatArrayOf(0.40f, 1f),
                                Shader.TileMode.CLAMP,
                            )
                    }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), highKeyPaint)
            }
            PortraitLighting.NATURAL,
            PortraitLighting.STUDIO -> Unit
        }
    }
}
