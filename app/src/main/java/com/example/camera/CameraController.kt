package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.media.AudioManager
import android.media.CamcorderProfile
import android.media.EncoderProfiles
import android.media.MediaActionSound
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraFilter
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.ExperimentalSessionConfig
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalHighSpeedVideo
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.HighSpeedVideoSessionConfig
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.media.MediaStoreRepository
import com.example.model.CameraCapabilities
import com.example.model.CameraLensOption
import com.example.model.CameraMode
import com.example.model.FlashMode
import com.example.model.ManualControlsState
import com.example.model.PhotoResolutionOption
import com.example.model.SaveLocationOption
import com.example.model.VideoBitrateOption
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import com.example.model.WhiteBalanceMode
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class CameraController(
    private val context: Context,
    private val mediaRepo: MediaStoreRepository,
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val shutterSound = MediaActionSound().apply {
        load(MediaActionSound.SHUTTER_CLICK)
        load(MediaActionSound.START_VIDEO_RECORDING)
        load(MediaActionSound.STOP_VIDEO_RECORDING)
    }
    private var toneGenerator: ToneGenerator? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageCaptureUseCase: ImageCapture? = null
    private var videoCaptureUseCase: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var boundPreviewView: PreviewView? = null
    private var currentCapabilities: CameraCapabilities = CameraCapabilities()
    private var currentIsVideoMode: Boolean = false
    private var boundRawOutputMode: Int = ImageCapture.OUTPUT_FORMAT_JPEG

    val zoomController = ZoomController(context)

    @OptIn(
        ExperimentalHighSpeedVideo::class,
        ExperimentalSessionConfig::class,
        ExperimentalCamera2Interop::class,
    )
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        isFrontCamera: Boolean,
        selectedLensId: String?,
        mode: CameraMode,
        flashMode: FlashMode,
        videoResolution: VideoResolutionOption,
        videoBitrate: VideoBitrateOption,
        stabilizationMode: VideoStabilizationMode,
        selectedPhotoResolution: PhotoResolutionOption?,
        rawCaptureEnabled: Boolean,
        manualControls: ManualControlsState,
        onCapabilitiesChanged: (CameraCapabilities) -> Unit,
        onError: (String) -> Unit,
    ) {
        boundPreviewView = previewView
        currentIsVideoMode = mode.isVideoMode
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                try {
                    val provider = providerFuture.get()
                    cameraProvider = provider

                    val hasBack =
                        runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }
                            .getOrDefault(false)
                    val hasFront =
                        runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }
                            .getOrDefault(false)

                    if (!hasBack && !hasFront) {
                        onError("No camera available on this device")
                        return@addListener
                    }

                    val useFront = (isFrontCamera && hasFront) || (!hasBack && hasFront)
                    val targetFacing =
                        if (useFront) CameraCharacteristics.LENS_FACING_FRONT
                        else CameraCharacteristics.LENS_FACING_BACK

                    val availableLenses = queryLensesForFacing(provider, targetFacing)
                    val matchedLensId =
                        selectedLensId?.takeIf { id -> availableLenses.any { it.cameraId == id } }
                    val selector =
                        if (matchedLensId != null) {
                            CameraSelector.Builder()
                                .requireLensFacing(
                                    if (useFront) CameraSelector.LENS_FACING_FRONT
                                    else CameraSelector.LENS_FACING_BACK
                                )
                                .addCameraFilter(
                                    CameraFilter { infos ->
                                        infos.filter {
                                            runCatching {
                                                Camera2CameraInfo.from(it).cameraId == matchedLensId
                                            }.getOrDefault(false)
                                        }.ifEmpty { listOf(infos.first()) }
                                    }
                                )
                                .build()
                        } else {
                            if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA
                            else CameraSelector.DEFAULT_BACK_CAMERA
                        }

                    provider.unbindAll()

                    val preBindInfo = provider.getCameraInfo(selector)
                    val supportsVideo = hasStandardVideoEncoderProfiles(preBindInfo)
                    val supportsHighSpeed =
                        supportsVideo && hasHighSpeedVideoEncoderProfiles(preBindInfo)
                    val supports4k = supportsVideo && has4kEncoderProfile(preBindInfo)
                    val maxSupportedFps = resolveMaxSupportedFps(preBindInfo, supportsHighSpeed)
                    val supportedVideoOptions =
                        if (supportsVideo) {
                            computeSupportedVideoOptions(preBindInfo, supportsHighSpeed)
                        } else {
                            emptyList()
                        }
                    val effectiveVideoOption =
                        if (videoResolution in supportedVideoOptions) {
                            videoResolution
                        } else {
                            supportedVideoOptions.firstOrNull { it.resLabel == "1080P" && it.targetFps == 30 }
                                ?: supportedVideoOptions.firstOrNull()
                                ?: VideoResolutionOption.FHD_30
                        }

                    val supportsPreviewStab =
                        runCatching {
                            Preview.getPreviewCapabilities(preBindInfo).isStabilizationSupported
                        }.getOrDefault(false)
                    val supportsVideoStab =
                        supportsVideo && hasHardwareVideoStabilization(preBindInfo)
                    val wantStabilization = stabilizationMode != VideoStabilizationMode.OFF

                    val hardwareCaps = inspectCamera2Hardware(preBindInfo)
                    val rawCaps =
                        runCatching {
                            ImageCapture.getImageCaptureCapabilities(preBindInfo)
                                .supportedOutputFormats
                        }.getOrDefault(setOf(ImageCapture.OUTPUT_FORMAT_JPEG))
                    val supportsRawJoint = rawCaps.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
                    val supportsRawOnly = rawCaps.contains(ImageCapture.OUTPUT_FORMAT_RAW)
                    val supportsRaw = supportsRawJoint || supportsRawOnly

                    val afMode =
                        if (manualControls.isManualFocus && hardwareCaps.minFocusDistance > 0f) {
                            CaptureRequest.CONTROL_AF_MODE_OFF
                        } else if (mode.isVideoMode) {
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                        } else {
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                        }

                    val previewBuilder =
                        Preview.Builder()
                            .setTargetRotation(previewView.display?.rotation ?: Surface.ROTATION_0)
                    Camera2Interop.Extender(previewBuilder).apply {
                        setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, afMode)
                        applyCamera2ManualOptions(this, manualControls, hardwareCaps, mode.isVideoMode)
                    }
                    if (wantStabilization && supportsPreviewStab) {
                        previewBuilder.setPreviewStabilizationEnabled(true)
                    }
                    val preview =
                        previewBuilder.build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }

                    val imageCaptureBuilder =
                        ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setFlashMode(mapFlashMode(flashMode))
                    if (selectedPhotoResolution != null && !rawCaptureEnabled) {
                        val resSelector =
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(
                                            selectedPhotoResolution.width,
                                            selectedPhotoResolution.height,
                                        ),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                    )
                                )
                                .build()
                        imageCaptureBuilder.setResolutionSelector(resSelector)
                    }
                    val desiredOutputFormat =
                        when {
                            rawCaptureEnabled && supportsRawJoint ->
                                ImageCapture.OUTPUT_FORMAT_RAW_JPEG
                            rawCaptureEnabled && supportsRawOnly ->
                                ImageCapture.OUTPUT_FORMAT_RAW
                            else -> ImageCapture.OUTPUT_FORMAT_JPEG
                        }
                    boundRawOutputMode = desiredOutputFormat
                    if (desiredOutputFormat != ImageCapture.OUTPUT_FORMAT_JPEG) {
                        imageCaptureBuilder.setOutputFormat(desiredOutputFormat)
                    }
                    Camera2Interop.Extender(imageCaptureBuilder).apply {
                        setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, afMode)
                        applyCamera2ManualOptions(this, manualControls, hardwareCaps, false)
                    }
                    val imageCapture = imageCaptureBuilder.build()

                    previewUseCase = preview
                    imageCaptureUseCase = imageCapture
                    videoCaptureUseCase = null

                    val wantsHighSpeed =
                        supportsHighSpeed &&
                            (mode == CameraMode.SLO_MO ||
                                (effectiveVideoOption.targetFps >= 120 &&
                                    hasHighSpeedForResolution(preBindInfo, effectiveVideoOption)) ||
                                (effectiveVideoOption == VideoResolutionOption.UHD_60 &&
                                    !supportsStandardAe60Fps(preBindInfo) &&
                                    hasHighSpeedForResolution(preBindInfo, effectiveVideoOption)))

                    val boundCamera =
                        if (mode.isVideoMode && wantsHighSpeed) {
                            bindSloMoOrStandard(
                                provider = provider,
                                lifecycleOwner = lifecycleOwner,
                                selector = selector,
                                preview = preview,
                                videoResolution = effectiveVideoOption,
                                videoBitrate = videoBitrate,
                                isSlowMotion = mode == CameraMode.SLO_MO,
                                enableVideoStabilization = wantStabilization && supportsVideoStab,
                            )
                        } else if (mode.isVideoMode && supportsVideo) {
                            val videoCapture =
                                buildStandardVideoCapture(
                                    cameraInfo = preBindInfo,
                                    resolution = effectiveVideoOption,
                                    videoBitrate = videoBitrate,
                                    enableVideoStabilization = wantStabilization && supportsVideoStab,
                                )
                            videoCaptureUseCase = videoCapture
                            imageCaptureUseCase = null
                            // Bind max 2 streams (Preview + VideoCapture) for LIMITED/LEGACY compatibility
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                preview,
                                videoCapture,
                            )
                        } else {
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                preview,
                                imageCapture,
                            )
                        }

                    camera = boundCamera

                    val info = boundCamera.cameraInfo
                    val zoomState = info.zoomState.value
                    val expState = info.exposureState

                    val capabilities =
                        CameraCapabilities(
                            activeCameraId =
                                runCatching { Camera2CameraInfo.from(info).cameraId }.getOrDefault(""),
                            hasBackCamera = hasBack,
                            hasFrontCamera = hasFront,
                            hasFlashUnit = info.hasFlashUnit(),
                            minZoomRatio = zoomState?.minZoomRatio ?: 1f,
                            maxZoomRatio = zoomState?.maxZoomRatio ?: 8f,
                            exposureMinIndex = expState.exposureCompensationRange.lower,
                            exposureMaxIndex = expState.exposureCompensationRange.upper,
                            exposureStepEv = expState.exposureCompensationStep.toFloat(),
                            supportsVideoRecording = supportsVideo,
                            supportsHighSpeedVideo = supportsHighSpeed,
                            supports4k = supports4k,
                            maxSupportedFps = maxSupportedFps,
                            supportsVideoStabilization = supportsVideoStab || supportsPreviewStab,
                            supportedVideoOptions = supportedVideoOptions,
                            supportsManualSensor = hardwareCaps.supportsManualSensor,
                            isoMin = hardwareCaps.isoMin,
                            isoMax = hardwareCaps.isoMax,
                            exposureTimeMinNs = hardwareCaps.exposureMinNs,
                            exposureTimeMaxNs = hardwareCaps.exposureMaxNs,
                            minFocusDistanceDiopters = hardwareCaps.minFocusDistance,
                            supportedWhiteBalances = hardwareCaps.supportedWhiteBalances,
                            availableLenses = availableLenses,
                            supportedPhotoResolutions = hardwareCaps.photoResolutions,
                            supportsRawCapture = supportsRaw,
                            hardwareLevelLabel = hardwareCaps.hardwareLevelLabel,
                        )
                    currentCapabilities = capabilities
                    onCapabilitiesChanged(capabilities)

                    zoomController.attachCamera(boundCamera, lifecycleOwner)

                    if (!manualControls.isManualFocus) {
                        previewView.post {
                            if (previewView.width > 0 && previewView.height > 0) {
                                focusAt(
                                    viewX = previewView.width * 0.5f,
                                    viewY = previewView.height * 0.45f,
                                    lockFocus = false,
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    onError(e.localizedMessage ?: "Unable to initialize camera")
                }
            },
            mainExecutor,
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyManualControls(manual: ManualControlsState) {
        val cam = camera ?: return
        val caps = currentCapabilities
        val builder = CaptureRequestOptions.Builder()

        if (manual.isManualExposureActive && caps.supportsManualSensor) {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_OFF,
            )
            builder.setCaptureRequestOption(
                CaptureRequest.SENSOR_SENSITIVITY,
                manual.isoValue.coerceIn(caps.isoMin, caps.isoMax),
            )
            builder.setCaptureRequestOption(
                CaptureRequest.SENSOR_EXPOSURE_TIME,
                manual.shutterSpeedNs.coerceIn(caps.exposureTimeMinNs, caps.exposureTimeMaxNs),
            )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON,
            )
        }

        if (manual.isManualFocus && caps.minFocusDistanceDiopters > 0f) {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_OFF,
            )
            builder.setCaptureRequestOption(
                CaptureRequest.LENS_FOCUS_DISTANCE,
                manual.focusDistanceDiopters.coerceIn(0f, caps.minFocusDistanceDiopters),
            )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (currentIsVideoMode) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
            )
        }

        val wbMode =
            if (manual.whiteBalance in caps.supportedWhiteBalances) {
                manual.whiteBalance.camera2Mode
            } else {
                CaptureRequest.CONTROL_AWB_MODE_AUTO
            }
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, wbMode)

        runCatching {
            Camera2CameraControl.from(cam.cameraControl)
                .setCaptureRequestOptions(builder.build())
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun <T> applyCamera2ManualOptions(
        extender: Camera2Interop.Extender<T>,
        manual: ManualControlsState,
        hw: HardwareCaps,
        isVideoMode: Boolean,
    ) {
        if (manual.isManualExposureActive && hw.supportsManualSensor) {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_OFF,
            )
            extender.setCaptureRequestOption(
                CaptureRequest.SENSOR_SENSITIVITY,
                manual.isoValue.coerceIn(hw.isoMin, hw.isoMax),
            )
            extender.setCaptureRequestOption(
                CaptureRequest.SENSOR_EXPOSURE_TIME,
                manual.shutterSpeedNs.coerceIn(hw.exposureMinNs, hw.exposureMaxNs),
            )
        } else {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON,
            )
        }

        if (manual.isManualFocus && hw.minFocusDistance > 0f) {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_OFF,
            )
            extender.setCaptureRequestOption(
                CaptureRequest.LENS_FOCUS_DISTANCE,
                manual.focusDistanceDiopters.coerceIn(0f, hw.minFocusDistance),
            )
        } else {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (isVideoMode) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
            )
        }

        val wbMode =
            if (manual.whiteBalance in hw.supportedWhiteBalances) {
                manual.whiteBalance.camera2Mode
            } else {
                CaptureRequest.CONTROL_AWB_MODE_AUTO
            }
        extender.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, wbMode)
    }

    private data class HardwareCaps(
        val supportsManualSensor: Boolean = false,
        val isoMin: Int = 100,
        val isoMax: Int = 3200,
        val exposureMinNs: Long = 100_000L,
        val exposureMaxNs: Long = 250_000_000L,
        val minFocusDistance: Float = 0f,
        val supportedWhiteBalances: List<WhiteBalanceMode> = listOf(WhiteBalanceMode.AUTO),
        val photoResolutions: List<PhotoResolutionOption> = emptyList(),
        val hardwareLevelLabel: String = "LIMITED",
    )

    @OptIn(ExperimentalCamera2Interop::class)
    private fun inspectCamera2Hardware(cameraInfo: CameraInfo): HardwareCaps {
        val cam2 = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
            ?: return HardwareCaps()
        val capabilities =
            cam2.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        val hasManualCap =
            capabilities?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) ==
                true
        val isoRange = cam2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange =
            cam2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val supportsManual = hasManualCap && isoRange != null && expRange != null

        val minFocusDist =
            (cam2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
                ?: 0f)
                .coerceAtLeast(0f)

        val awbModes =
            cam2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
        val wbList =
            if (awbModes != null) {
                WhiteBalanceMode.entries.filter { awbModes.contains(it.camera2Mode) }
                    .ifEmpty { listOf(WhiteBalanceMode.AUTO) }
            } else {
                listOf(WhiteBalanceMode.AUTO)
            }

        val configMap =
            cam2.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawJpegSizes = configMap?.getOutputSizes(ImageFormat.JPEG).orEmpty()
        val sortedSizes =
            rawJpegSizes
                .filter { it.width >= 640 && it.height >= 480 }
                .distinctBy { it.width to it.height }
                .sortedByDescending { it.width.toLong() * it.height.toLong() }

        val pickedResolutions =
            if (sortedSizes.isNotEmpty()) {
                val selected = mutableListOf<Size>()
                selected.add(sortedSizes.first())
                val targets = listOf(12_500_000L, 8_500_000L, 2_200_000L)
                for (target in targets) {
                    val closest =
                        sortedSizes.minByOrNull {
                            kotlin.math.abs(it.width.toLong() * it.height.toLong() - target)
                        }
                    if (closest != null && selected.none { it.width == closest.width && it.height == closest.height }) {
                        selected.add(closest)
                    }
                }
                selected
                    .sortedByDescending { it.width.toLong() * it.height.toLong() }
                    .take(4)
                    .map { sz ->
                        val mp = (sz.width.toLong() * sz.height.toLong()) / 1_000_000.0
                        val mpLabel =
                            if (mp >= 1.5) String.format(Locale.US, "%.0f MP", mp.roundToInt().toDouble())
                            else "${sz.height}p"
                        PhotoResolutionOption(
                            width = sz.width,
                            height = sz.height,
                            label = "$mpLabel (${sz.width}×${sz.height})",
                        )
                    }
            } else {
                emptyList()
            }

        val hwLevel =
            when (cam2.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL 3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "LEGACY"
            }

        return HardwareCaps(
            supportsManualSensor = supportsManual,
            isoMin = isoRange?.lower ?: 100,
            isoMax = isoRange?.upper ?: 3200,
            exposureMinNs = expRange?.lower ?: 100_000L,
            exposureMaxNs = expRange?.upper ?: 250_000_000L,
            minFocusDistance = minFocusDist,
            supportedWhiteBalances = wbList,
            photoResolutions = pickedResolutions,
            hardwareLevelLabel = hwLevel,
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun queryLensesForFacing(
        provider: ProcessCameraProvider,
        targetFacing: Int,
    ): List<CameraLensOption> {
        val matching =
            provider.availableCameraInfos.mapNotNull { info ->
                val cam2 = runCatching { Camera2CameraInfo.from(info) }.getOrNull() ?: return@mapNotNull null
                val facing = cam2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                if (facing != targetFacing) return@mapNotNull null
                val focalLengths =
                    cam2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val focal = focalLengths?.firstOrNull() ?: 4.5f
                Triple(cam2.cameraId, focal, facing == CameraCharacteristics.LENS_FACING_FRONT)
            }
        if (matching.isEmpty()) return emptyList()
        val sorted = matching.sortedBy { it.second }
        return sorted.mapIndexed { idx, (id, focal, isFront) ->
            val label =
                when {
                    isFront -> if (sorted.size > 1) "Front ${idx + 1}" else "Front"
                    sorted.size == 1 -> "Wide"
                    focal < 3.0f -> "Ultra-Wide"
                    idx == sorted.lastIndex && focal > 7.5f -> "Telephoto"
                    else -> "Wide"
                }
            CameraLensOption(
                cameraId = id,
                label = label,
                focalLengthMm = focal,
                isFront = isFront,
            )
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun computeSupportedVideoOptions(
        cameraInfo: CameraInfo,
        supportsHighSpeed: Boolean,
    ): List<VideoResolutionOption> {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
            ?: return listOf(VideoResolutionOption.FHD_30)
        val camIdStr = cam2Info.cameraId
        val camIdInt = camIdStr.toIntOrNull() ?: return listOf(VideoResolutionOption.FHD_30)
        val configMap =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return listOf(VideoResolutionOption.FHD_30)
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: emptyArray()
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: emptyArray()
        if (recorderSizes.isEmpty() && privateSizes.isEmpty()) {
            return listOf(VideoResolutionOption.FHD_30)
        }

        val supports720 =
            hasValidatedVideoProfile(
                camIdStr = camIdStr,
                camIdInt = camIdInt,
                quality = CamcorderProfile.QUALITY_720P,
                recorderSizes = recorderSizes,
                privateSizes = privateSizes,
            )
        val supports1080 =
            hasValidatedVideoProfile(
                camIdStr = camIdStr,
                camIdInt = camIdInt,
                quality = CamcorderProfile.QUALITY_1080P,
                recorderSizes = recorderSizes,
                privateSizes = privateSizes,
            )
        val supports4k =
            hasValidatedVideoProfile(
                camIdStr = camIdStr,
                camIdInt = camIdInt,
                quality = CamcorderProfile.QUALITY_2160P,
                recorderSizes = recorderSizes,
                privateSizes = privateSizes,
            )

        val camxRanges = cameraInfo.supportedFrameRateRanges
        val cam2AeRanges =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.toList()
                .orEmpty()
        val combinedAeRanges = (camxRanges + cam2AeRanges).distinct()

        val supports24 = combinedAeRanges.any { it.lower <= 24 && it.upper >= 24 }
        val supports30 = combinedAeRanges.any { it.lower <= 30 && it.upper >= 30 } || combinedAeRanges.isEmpty()
        val supportsAe60 = combinedAeRanges.any { it.upper >= 60 }
        val supportsAe120 = combinedAeRanges.any { it.upper >= 120 }

        val hsSizes: Array<Size> = configMap.highSpeedVideoSizes ?: emptyArray()

        val supports720x60 =
            supports720 &&
                (supportsAe60 || hasHighSpeedSizeFps(configMap, hsSizes, 1280, 720, 60)) &&
                !isSurfaceCappedBelowFps(configMap, 1280, 720, 60) &&
                hasAnyHardwareEncoderForSizeAndRate(1280, 720, 60.0)

        val fhdMinDurationNs = queryMinFrameDurationNs(configMap, 1920, 1080)
        val supports1080x60 =
            supports1080 &&
                (supportsAe60 ||
                    hasPositiveFrameDurationForFps(fhdMinDurationNs, 60) ||
                    hasHighSpeedSizeFps(configMap, hsSizes, 1920, 1080, 60)) &&
                !hasExplicitFrameDurationCapForFps(fhdMinDurationNs, 60) &&
                hasAnyHardwareEncoderForSizeAndRate(1920, 1080, 60.0)

        val hasHs1080x120 =
            supportsHighSpeed &&
                hasHighSpeedSizeFps(configMap, hsSizes, 1920, 1080, 120) &&
                hasValidatedVideoProfile(
                    camIdStr = camIdStr,
                    camIdInt = camIdInt,
                    quality = CamcorderProfile.QUALITY_HIGH_SPEED_1080P,
                    recorderSizes = recorderSizes,
                    privateSizes = privateSizes,
                    highSpeedSizes = hsSizes,
                    isHighSpeed = true,
                ) &&
                hasAnyHardwareEncoderForSizeAndRate(1920, 1080, 120.0)

        val hasStandard1080x120 =
            supports1080 &&
                (supportsAe120 || hasPositiveFrameDurationForFps(fhdMinDurationNs, 120)) &&
                !hasExplicitFrameDurationCapForFps(fhdMinDurationNs, 120) &&
                hasAnyHardwareEncoderForSizeAndRate(1920, 1080, 120.0)

        val supports1080x120 = hasHs1080x120 || hasStandard1080x120

        val uhdMinDurationNs = queryMinFrameDurationNs(configMap, 3840, 2160)
        val hasHs4k60 =
            supportsHighSpeed &&
                hasHighSpeedSizeFps(configMap, hsSizes, 3840, 2160, 60) &&
                hasValidatedVideoProfile(
                    camIdStr = camIdStr,
                    camIdInt = camIdInt,
                    quality = CamcorderProfile.QUALITY_HIGH_SPEED_2160P,
                    recorderSizes = recorderSizes,
                    privateSizes = privateSizes,
                    highSpeedSizes = hsSizes,
                    isHighSpeed = true,
                )

        val supports4k60 =
            supports4k &&
                hasAnyHardwareEncoderForSizeAndRate(3840, 2160, 60.0) &&
                ((supportsAe60 && !hasExplicitFrameDurationCapForFps(uhdMinDurationNs, 60)) ||
                    hasPositiveFrameDurationForFps(uhdMinDurationNs, 60) ||
                    hasHs4k60)

        val hasHs4k120 =
            supportsHighSpeed &&
                hasHighSpeedSizeFps(configMap, hsSizes, 3840, 2160, 120) &&
                hasValidatedVideoProfile(
                    camIdStr = camIdStr,
                    camIdInt = camIdInt,
                    quality = CamcorderProfile.QUALITY_HIGH_SPEED_2160P,
                    recorderSizes = recorderSizes,
                    privateSizes = privateSizes,
                    highSpeedSizes = hsSizes,
                    isHighSpeed = true,
                ) &&
                hasAnyHardwareEncoderForSizeAndRate(3840, 2160, 120.0)

        val list = mutableListOf<VideoResolutionOption>()
        if (supports4k) {
            if (supports4k60) list.add(VideoResolutionOption.UHD_60)
            if (hasHs4k120) list.add(VideoResolutionOption.UHD_120)
            if (supports30) list.add(VideoResolutionOption.UHD_30)
            if (supports24) list.add(VideoResolutionOption.UHD_24)
        }
        if (supports1080 || hasHs1080x120) {
            if (supports1080x120) list.add(VideoResolutionOption.FHD_120)
            if (supports1080x60) list.add(VideoResolutionOption.FHD_60)
            if (supports1080 && supports30) list.add(VideoResolutionOption.FHD_30)
            if (supports1080 && supports24) list.add(VideoResolutionOption.FHD_24)
        }
        if (supports720) {
            if (supports720x60) list.add(VideoResolutionOption.HD_60)
            if (supports30) list.add(VideoResolutionOption.HD_30)
            if (supports24) list.add(VideoResolutionOption.HD_24)
        }
        return list.ifEmpty { listOf(VideoResolutionOption.FHD_30) }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun supportsStandardAe60Fps(cameraInfo: CameraInfo): Boolean {
        if (cameraInfo.supportedFrameRateRanges.any { it.upper >= 60 }) return true
        val cam2Ae =
            runCatching {
                Camera2CameraInfo.from(cameraInfo)
                    .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            }.getOrNull() ?: return false
        return cam2Ae.any { it.upper >= 60 }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun hasHighSpeedForResolution(
        cameraInfo: CameraInfo,
        option: VideoResolutionOption,
    ): Boolean {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull() ?: return false
        val configMap =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return false
        val hsSizes = configMap.highSpeedVideoSizes ?: return false
        val (minW, minH) =
            when (option.resLabel) {
                "4K" -> 3840 to 2160
                "1080P" -> 1920 to 1080
                else -> 1280 to 720
            }
        return hasHighSpeedSizeFps(configMap, hsSizes, minW, minH, option.targetFps)
    }

    private fun hasHighSpeedSizeFps(
        configMap: android.hardware.camera2.params.StreamConfigurationMap,
        hsSizes: Array<Size>,
        minWidth: Int,
        minHeight: Int,
        minFps: Int,
    ): Boolean {
        return hsSizes.any { sz ->
            sz.width >= minWidth &&
                sz.height >= minHeight &&
                (configMap.getHighSpeedVideoFpsRangesFor(sz)?.any { it.upper >= minFps } == true)
        }
    }

    private fun queryMinFrameDurationNs(
        configMap: android.hardware.camera2.params.StreamConfigurationMap,
        width: Int,
        height: Int,
    ): Long {
        val targetSize = Size(width, height)
        val recorderDuration =
            runCatching {
                configMap.getOutputMinFrameDuration(MediaRecorder::class.java, targetSize)
            }.getOrDefault(0L)
        if (recorderDuration > 0L) return recorderDuration
        return runCatching {
            configMap.getOutputMinFrameDuration(ImageFormat.PRIVATE, targetSize)
        }.getOrDefault(0L)
    }

    private fun isSurfaceCappedBelowFps(
        configMap: android.hardware.camera2.params.StreamConfigurationMap,
        width: Int,
        height: Int,
        targetFps: Int,
    ): Boolean = hasExplicitFrameDurationCapForFps(queryMinFrameDurationNs(configMap, width, height), targetFps)

    @OptIn(ExperimentalCamera2Interop::class)
    private fun buildStandardVideoCapture(
        cameraInfo: CameraInfo,
        resolution: VideoResolutionOption,
        videoBitrate: VideoBitrateOption,
        enableVideoStabilization: Boolean,
    ): VideoCapture<Recorder> {
        val preferredQualities =
            when (resolution.resLabel) {
                "4K" -> listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
                "1080P" -> listOf(Quality.FHD, Quality.HD, Quality.SD)
                else -> listOf(Quality.HD, Quality.FHD, Quality.SD)
            }
        val qualitySelector =
            QualitySelector.fromOrderedList(
                preferredQualities,
                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
            )
        val safeBitrate = resolveClampedEncoderBitrate(resolution, videoBitrate.bitrateBps)
        val recorderBuilder = Recorder.Builder().setQualitySelector(qualitySelector)
        if (safeBitrate > 0) {
            recorderBuilder.setTargetVideoEncodingBitRate(safeBitrate)
        }
        val recorder = recorderBuilder.build()
        val builder = VideoCapture.Builder(recorder).setDynamicRange(DynamicRange.SDR)
        if (enableVideoStabilization) {
            builder.setVideoStabilizationEnabled(true)
        }
        selectBestFpsRange(cameraInfo, resolution.targetFps)?.let { range ->
            if (range in cameraInfo.supportedFrameRateRanges) {
                builder.setTargetFrameRate(range)
            } else {
                Camera2Interop.Extender(builder)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
            }
        }
        return builder.build()
    }

    private fun resolveClampedEncoderBitrate(
        resolution: VideoResolutionOption,
        requestedBps: Int,
    ): Int {
        val (w, h) =
            when (resolution.resLabel) {
                "4K" -> 3840 to 2160
                "1080P" -> 1920 to 1080
                else -> 1280 to 720
            }
        val targetFps = resolution.targetFps.toDouble()
        val mimes = listOf(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_HEVC)
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var fallbackRange: Range<Int>? = null
        for (mime in mimes) {
            for (info in list.codecInfos) {
                if (!info.isEncoder) continue
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (info.isAlias || info.isSoftwareOnly || !info.isHardwareAccelerated) continue
                } else {
                    val lowerName = info.name.lowercase()
                    if (lowerName.startsWith("omx.google.") || lowerName.startsWith("c2.android.")) {
                        continue
                    }
                }
                val matchedMime =
                    info.supportedTypes.firstOrNull { it.equals(mime, ignoreCase = true) }
                        ?: continue
                val videoCaps =
                    runCatching { info.getCapabilitiesForType(matchedMime).videoCapabilities }
                        .getOrNull() ?: continue
                if (videoCaps.areSizeAndRateSupported(w, h, targetFps)) {
                    val range = videoCaps.bitrateRange
                    return requestedBps.coerceIn(range.lower, range.upper)
                }
                if (fallbackRange == null && videoCaps.isSizeSupported(w, h)) {
                    fallbackRange = videoCaps.bitrateRange
                }
            }
        }
        return fallbackRange?.let { requestedBps.coerceIn(it.lower, it.upper) } ?: requestedBps
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun selectBestFpsRange(cameraInfo: CameraInfo, desiredFps: Int): Range<Int>? {
        val camxRanges = cameraInfo.supportedFrameRateRanges.toList()
        val cam2Ranges =
            runCatching {
                Camera2CameraInfo.from(cameraInfo)
                    .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                    ?.toList()
            }.getOrNull().orEmpty()
        val combined = (camxRanges + cam2Ranges).distinct()
        if (combined.isEmpty()) return null
        val picked =
            pickBestFpsPair(
                ranges = combined.map { it.lower to it.upper },
                desiredFps = desiredFps,
                preferConstant = desiredFps >= 60,
            ) ?: return null
        return combined.firstOrNull { it.lower == picked.first && it.upper == picked.second }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun resolveMaxSupportedFps(
        cameraInfo: CameraInfo,
        supportsHighSpeed: Boolean,
    ): Int {
        var maxFps = cameraInfo.supportedFrameRateRanges.maxOfOrNull { it.upper } ?: 30
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
        val cam2AeMax =
            cam2Info?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.maxOfOrNull { it.upper } ?: 0
        if (cam2AeMax > maxFps) maxFps = cam2AeMax
        if (supportsHighSpeed) {
            val configMap =
                cam2Info?.getCameraCharacteristic(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
                )
            val hsMax =
                configMap?.highSpeedVideoFpsRanges?.maxOfOrNull { it.upper } ?: 0
            if (hsMax > maxFps) maxFps = hsMax
        }
        return maxFps.coerceAtLeast(30)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun hasHardwareVideoStabilization(cameraInfo: CameraInfo): Boolean {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull() ?: return false
        val modes =
            cam2Info.getCameraCharacteristic(
                CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES
            ) ?: return false
        return modes.any { mode ->
            mode == CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    mode == CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun has4kEncoderProfile(cameraInfo: CameraInfo): Boolean {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull() ?: return false
        val camIdStr = cam2Info.cameraId
        val camIdInt = camIdStr.toIntOrNull() ?: return false
        val configMap =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return false
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: emptyArray()
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: emptyArray()
        return hasValidatedVideoProfile(
            camIdStr = camIdStr,
            camIdInt = camIdInt,
            quality = CamcorderProfile.QUALITY_2160P,
            recorderSizes = recorderSizes,
            privateSizes = privateSizes,
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun hasStandardVideoEncoderProfiles(cameraInfo: CameraInfo): Boolean {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull() ?: return false
        val camIdStr = cam2Info.cameraId
        val camIdInt = camIdStr.toIntOrNull() ?: return false
        val configMap =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return false
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: emptyArray()
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: emptyArray()
        if (recorderSizes.isEmpty() && privateSizes.isEmpty()) return false

        val standardQualities =
            intArrayOf(
                CamcorderProfile.QUALITY_2160P,
                CamcorderProfile.QUALITY_1080P,
                CamcorderProfile.QUALITY_720P,
                CamcorderProfile.QUALITY_480P,
            )
        return standardQualities.any { quality ->
            hasValidatedVideoProfile(
                camIdStr = camIdStr,
                camIdInt = camIdInt,
                quality = quality,
                recorderSizes = recorderSizes,
                privateSizes = privateSizes,
            )
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun hasHighSpeedVideoEncoderProfiles(cameraInfo: CameraInfo): Boolean {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull() ?: return false
        val capabilities =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        if (capabilities != null &&
            !capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO)
        ) {
            return false
        }
        val configMap =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return false
        val highSpeedSizes = configMap.highSpeedVideoSizes
        if (highSpeedSizes.isNullOrEmpty()) return false
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: emptyArray()
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: emptyArray()

        val camIdStr = cam2Info.cameraId
        val camIdInt = camIdStr.toIntOrNull() ?: return false
        val highSpeedQualities =
            intArrayOf(
                CamcorderProfile.QUALITY_HIGH_SPEED_2160P,
                CamcorderProfile.QUALITY_HIGH_SPEED_1080P,
                CamcorderProfile.QUALITY_HIGH_SPEED_720P,
                CamcorderProfile.QUALITY_HIGH_SPEED_480P,
            )
        return highSpeedQualities.any { quality ->
            hasValidatedVideoProfile(
                camIdStr = camIdStr,
                camIdInt = camIdInt,
                quality = quality,
                recorderSizes = recorderSizes,
                privateSizes = privateSizes,
                highSpeedSizes = highSpeedSizes,
                isHighSpeed = true,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun hasValidatedVideoProfile(
        camIdStr: String,
        camIdInt: Int,
        quality: Int,
        recorderSizes: Array<Size>,
        privateSizes: Array<Size>,
        highSpeedSizes: Array<Size> = emptyArray(),
        isHighSpeed: Boolean = false,
    ): Boolean {
        return runCatching {
            if (!CamcorderProfile.hasProfile(camIdInt, quality)) return@runCatching false

            val width: Int
            val height: Int
            val mime: String
            val fps: Int
            val bitrate: Int

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val allProfiles = CamcorderProfile.getAll(camIdStr, quality) ?: return@runCatching false
                val videoProfile =
                    allProfiles.videoProfiles.firstOrNull { vp ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            vp.bitDepth == 8 && vp.hdrFormat == EncoderProfiles.VideoProfile.HDR_NONE
                        } else {
                            true
                        }
                    } ?: allProfiles.videoProfiles.firstOrNull() ?: return@runCatching false
                width = videoProfile.width
                height = videoProfile.height
                mime = videoProfile.mediaType
                fps = videoProfile.frameRate
                bitrate = videoProfile.bitrate
            } else {
                val profile = CamcorderProfile.get(camIdInt, quality) ?: return@runCatching false
                width = profile.videoFrameWidth
                height = profile.videoFrameHeight
                mime = MediaFormat.MIMETYPE_VIDEO_AVC
                fps = profile.videoFrameRate
                bitrate = profile.videoBitRate
            }

            if (width <= 0 || height <= 0 || bitrate <= 0 || fps <= 0) return@runCatching false

            val sizeSupportedBySurface =
                if (isHighSpeed) {
                    highSpeedSizes.any { it.width == width && it.height == height }
                } else {
                    recorderSizes.any { it.width == width && it.height == height } ||
                        privateSizes.any { it.width == width && it.height == height }
                }
            if (!sizeSupportedBySurface) return@runCatching false

            hasHardwareOrValidEncoder(mime, width, height, fps)
        }.getOrDefault(false)
    }

    private fun hasAnyHardwareEncoderForSizeAndRate(
        width: Int,
        height: Int,
        fps: Double,
    ): Boolean {
        return hasHardwareOrValidEncoder(MediaFormat.MIMETYPE_VIDEO_AVC, width, height, fps.roundToInt()) ||
            hasHardwareOrValidEncoder(MediaFormat.MIMETYPE_VIDEO_HEVC, width, height, fps.roundToInt())
    }

    private fun hasHardwareOrValidEncoder(
        mimeType: String,
        width: Int,
        height: Int,
        fps: Int,
    ): Boolean {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (info.isAlias || info.isSoftwareOnly || !info.isHardwareAccelerated) continue
            } else {
                val lowerName = info.name.lowercase()
                if (lowerName.startsWith("omx.google.") || lowerName.startsWith("c2.android.")) {
                    continue
                }
            }
            val matchedType =
                info.supportedTypes.firstOrNull { it.equals(mimeType, ignoreCase = true) }
                    ?: continue
            val caps = runCatching { info.getCapabilitiesForType(matchedType) }.getOrNull() ?: continue
            val videoCaps = caps.videoCapabilities ?: continue
            val sizeSupported = videoCaps.isSizeSupported(width, height)
            val rateSupported = videoCaps.areSizeAndRateSupported(width, height, fps.toDouble())
            if (sizeSupported && rateSupported && videoCaps.bitrateRange.upper > 0) {
                return true
            }
        }
        return false
    }

    @OptIn(ExperimentalHighSpeedVideo::class, ExperimentalSessionConfig::class)
    private fun bindSloMoOrStandard(
        provider: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        selector: CameraSelector,
        preview: Preview,
        videoResolution: VideoResolutionOption,
        videoBitrate: VideoBitrateOption,
        isSlowMotion: Boolean,
        enableVideoStabilization: Boolean,
    ): Camera {
        val cameraInfo = provider.getCameraInfo(selector)
        val highSpeedCaps = Recorder.getHighSpeedVideoCapabilities(cameraInfo)
        val supportedQualities = highSpeedCaps?.getSupportedQualities(DynamicRange.SDR).orEmpty()
        if (supportedQualities.isNotEmpty()) {
            val chosenQuality =
                when {
                    videoResolution.resLabel == "4K" && supportedQualities.contains(Quality.UHD) ->
                        Quality.UHD
                    videoResolution.resLabel == "1080P" && supportedQualities.contains(Quality.FHD) ->
                        Quality.FHD
                    videoResolution.resLabel == "720P" && supportedQualities.contains(Quality.HD) ->
                        Quality.HD
                    supportedQualities.contains(Quality.FHD) -> Quality.FHD
                    else -> supportedQualities.first()
                }
            val highSpeedRecorder =
                Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(chosenQuality))
                    .build()
            val highSpeedVideo =
                VideoCapture.Builder(highSpeedRecorder)
                    .setDynamicRange(DynamicRange.SDR)
                    .build()
            val sessionBuilder =
                HighSpeedVideoSessionConfig.Builder(highSpeedVideo)
                    .setPreview(preview)
                    .setSlowMotionEnabled(isSlowMotion)
            val fpsRanges = cameraInfo.getSupportedFrameRateRanges(sessionBuilder.build())
            val pickedPair =
                pickBestFpsPair(
                    ranges = fpsRanges.map { it.lower to it.upper },
                    desiredFps = videoResolution.targetFps.coerceAtLeast(if (isSlowMotion) 120 else 60),
                    preferConstant = true,
                )
            val selectedRange =
                pickedPair?.let { pair ->
                    fpsRanges.firstOrNull { it.lower == pair.first && it.upper == pair.second }
                } ?: fpsRanges.maxByOrNull { it.upper }
            if (selectedRange != null) {
                sessionBuilder.setFrameRateRange(selectedRange)
                videoCaptureUseCase = highSpeedVideo
                imageCaptureUseCase = null
                return provider.bindToLifecycle(lifecycleOwner, selector, sessionBuilder.build())
            }
        }
        val fallbackVideo =
            buildStandardVideoCapture(
                cameraInfo = cameraInfo,
                resolution = videoResolution,
                videoBitrate = videoBitrate,
                enableVideoStabilization = enableVideoStabilization,
            )
        videoCaptureUseCase = fallbackVideo
        imageCaptureUseCase = null
        return provider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            fallbackVideo,
        )
    }

    fun capturePreviewBitmap(): Bitmap? = boundPreviewView?.bitmap

    fun setFlashMode(flashMode: FlashMode) {
        imageCaptureUseCase?.flashMode = mapFlashMode(flashMode)
    }

    fun setTorchEnabled(enabled: Boolean) {
        val cam = camera ?: return
        if (cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(enabled)
        }
    }

    fun setZoomRatio(ratio: Float) {
        zoomController.setZoomRatioImmediate(ratio)
    }

    fun setExposureIndex(index: Int) {
        val cam = camera ?: return
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        if (range.upper > range.lower) {
            cam.cameraControl.setExposureCompensationIndex(index.coerceIn(range.lower, range.upper))
        }
    }

    fun focusAt(
        viewX: Float,
        viewY: Float,
        lockFocus: Boolean = false,
        onFocusResult: (Boolean) -> Unit = {},
    ) {
        val cam = camera ?: return
        val pv = boundPreviewView ?: return
        val point = pv.meteringPointFactory.createPoint(viewX, viewY, 0.32f)
        val builder =
            FocusMeteringAction.Builder(
                point,
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
            )
        if (lockFocus) {
            builder.disableAutoCancel()
        } else {
            builder.setAutoCancelDuration(8, TimeUnit.SECONDS)
        }
        val future = cam.cameraControl.startFocusAndMetering(builder.build())
        future.addListener(
            {
                val locked = runCatching { future.get().isFocusSuccessful }.getOrDefault(lockFocus)
                onFocusResult(locked)
            },
            mainExecutor,
        )
    }

    fun unlockFocus() {
        camera?.cameraControl?.cancelFocusAndMetering()
    }

    fun playTimerBeep() {
        runCatching {
            val tg =
                toneGenerator
                    ?: ToneGenerator(AudioManager.STREAM_SYSTEM, 48).also { toneGenerator = it }
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
        }
    }

    fun capturePhoto(
        playShutterSound: Boolean,
        saveLocation: SaveLocationOption,
        onImageProxy: (ImageProxy) -> Unit,
        onRawSaved: (Uri?, String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val capture = imageCaptureUseCase
        if (capture == null) {
            onError("Camera is not ready")
            return
        }
        if (playShutterSound) {
            runCatching { shutterSound.play(MediaActionSound.SHUTTER_CLICK) }
        }

        if (boundRawOutputMode == ImageCapture.OUTPUT_FORMAT_RAW_JPEG) {
            val (rawVals, rawCollection) = mediaRepo.createRawDngMediaStoreOptions(saveLocation)
            val (jpgVals, jpgCollection) = mediaRepo.createJpegMediaStoreOptions(saveLocation)
            val rawName = rawVals.getAsString(android.provider.MediaStore.Images.Media.DISPLAY_NAME) ?: "RAW.dng"
            val rawOpts =
                ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    rawCollection,
                    rawVals,
                ).build()
            val jpgOpts =
                ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    jpgCollection,
                    jpgVals,
                ).build()
            capture.takePicture(
                rawOpts,
                jpgOpts,
                captureExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        onRawSaved(outputFileResults.savedUri, rawName)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        mainExecutor.execute {
                            onError(exception.localizedMessage ?: "RAW+JPEG capture failed")
                        }
                    }
                },
            )
            return
        } else if (boundRawOutputMode == ImageCapture.OUTPUT_FORMAT_RAW) {
            val (rawVals, rawCollection) = mediaRepo.createRawDngMediaStoreOptions(saveLocation)
            val rawName = rawVals.getAsString(android.provider.MediaStore.Images.Media.DISPLAY_NAME) ?: "RAW.dng"
            val rawOpts =
                ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    rawCollection,
                    rawVals,
                ).build()
            capture.takePicture(
                rawOpts,
                captureExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        onRawSaved(outputFileResults.savedUri, rawName)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        mainExecutor.execute {
                            onError(exception.localizedMessage ?: "RAW capture failed")
                        }
                    }
                },
            )
            return
        }

        capture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    onImageProxy(image)
                }

                override fun onError(exception: ImageCaptureException) {
                    mainExecutor.execute {
                        onError(exception.localizedMessage ?: "Capture failed")
                    }
                }
            },
        )
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        hasAudioPermission: Boolean,
        flashTorchEnabled: Boolean,
        playSound: Boolean,
        saveLocation: SaveLocationOption,
        onStarted: () -> Unit,
        onFinalized: (Uri?, String?) -> Unit,
    ) {
        val videoCapture = videoCaptureUseCase
        if (videoCapture == null) {
            onFinalized(null, "Video recording is unavailable on this camera")
            return
        }
        if (activeRecording != null) return

        if (flashTorchEnabled) {
            setTorchEnabled(true)
        }
        if (playSound) {
            runCatching { shutterSound.play(MediaActionSound.START_VIDEO_RECORDING) }
        }

        val (values, collectionUri) = mediaRepo.createVideoMediaStoreOptions(saveLocation)
        val outputOptions = MediaStoreOutputOptions.Builder(context.contentResolver, collectionUri)
            .setContentValues(values)
            .build()

        var pendingRecording = videoCapture.output.prepareRecording(context, outputOptions)
        if (hasAudioPermission) {
            pendingRecording = pendingRecording.withAudioEnabled()
        }

        activeRecording =
            pendingRecording.start(mainExecutor) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> onStarted()
                    is VideoRecordEvent.Finalize -> {
                        activeRecording = null
                        setTorchEnabled(false)
                        if (playSound) {
                            runCatching { shutterSound.play(MediaActionSound.STOP_VIDEO_RECORDING) }
                        }
                        if (event.hasError()) {
                            onFinalized(null, "Video recording stopped with error (${event.error})")
                        } else {
                            onFinalized(event.outputResults.outputUri, null)
                        }
                    }
                }
            }
    }

    fun stopRecording() {
        activeRecording?.stop()
    }

    fun togglePauseRecording(): Boolean {
        val rec = activeRecording ?: return false
        return try {
            rec.pause()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun resumeRecording() {
        activeRecording?.resume()
    }

    fun release() {
        zoomController.detach()
        activeRecording?.stop()
        activeRecording = null
        captureExecutor.shutdown()
        runCatching { shutterSound.release() }
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }

    private fun mapFlashMode(flashMode: FlashMode): Int =
        when (flashMode) {
            FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
            FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        }
}

internal fun hasPositiveFrameDurationForFps(minDurationNs: Long, targetFps: Int): Boolean {
    if (minDurationNs <= 0L || targetFps <= 0) return false
    val maxDurationNs = 1_050_000_000L / targetFps
    return minDurationNs <= maxDurationNs
}

internal fun hasExplicitFrameDurationCapForFps(minDurationNs: Long, targetFps: Int): Boolean {
    if (minDurationNs <= 0L || targetFps <= 0) return false
    val maxDurationNs = 1_050_000_000L / targetFps
    return minDurationNs > maxDurationNs
}

internal fun pickBestFpsPair(
    ranges: List<Pair<Int, Int>>,
    desiredFps: Int,
    preferConstant: Boolean,
): Pair<Int, Int>? {
    if (ranges.isEmpty()) return null
    val exactUpper = ranges.filter { it.second == desiredFps && it.first <= desiredFps }
    if (exactUpper.isNotEmpty()) {
        return if (preferConstant) {
            exactUpper.firstOrNull { it.first == desiredFps }
                ?: exactUpper.maxByOrNull { it.first }
        } else {
            exactUpper.minByOrNull { it.first }
        }
    }
    val higher = ranges.filter { it.second >= desiredFps }
    if (higher.isNotEmpty()) {
        val minUpper = higher.minOf { it.second }
        val candidates = higher.filter { it.second == minUpper }
        return if (preferConstant) {
            candidates.maxByOrNull { it.first }
        } else {
            candidates.minByOrNull { it.first }
        }
    }
    val maxLowerUpper = ranges.maxOf { it.second }
    val fallback = ranges.filter { it.second == maxLowerUpper }
    return if (preferConstant) {
        fallback.maxByOrNull { it.first }
    } else {
        fallback.minByOrNull { it.first }
    }
}
