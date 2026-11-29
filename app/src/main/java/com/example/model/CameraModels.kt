package com.example.model

import android.net.Uri
import androidx.annotation.StringRes
import com.example.R

enum class CameraMode(@StringRes val labelRes: Int) {
    SLO_MO(R.string.mode_slomo),
    VIDEO(R.string.mode_video),
    PHOTO(R.string.mode_photo),
    PORTRAIT(R.string.mode_portrait),
    SQUARE(R.string.mode_square);

    val isVideoMode: Boolean
        get() = this == VIDEO || this == SLO_MO
}

enum class FlashMode(@StringRes val labelRes: Int) {
    OFF(R.string.flash_off),
    AUTO(R.string.flash_auto),
    ON(R.string.flash_on);

    fun next(): FlashMode =
        when (this) {
            OFF -> AUTO
            AUTO -> ON
            ON -> OFF
        }
}

enum class TimerDuration(val seconds: Int, @StringRes val labelRes: Int) {
    OFF(0, R.string.timer_off),
    THREE(3, R.string.timer_3s),
    TEN(10, R.string.timer_10s);

    fun next(): TimerDuration =
        when (this) {
            OFF -> THREE
            THREE -> TEN
            TEN -> OFF
        }
}

enum class AspectRatioOption(val label: String, val ratioPortrait: Float) {
    FOUR_THREE("4:3", 3f / 4f),
    SIXTEEN_NINE("16:9", 9f / 16f),
    SQUARE("1:1", 1f);

    fun next(): AspectRatioOption =
        when (this) {
            FOUR_THREE -> SIXTEEN_NINE
            SIXTEEN_NINE -> SQUARE
            SQUARE -> FOUR_THREE
        }
}

