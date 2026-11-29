package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.media.CamcorderProfile
import android.media.EncoderProfiles
import android.media.MediaActionSound
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.ExperimentalSessionConfig
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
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
import com.example.model.CameraMode
import com.example.model.FlashMode
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageCaptureUseCase: ImageCapture? = null
    private var videoCaptureUseCase: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var boundPreviewView: PreviewView? = null

    @OptIn(
        ExperimentalHighSpeedVideo::class,
        ExperimentalSessionConfig::class,
        ExperimentalCamera2Interop::class,
    )
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        isFrontCamera: Boolean,
        mode: CameraMode,
        flashMode: FlashMode,
        videoResolution: VideoResolutionOption,
        stabilizationMode: VideoStabilizationMode,
        onCapabilitiesChanged: (CameraCapabilities) -> Unit,
        onZoomStateChanged: (Float) -> Unit,
        onError: (String) -> Unit,
    ) {
        boundPreviewView = previewView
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
                    val selector =
                        if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA
                        else CameraSelector.DEFAULT_BACK_CAMERA

                    provider.unbindAll()

                    val preBindInfo = provider.getCameraInfo(selector)
                    val supportsVideo = hasStandardVideoEncoderProfiles(preBindInfo)
                    val supportsHighSpeed =
                        supportsVideo && hasHighSpeedVideoEncoderProfiles(preBindInfo)
                    val supports4k = supportsVideo && has4kEncoderProfile(preBindInfo)
                    val maxSupportedFps = resolveMaxSupportedFps(preBindInfo, supportsHighSpeed)
                    val supportsPreviewStab =
                        runCatching {
                            Preview.getPreviewCapabilities(preBindInfo).isStabilizationSupported
                        }.getOrDefault(false)
                    val supportsVideoStab =
                        supportsVideo && hasHardwareVideoStabilization(preBindInfo)
                    val wantStabilization = stabilizationMode != VideoStabilizationMode.OFF

                    val afMode =
                        if (mode.isVideoMode) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                        else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE

                    val previewBuilder =
                        Preview.Builder()
                            .setTargetRotation(previewView.display?.rotation ?: Surface.ROTATION_0)
                    Camera2Interop.Extender(previewBuilder).apply {
                        setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, afMode)
                        setCaptureRequestOption(
                            CaptureRequest.CONTROL_AE_MODE,
                            CaptureRequest.CONTROL_AE_MODE_ON,
                        )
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
                    Camera2Interop.Extender(imageCaptureBuilder).apply {
                        setCaptureRequestOption(
                            CaptureRequest.CONTROL_AF_MODE,
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                        )
                    }
                    val imageCapture = imageCaptureBuilder.build()

                    previewUseCase = preview
                    imageCaptureUseCase = imageCapture
                    videoCaptureUseCase = null

                    val wantsHighSpeed =
                        supportsHighSpeed &&
                            (mode == CameraMode.SLO_MO || videoResolution.targetFps >= 120)

                    val boundCamera =
                        if (mode.isVideoMode && wantsHighSpeed) {
                            bindSloMoOrStandard(
                                provider = provider,
                                lifecycleOwner = lifecycleOwner,
                                selector = selector,
                                preview = preview,
                                videoResolution = videoResolution,
                                isSlowMotion = mode == CameraMode.SLO_MO,
                                enableVideoStabilization = wantStabilization && supportsVideoStab,
                            )
                        } else if (mode.isVideoMode && supportsVideo) {
                            val videoCapture =
                                buildStandardVideoCapture(
                                    cameraInfo = preBindInfo,
                                    resolution = videoResolution,
                                    enableVideoStabilization = wantStabilization && supportsVideoStab,
                                )
                            videoCaptureUseCase = videoCapture
                            imageCaptureUseCase = null
                            // Bind 2 streams (Preview + VideoCapture) to stay compatible with
                            // LIMITED/LEGACY hardware levels and avoid codec/stream contention.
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

                    onCapabilitiesChanged(
                        CameraCapabilities(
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
                        )
                    )

                    info.zoomState.observe(lifecycleOwner) { state ->
                        if (state != null) {
                            onZoomStateChanged(state.zoomRatio)
                        }
                    }

                    // Lock initial center-weighted large-zone AF on bind so focus is sharp & steady immediately
                    previewView.post {
                        if (previewView.width > 0 && previewView.height > 0) {
                            focusAt(
                                viewX = previewView.width * 0.5f,
                                viewY = previewView.height * 0.45f,
                                lockFocus = false,
                            )
                        }
                    }
                } catch (e: Exception) {
                    onError(e.localizedMessage ?: "Unable to initialize camera")
                }
            },
            mainExecutor,
        )
    }

    private fun buildStandardVideoCapture(
        cameraInfo: CameraInfo,
        resolution: VideoResolutionOption,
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
        val recorder = Recorder.Builder().setQualitySelector(qualitySelector).build()
        val builder = VideoCapture.Builder(recorder).setDynamicRange(DynamicRange.SDR)
        if (enableVideoStabilization) {
            builder.setVideoStabilizationEnabled(true)
        }
        selectBestFpsRange(cameraInfo, resolution.targetFps)?.let { range ->
            builder.setTargetFrameRate(range)
        }
        return builder.build()
    }

    private fun selectBestFpsRange(cameraInfo: CameraInfo, desiredFps: Int): Range<Int>? {
        val ranges = cameraInfo.supportedFrameRateRanges
        if (ranges.isEmpty()) return null
        val exact =
            ranges.firstOrNull { it.upper == desiredFps && it.lower <= desiredFps }
                ?: ranges.filter { it.upper >= desiredFps }.minByOrNull { it.upper }
        if (exact != null) return exact
        return ranges.filter { it.upper <= desiredFps }.maxByOrNull { it.upper }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun resolveMaxSupportedFps(
        cameraInfo: CameraInfo,
        supportsHighSpeed: Boolean,
    ): Int {
        var maxFps = cameraInfo.supportedFrameRateRanges.maxOfOrNull { it.upper } ?: 30
        if (supportsHighSpeed) {
            val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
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
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: return false
        val previewSizes = configMap.getOutputSizes(SurfaceTexture::class.java) ?: return false
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: return false
        return hasValidatedVideoProfile(
            camIdStr = camIdStr,
            camIdInt = camIdInt,
            quality = CamcorderProfile.QUALITY_2160P,
            recorderSizes = recorderSizes,
            previewSizes = previewSizes,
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
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: return false
        val previewSizes = configMap.getOutputSizes(SurfaceTexture::class.java) ?: return false
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: return false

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
                previewSizes = previewSizes,
                privateSizes = privateSizes,
            )
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun hasHighSpeedVideoEncoderProfiles(cameraInfo: CameraInfo): Boolean {
        val cam2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull() ?: return false
        val configMap =
            cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return false
        val highSpeedSizes = configMap.highSpeedVideoSizes
        if (highSpeedSizes.isNullOrEmpty()) return false
        val recorderSizes = configMap.getOutputSizes(MediaRecorder::class.java) ?: return false
        val privateSizes = configMap.getOutputSizes(ImageFormat.PRIVATE) ?: return false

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
                previewSizes = highSpeedSizes,
                privateSizes = privateSizes,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun hasValidatedVideoProfile(
        camIdStr: String,
        camIdInt: Int,
        quality: Int,
        recorderSizes: Array<Size>,
        previewSizes: Array<Size>,
        privateSizes: Array<Size>,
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
                    } ?: return@runCatching false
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

            val matchesRecorder = recorderSizes.any { it.width == width && it.height == height }
            val matchesPreview = previewSizes.any { it.width == width && it.height == height }
            val matchesPrivate = privateSizes.any { it.width == width && it.height == height }
            if (!matchesRecorder || !matchesPreview || !matchesPrivate) return@runCatching false

            hasHardwareOrValidEncoder(mime, width, height, fps, bitrate)
        }.getOrDefault(false)
    }

    private fun hasHardwareOrValidEncoder(
        mimeType: String,
        width: Int,
        height: Int,
        fps: Int,
        bitrate: Int,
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
            val bitrateSupported = videoCaps.bitrateRange.contains(bitrate)
            if (sizeSupported && rateSupported && bitrateSupported) {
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
        isSlowMotion: Boolean,
        enableVideoStabilization: Boolean,
    ): Camera {
        val cameraInfo = provider.getCameraInfo(selector)
        val highSpeedCaps = Recorder.getHighSpeedVideoCapabilities(cameraInfo)
        val supportedQualities = highSpeedCaps?.getSupportedQualities(DynamicRange.SDR).orEmpty()
        if (supportedQualities.isNotEmpty()) {
            val chosenQuality =
                if (videoResolution.resLabel == "4K" && supportedQualities.contains(Quality.UHD)) {
                    Quality.UHD
                } else if (supportedQualities.contains(Quality.FHD)) {
                    Quality.FHD
                } else {
                    supportedQualities.first()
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
            if (fpsRanges.isNotEmpty()) {
                sessionBuilder.setFrameRateRange(fpsRanges.maxBy { it.upper })
                videoCaptureUseCase = highSpeedVideo
                imageCaptureUseCase = null
                return provider.bindToLifecycle(lifecycleOwner, selector, sessionBuilder.build())
            }
        }
        val fallbackVideo =
            buildStandardVideoCapture(
                cameraInfo = cameraInfo,
                resolution = videoResolution,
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
        val cam = camera ?: return
        val zoomState = cam.cameraInfo.zoomState.value
        val minZ = zoomState?.minZoomRatio ?: 1f
        val maxZ = zoomState?.maxZoomRatio ?: 8f
        cam.cameraControl.setZoomRatio(ratio.coerceIn(minZ, maxZ))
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
        // Larger 0.32f metering area stabilizes AF/AE on the full subject and prevents focus hunting/drift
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

    fun capturePhoto(
        onImageProxy: (ImageProxy) -> Unit,
        onError: (String) -> Unit,
    ) {
        val capture = imageCaptureUseCase
        if (capture == null) {
            onError("Camera is not ready")
            return
        }
        runCatching { shutterSound.play(MediaActionSound.SHUTTER_CLICK) }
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
        runCatching { shutterSound.play(MediaActionSound.START_VIDEO_RECORDING) }

        val (values, collectionUri) = mediaRepo.createVideoMediaStoreOptions()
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
                        runCatching { shutterSound.play(MediaActionSound.STOP_VIDEO_RECORDING) }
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
        activeRecording?.stop()
        activeRecording = null
        captureExecutor.shutdown()
        runCatching { shutterSound.release() }
    }

    private fun mapFlashMode(flashMode: FlashMode): Int =
        when (flashMode) {
            FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
            FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        }
}
