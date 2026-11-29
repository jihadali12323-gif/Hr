package com.example

import com.example.camera.hasExplicitFrameDurationCapForFps
import com.example.camera.hasPositiveFrameDurationForFps
import com.example.camera.pickBestFpsPair
import com.example.model.AspectRatioOption
import com.example.model.CameraCapabilities
import com.example.model.CameraMode
import com.example.model.ColorGradingConfig
import com.example.model.PhotoFilter
import com.example.model.VideoResolutionOption
import com.example.ui.formatShutterLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun allEightPrimaryCinematicFiltersAreAvailable() {
        val primary = PhotoFilter.entries.take(8)
        assertEquals(
            listOf(
                PhotoFilter.ORIGINAL,
                PhotoFilter.CINEMATIC,
                PhotoFilter.GOLDEN_HOUR,
                PhotoFilter.TEAL_ORANGE,
                PhotoFilter.COOL_MATTE,
                PhotoFilter.WARM_FILM,
                PhotoFilter.BLEACH_BYPASS,
                PhotoFilter.MONO_CLASSIC,
            ),
            primary,
        )
    }

    @Test
    fun shutterFormattingFormatsFractionsAndSeconds() {
        assertEquals("1/1000s", formatShutterLabel(1_000_000L))
        assertEquals("1/60s", formatShutterLabel(16_666_667L))
        assertEquals("1.5s", formatShutterLabel(1_500_000_000L))
    }

    @Test
    fun modeAndAspectRatioConstraintsAreConsistent() {
        assertTrue(CameraMode.VIDEO.isVideoMode)
        assertTrue(CameraMode.SLO_MO.isVideoMode)
        assertEquals(AspectRatioOption.SQUARE, AspectRatioOption.SIXTEEN_NINE.next())
        assertTrue(VideoResolutionOption.UHD_60.targetFps == 60)
        assertTrue(VideoResolutionOption.FHD_120.targetFps == 120)
        assertEquals(0.8f, ColorGradingConfig(intensity = 0.8f).intensity, 0.001f)
    }

    @Test
    fun fpsRangeMatcherPrefersExact120And60WithoutOvershooting() {
        val hsRanges = listOf(30 to 120, 120 to 120, 30 to 240, 240 to 240)
        assertEquals(120 to 120, pickBestFpsPair(hsRanges, 120, preferConstant = true))

        val aeRanges = listOf(15 to 30, 30 to 30, 30 to 60, 60 to 60)
        assertEquals(60 to 60, pickBestFpsPair(aeRanges, 60, preferConstant = true))
        assertEquals(30 to 60, pickBestFpsPair(listOf(15 to 30, 30 to 60), 60, preferConstant = true))
    }

    @Test
    fun frameDurationHelpersDetect60And120FpsCapabilities() {
        assertTrue(hasPositiveFrameDurationForFps(16_666_666L, 60))
        assertFalse(hasExplicitFrameDurationCapForFps(16_666_666L, 60))

        assertFalse(hasPositiveFrameDurationForFps(33_333_333L, 60))
        assertTrue(hasExplicitFrameDurationCapForFps(33_333_333L, 60))

        assertTrue(hasPositiveFrameDurationForFps(8_333_333L, 120))
        assertFalse(hasPositiveFrameDurationForFps(0L, 60))
        assertFalse(hasExplicitFrameDurationCapForFps(0L, 60))

        val caps =
            CameraCapabilities(
                supportedVideoOptions =
                    listOf(
                        VideoResolutionOption.UHD_60,
                        VideoResolutionOption.FHD_120,
                        VideoResolutionOption.FHD_30,
                    )
            )
        assertTrue(caps.supports4k60)
        assertTrue(caps.supports1080p120)
    }
}