enum class PhotoFilter(
    @StringRes val labelRes: Int,
    val colorMatrixValues: FloatArray?,
    val swatchStartHex: Long,
    val swatchEndHex: Long,
) {
    ORIGINAL(R.string.filter_original, null, 0xFF5A6578, 0xFF93A5B8),
    AMBER(
        R.string.filter_amber,
        floatArrayOf(
            1.16f, 0.05f, 0f, 0f, 12f,
            0.03f, 1.04f, 0f, 0f, 4f,
            0f, 0f, 0.84f, 0f, -10f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFFFF9F1C,
        0xFFE76F51,
    ),
    GOLD(
        R.string.filter_gold,
        floatArrayOf(
            1.14f, 0.06f, -0.02f, 0f, 8f,
            0.04f, 1.10f, -0.02f, 0f, 5f,
            -0.02f, 0f, 0.86f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFFFFD166,
        0xFFC98A2B,
    ),
    ROSE_GOLD(
        R.string.filter_rose_gold,
        floatArrayOf(
            1.16f, 0.02f, 0.04f, 0f, 10f,
            0.02f, 0.96f, 0.04f, 0f, 0f,
            0.04f, 0.02f, 1.06f, 0f, 6f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFFFF8FAB,
        0xFFFB6F92,
    ),
    EMERALD(
        R.string.filter_emerald,
        floatArrayOf(
            0.88f, 0.04f, 0f, 0f, -6f,
            0.03f, 1.16f, 0.03f, 0f, 6f,
            0.02f, 0.06f, 1.04f, 0f, 2f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF2EC4B6,
        0xFF1B7F6B,
    ),
    TEAL_ORANGE(
        R.string.filter_teal_orange,
        floatArrayOf(
            1.22f, -0.04f, -0.06f, 0f, 8f,
            -0.02f, 1.06f, 0.04f, 0f, 2f,
            -0.04f, 0.08f, 1.16f, 0f, 4f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF00B4D8,
        0xFFFF7B00,
    ),
    CYBER_BLUE(
        R.string.filter_cyber_blue,
        floatArrayOf(
            0.86f, 0.04f, 0.12f, 0f, -4f,
            0.02f, 1.08f, 0.08f, 0f, 4f,
            0.08f, 0.10f, 1.24f, 0f, 14f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF3A86FF,
        0xFF7209B7,
    ),
    GOLDEN_HOUR(
        R.string.filter_golden_hour,
        floatArrayOf(
            1.24f, 0.06f, -0.04f, 0f, 14f,
            0.04f, 1.08f, -0.02f, 0f, 6f,
            -0.04f, 0f, 0.80f, 0f, -12f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFFFF595E,
        0xFFFFCA3A,
    ),
    QUIET(
        R.string.filter_quiet,
        floatArrayOf(
            0.94f, 0.04f, 0.04f, 0f, 6f,
            0.04f, 0.94f, 0.04f, 0f, 6f,
            0.05f, 0.05f, 0.96f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF8D99AE,
        0xFFADB5BD,
    ),
    VIVID(
        R.string.filter_vivid,
        floatArrayOf(
            1.22f, -0.08f, -0.04f, 0f, 4f,
            -0.05f, 1.20f, -0.05f, 0f, 4f,
            -0.04f, -0.08f, 1.24f, 0f, 4f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFFFF6B35,
        0xFF00B4D8,
    ),
    WARM(
        R.string.filter_warm,
        floatArrayOf(
            1.14f, 0.04f, 0f, 0f, 10f,
            0.02f, 1.04f, 0f, 0f, 4f,
            0f, 0f, 0.88f, 0f, -6f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFFFF9F1C,
        0xFFBF6B2C,
    ),
    COOL(
        R.string.filter_cool,
        floatArrayOf(
            0.90f, 0f, 0.04f, 0f, -4f,
            0f, 1.03f, 0.04f, 0f, 2f,
            0.04f, 0.06f, 1.16f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF3A86FF,
        0xFF4CC9F0,
    ),
    DRAMATIC(
        R.string.filter_dramatic,
        floatArrayOf(
            1.18f, -0.05f, -0.05f, 0f, -14f,
            -0.05f, 1.15f, -0.05f, 0f, -14f,
            -0.05f, -0.05f, 1.12f, 0f, -10f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF2B2D42,
        0xFF8D99AE,
    ),
    NOIR(
        R.string.filter_noir,
        floatArrayOf(
            0.34f, 0.58f, 0.14f, 0f, -18f,
            0.34f, 0.58f, 0.14f, 0f, -18f,
            0.34f, 0.58f, 0.14f, 0f, -18f,
            0f, 0f, 0f, 1f, 0f,
        ),
        0xFF121212,
        0xFF707070,
    ),
}

data class ColorGradingConfig(
    val tone: Float = 0f,       // -1f (deep rich contrast) .. +1f (lifted airy)
    val warmth: Float = 0f,     // -1f (cool cyan) .. +1f (warm amber)
    val saturation: Float = 0f, // -1f (muted) .. +1f (vibrant)
    val intensity: Float = 1f,  // 0f .. 1f master blend for preset
) {
    val isNeutral: Boolean
        get() =
            kotlin.math.abs(tone) < 0.01f &&
                kotlin.math.abs(warmth) < 0.01f &&
                kotlin.math.abs(saturation) < 0.01f &&
                intensity >= 0.99f
}

enum class PortraitLighting(@StringRes val labelRes: Int) {
    NATURAL(R.string.portrait_natural),
    STUDIO(R.string.portrait_studio),
    CONTOUR(R.string.portrait_contour),
    STAGE(R.string.portrait_stage),
    STAGE_MONO(R.string.portrait_stage_mono),
    HIGH_KEY_MONO(R.string.portrait_high_key),
}

enum class PortraitBlurStyle(@StringRes val labelRes: Int) {
    CREAMY(R.string.blur_creamy),
    SWIRL(R.string.blur_swirl),
    TILT_SHIFT(R.string.blur_tilt_shift),
    ANAMORPHIC(R.string.blur_anamorphic),
    RADIAL_ZOOM(R.string.blur_radial_zoom),
    DREAMY_GLOW(R.string.blur_dreamy_glow),
}

enum class FocusLockState {
    IDLE,
    FOCUSING,
    LOCKED,
}

enum class VideoResolutionOption(
    val resLabel: String,
    val fpsLabel: String,
    val targetFps: Int,
) {
    HD_30("720P", "30", 30),
    FHD_30("1080P", "30", 30),
    FHD_60("1080P", "60", 60),
    UHD_30("4K", "30", 30),
    UHD_60("4K", "60", 60),
    UHD_120("4K", "120", 120);

    fun next(): VideoResolutionOption =
        when (this) {
            HD_30 -> FHD_30
            FHD_30 -> FHD_60
            FHD_60 -> UHD_30
            UHD_30 -> UHD_60
            UHD_60 -> UHD_120
            UHD_120 -> HD_30
        }
}

enum class VideoStabilizationMode(@StringRes val labelRes: Int) {
    OFF(R.string.stab_off),
    STEADY(R.string.stab_steady),
    HORIZON_LOCK(R.string.stab_horizon_lock);

    fun next(): VideoStabilizationMode =
        when (this) {
            OFF -> STEADY
            STEADY -> HORIZON_LOCK
            HORIZON_LOCK -> OFF
        }
}

enum class DrawerSection {
    NONE,
    PRO_CONTROLS,
    FILTERS,
    COLOR_STYLES,
}

data class CapturedMedia(
    val uri: Uri,
    val isVideo: Boolean,
    val displayName: String,
    val timestampMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val modeLabel: String = "PHOTO",
    val durationMs: Long = 0L,
)

data class FocusPointUi(
    val normalizedX: Float,
    val normalizedY: Float,
    val id: Long,
)

data class CameraCapabilities(
    val hasBackCamera: Boolean = true,
    val hasFrontCamera: Boolean = true,
    val hasFlashUnit: Boolean = false,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 8f,
    val exposureMinIndex: Int = -12,
    val exposureMaxIndex: Int = 12,
    val exposureStepEv: Float = 0.25f,
    val supportsVideoRecording: Boolean = true,
    val supportsHighSpeedVideo: Boolean = false,
    val supports4k: Boolean = false,
    val maxSupportedFps: Int = 30,
    val supportsVideoStabilization: Boolean = false,
)

data class CameraUiState(
    val mode: CameraMode = CameraMode.PHOTO,
    val isFrontCamera: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val timerDuration: TimerDuration = TimerDuration.OFF,
    val aspectRatio: AspectRatioOption = AspectRatioOption.FOUR_THREE,
    val videoResolution: VideoResolutionOption = VideoResolutionOption.FHD_30,
    val stabilizationMode: VideoStabilizationMode = VideoStabilizationMode.OFF,
    val activeFilter: PhotoFilter = PhotoFilter.ORIGINAL,
    val colorGrading: ColorGradingConfig = ColorGradingConfig(),
    val portraitLighting: PortraitLighting = PortraitLighting.NATURAL,
    val portraitBlurStyle: PortraitBlurStyle = PortraitBlurStyle.CREAMY,
    val portraitAperture: Float = 2.4f,
    val showPortraitDepthSlider: Boolean = false,
    val showGrid: Boolean = true,
    val showLevel: Boolean = true,
    val drawerSection: DrawerSection = DrawerSection.NONE,
    val zoomRatio: Float = 1f,
    val isZoomDialExpanded: Boolean = false,
    val exposureIndex: Int = 0,
    val showExposureSlider: Boolean = false,
    val focusPoint: FocusPointUi? = null,
    val portraitFocalPoint: FocusPointUi = FocusPointUi(0.5f, 0.43f, 0L),
    val isFocusLocked: Boolean = false,
    val focusLockState: FocusLockState = FocusLockState.IDLE,
    val countdownRemaining: Int = 0,
    val isCapturing: Boolean = false,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val shutterFlashTick: Long = 0L,
    val screenFlashActive: Boolean = false,
    val capabilities: CameraCapabilities = CameraCapabilities(),
    val capturedItems: List<CapturedMedia> = emptyList(),
    val isGalleryOpen: Boolean = false,
    val gallerySelectedIndex: Int = 0,
    val statusBanner: String? = null,
    val rollDegrees: Float = 0f,
    val continuousRollDegrees: Float = 0f,
    val hasAccelerometer: Boolean = false,
    val cameraAvailable: Boolean = true,
) {
    val hasCustomColorStyle: Boolean
        get() =
            activeFilter != PhotoFilter.ORIGINAL ||
                kotlin.math.abs(colorGrading.tone) >= 0.02f ||
                kotlin.math.abs(colorGrading.warmth) >= 0.02f ||
                kotlin.math.abs(colorGrading.saturation) >= 0.02f
    val effectiveAspectRatio: AspectRatioOption
        get() =
            when (mode) {
                CameraMode.SQUARE -> AspectRatioOption.SQUARE
                CameraMode.VIDEO, CameraMode.SLO_MO -> AspectRatioOption.SIXTEEN_NINE
                CameraMode.PORTRAIT, CameraMode.PHOTO -> aspectRatio
            }

    val exposureEv: Float
        get() = exposureIndex * capabilities.exposureStepEv

    val zoomStops: List<Float>
        get() {
            val minZ = capabilities.minZoomRatio
            val maxZ = capabilities.maxZoomRatio
            val stops = mutableListOf<Float>()
            if (minZ < 0.85f) {
                stops.add((minZ * 10f).toInt() / 10f)
            }
            stops.add(1.0f)
            if (maxZ >= 2.0f) stops.add(2.0f)
            if (maxZ >= 5.0f) stops.add(5.0f) else if (maxZ >= 3.0f) stops.add(3.0f)
            return stops
        }
}
