package com.example.media

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import com.example.model.CameraMode
import com.example.model.ColorGradingConfig
import com.example.model.PhotoFilter
import com.example.model.PortraitLighting
import kotlin.math.abs

object ColorGradingUtils {

    private val identityMatrix =
        floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )

    fun buildCombinedColorMatrix(
        filter: PhotoFilter,
        grading: ColorGradingConfig,
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        isFilterEnabled: Boolean = true,
    ): ColorMatrix? {
        val filterValues = if (isFilterEnabled) filter.colorMatrixValues else null
        val hasPreset = isFilterEnabled && filterValues != null && grading.intensity > 0.01f
        val hasGrading =
            isFilterEnabled &&
                (abs(grading.tone) >= 0.02f ||
                    abs(grading.warmth) >= 0.02f ||
                    abs(grading.saturation) >= 0.02f)
        val hasPortrait = mode == CameraMode.PORTRAIT && portraitLighting != PortraitLighting.NATURAL

        if (!hasPreset && !hasGrading && !hasPortrait) {
            return null
        }

        val combined = ColorMatrix()

        // 1. Blend preset filter matrix by intensity (0f..1f)
        if (hasPreset && filterValues != null) {
            val t = grading.intensity.coerceIn(0f, 1f)
            val blended = FloatArray(20) { i ->
                identityMatrix[i] + (filterValues[i] - identityMatrix[i]) * t
            }
            combined.postConcat(ColorMatrix(blended))
        }

        // 2. Apply 2D Color Pad: Warmth (X) + Tone (Y) + Vibrance/Saturation
        if (isFilterEnabled && abs(grading.warmth) >= 0.02f) {
            val w = grading.warmth.coerceIn(-1f, 1f)
            val rScale = 1f + w * 0.14f
            val gScale = 1f + w * 0.03f
            val bScale = 1f - w * 0.16f
            val rShift = w * 14f
            val bShift = -w * 14f
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        rScale, 0f, 0f, 0f, rShift,
                        0f, gScale, 0f, 0f, 0f,
                        0f, 0f, bScale, 0f, bShift,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
        }

        if (isFilterEnabled && abs(grading.tone) >= 0.02f) {
            val tone = grading.tone.coerceIn(-1f, 1f)
            val contrast = if (tone < 0f) 1f + (-tone * 0.24f) else 1f - (tone * 0.08f)
            val offset = tone * 24f + (1f - contrast) * 128f * 0.35f
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, offset,
                        0f, contrast, 0f, 0f, offset,
                        0f, 0f, contrast, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
        }

        if (isFilterEnabled && abs(grading.saturation) >= 0.02f) {
            val sat = (1f + grading.saturation.coerceIn(-1f, 1f) * 0.65f).coerceIn(0.15f, 1.85f)
            val satMatrix = ColorMatrix().apply { setSaturation(sat) }
            combined.postConcat(satMatrix)
        }

        // 3. Apply Portrait Lighting matrix if in Portrait mode
        if (mode == CameraMode.PORTRAIT) {
            when (portraitLighting) {
                PortraitLighting.NATURAL -> Unit
                PortraitLighting.STUDIO ->
                    combined.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.08f, 0f, 0f, 0f, 10f,
                                0f, 1.06f, 0f, 0f, 8f,
                                0f, 0f, 1.04f, 0f, 6f,
                                0f, 0f, 0f, 1f, 0f,
                            )
                        )
                    )
                PortraitLighting.CONTOUR ->
                    combined.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.18f, 0f, 0f, 0f, -12f,
                                0f, 1.16f, 0f, 0f, -12f,
                                0f, 0f, 1.14f, 0f, -10f,
                                0f, 0f, 0f, 1f, 0f,
                            )
                        )
                    )
                PortraitLighting.STAGE ->
                    combined.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.12f, 0f, 0f, 0f, 4f,
                                0f, 1.10f, 0f, 0f, 2f,
                                0f, 0f, 1.08f, 0f, 0f,
                                0f, 0f, 0f, 1f, 0f,
                            )
                        )
                    )
                PortraitLighting.STAGE_MONO ->
                    combined.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                0.36f, 0.54f, 0.14f, 0f, -16f,
                                0.36f, 0.54f, 0.14f, 0f, -16f,
                                0.36f, 0.54f, 0.14f, 0f, -16f,
                                0f, 0f, 0f, 1f, 0f,
                            )
                        )
                    )
                PortraitLighting.HIGH_KEY_MONO ->
                    combined.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                0.38f, 0.58f, 0.14f, 0f, 20f,
                                0.38f, 0.58f, 0.14f, 0f, 20f,
                                0.38f, 0.58f, 0.14f, 0f, 20f,
                                0f, 0f, 0f, 1f, 0f,
                            )
                        )
                    )
            }
        }

        return combined
    }

    fun buildColorFilter(
        filter: PhotoFilter,
        grading: ColorGradingConfig,
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        isFilterEnabled: Boolean = true,
    ): ColorMatrixColorFilter? =
        buildCombinedColorMatrix(
            filter = filter,
            grading = grading,
            mode = mode,
            portraitLighting = portraitLighting,
            isFilterEnabled = isFilterEnabled,
        )?.let {
            ColorMatrixColorFilter(it)
        }
}
