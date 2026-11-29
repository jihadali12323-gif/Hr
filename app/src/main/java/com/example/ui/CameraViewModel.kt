package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.camera.CameraController
import com.example.data.AppSettingsRepository
import com.example.media.MediaStoreRepository
import com.example.model.AppThemeOption
import com.example.model.AspectRatioOption
import com.example.model.CameraLensOption
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.CapturedMedia
import com.example.model.ColorGradingConfig
import com.example.model.DrawerSection
import com.example.model.FlashMode
import com.example.model.FocusLockState
import com.example.model.FocusPointUi
import com.example.model.GridStyle
import com.example.model.ManualControlsState
import com.example.model.PhotoFilter
import com.example.model.PhotoResolutionOption
import com.example.model.PortraitBlurStyle
import com.example.model.PortraitLighting
import com.example.model.SaveLocationOption
import com.example.model.TimerDuration
import com.example.model.VideoBitrateOption
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import com.example.model.WhiteBalanceMode
import com.example.sensor.HorizonLevelObserver
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val mediaRepo = MediaStoreRepository(application)
    private val settingsRepo = AppSettingsRepository(application)
    private val cameraController = CameraController(application, mediaRepo)
    private val horizonObserver = HorizonLevelObserver(application)

    private val _uiState =
        MutableStateFlow(
            CameraUiState(
                hasAccelerometer = horizonObserver.isAvailable,
            )
        )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var countdownJob: Job? = null
    private var focusHideJob: Job? = null
    private var recordingTickerJob: Job? = null
    private var bannerHideJob: Job? = null
    private var zoomDialCollapseJob: Job? = null

    init {
        viewModelScope.launch {
            val initial = settingsRepo.settingsFlow.first()
            _uiState.update { state ->
                state.copy(
                    appSettings = initial,
                    isFrontCamera = initial.defaultCameraFront,
                    gridStyle = initial.gridStyle,
                    stabilizationMode = initial.defaultStabilization,
                    videoResolution = initial.preferredVideoResolution,
                )
            }
            settingsRepo.settingsFlow.collect { latest ->
                _uiState.update { it.copy(appSettings = latest) }
            }
        }
        viewModelScope.launch {
            cameraController.zoomController.state.collect { zoomState ->
                _uiState.update { s ->
                    s.copy(
                        zoomRatio = zoomState.zoomRatio,
                        capabilities =
                            s.capabilities.copy(
                                minZoomRatio = zoomState.minZoomRatio,
                                maxZoomRatio = zoomState.maxZoomRatio,
                            ),
                    )
                }
            }
        }
        refreshMediaLibrary()
        if (horizonObserver.isAvailable) {
            viewModelScope.launch {
                horizonObserver.horizonFlow().collect { sample ->
                    _uiState.update {
                        it.copy(
                            rollDegrees = sample.cardinalRollDegrees,
                            continuousRollDegrees = sample.continuousRollDegrees,
                        )
                    }
                }
            }
        }
    }

    fun refreshMediaLibrary() {
        viewModelScope.launch {
            val items = mediaRepo.loadOwnedMedia()
            _uiState.update { state ->
                val merged =
                    (state.capturedItems + items)
                        .distinctBy { it.uri }
                        .sortedByDescending { it.timestampMs }
                state.copy(capturedItems = merged)
            }
        }
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        val current = _uiState.value
        cameraController.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            isFrontCamera = current.isFrontCamera,
            selectedLensId = current.selectedLensId,
            mode = current.mode,
            flashMode = current.flashMode,
            videoResolution = current.videoResolution,
            videoBitrate = current.videoBitrate,
            stabilizationMode = current.stabilizationMode,
            selectedPhotoResolution = current.selectedPhotoResolution,
            rawCaptureEnabled = current.rawCaptureEnabled,
            manualControls = current.manualControls,
            onCapabilitiesChanged = { caps ->
                _uiState.update { s ->
                    val validatedVideo =
                        if (s.videoResolution in caps.supportedVideoOptions) {
                            s.videoResolution
                        } else {
                            caps.supportedVideoOptions.firstOrNull {
                                it.resLabel == "1080P" && it.targetFps == 30
                            } ?: caps.supportedVideoOptions.firstOrNull() ?: VideoResolutionOption.FHD_30
                        }
                    val validatedPhotoRes =
                        s.selectedPhotoResolution?.takeIf { res ->
                            caps.supportedPhotoResolutions.any {
                                it.width == res.width && it.height == res.height
                            }
                        } ?: caps.supportedPhotoResolutions.firstOrNull()
                    val clampedManual =
                        s.manualControls.copy(
                            isoValue = s.manualControls.isoValue.coerceIn(caps.isoMin, caps.isoMax),
                            shutterSpeedNs =
                                s.manualControls.shutterSpeedNs.coerceIn(
                                    caps.exposureTimeMinNs,
                                    caps.exposureTimeMaxNs,
                                ),
                            focusDistanceDiopters =
                                s.manualControls.focusDistanceDiopters.coerceIn(
                                    0f,
                                    caps.minFocusDistanceDiopters.coerceAtLeast(0f),
                                ),
                            whiteBalance =
                                if (s.manualControls.whiteBalance in caps.supportedWhiteBalances) {
                                    s.manualControls.whiteBalance
                                } else {
                                    WhiteBalanceMode.AUTO
                                },
                        )
                    s.copy(
                        capabilities = caps,
                        cameraAvailable = caps.hasBackCamera || caps.hasFrontCamera,
                        videoResolution = validatedVideo,
                        selectedPhotoResolution = validatedPhotoRes,
                        selectedLensId = caps.activeCameraId.ifEmpty { s.selectedLensId },
                        rawCaptureEnabled = s.rawCaptureEnabled && caps.supportsRawCapture,
                        manualControls = clampedManual,
                        exposureIndex =
                            s.exposureIndex.coerceIn(
                                caps.exposureMinIndex,
                                caps.exposureMaxIndex,
                            ),
                    )
                }
            },
            onError = { message ->
                _uiState.update { it.copy(cameraAvailable = false) }
                showBanner(message)
            },
        )
    }

    fun selectMode(mode: CameraMode) {
        val current = _uiState.value
        if (current.isRecording || current.countdownRemaining > 0) return
        if (current.mode == mode) return
        if (current.isFocusLocked && mode != CameraMode.PORTRAIT) {
            cameraController.unlockFocus()
        }
        val nextVideoResolution =
            if (mode == CameraMode.SLO_MO && current.videoResolution.targetFps < 120) {
                current.capabilities.supportedVideoOptions.firstOrNull {
                    it == VideoResolutionOption.FHD_120
                } ?: current.capabilities.supportedVideoOptions.firstOrNull {
                    it.targetFps >= 120
                } ?: current.videoResolution
            } else {
                current.videoResolution
            }
        _uiState.update {
            it.copy(
                mode = mode,
                videoResolution = nextVideoResolution,
                isFocusLocked = if (mode == CameraMode.PORTRAIT) it.isFocusLocked else false,
                focusLockState =
                    if (mode == CameraMode.PORTRAIT) it.focusLockState else FocusLockState.IDLE,
            )
        }
    }

    fun flipCamera() {
        val current = _uiState.value
        if (current.isRecording || current.countdownRemaining > 0) return
        if (!current.capabilities.hasFrontCamera || !current.capabilities.hasBackCamera) return
        focusHideJob?.cancel()
        cameraController.zoomController.resetToDefault()
        cameraController.unlockFocus()
        _uiState.update {
            it.copy(
                isFrontCamera = !it.isFrontCamera,
                selectedLensId = null,
                selectedPhotoResolution = null,
                rawCaptureEnabled = false,
                zoomRatio = 1f,
                exposureIndex = 0,
                manualControls = ManualControlsState(),
                focusPoint = null,
                portraitFocalPoint = FocusPointUi(0.5f, 0.43f, 0L),
                isFocusLocked = false,
                focusLockState = FocusLockState.IDLE,
                showExposureSlider = false,
            )
        }
    }

    fun selectLens(lens: CameraLensOption) {
        val current = _uiState.value
        if (current.isRecording || current.countdownRemaining > 0) return
        if (current.selectedLensId == lens.cameraId) return
        cameraController.zoomController.resetToDefault()
        _uiState.update {
            it.copy(
                selectedLensId = lens.cameraId,
                isFrontCamera = lens.isFront,
                zoomRatio = 1f,
                selectedPhotoResolution = null,
                manualControls = ManualControlsState(),
            )
        }
        showBanner("${lens.label} (${String.format(Locale.US, "%.1fmm", lens.focalLengthMm)})")
    }

    fun cycleFlash() {
        val next = _uiState.value.flashMode.next()
        setFlashMode(next)
    }

    fun setFlashMode(flashMode: FlashMode) {
        cameraController.setFlashMode(flashMode)
        if (_uiState.value.isRecording && !_uiState.value.isFrontCamera) {
            cameraController.setTorchEnabled(flashMode == FlashMode.ON)
        }
        _uiState.update { it.copy(flashMode = flashMode) }
    }

    fun cycleTimer() {
        val current = _uiState.value
        if (current.isRecording || current.countdownRemaining > 0) return
        _uiState.update { it.copy(timerDuration = it.timerDuration.next()) }
    }

    fun setAspectRatio(ratio: AspectRatioOption) {
        _uiState.update { it.copy(aspectRatio = ratio) }
    }

    fun cycleTopFormatBadge() {
        val current = _uiState.value
        if (current.mode.isVideoMode) {
            val supported = current.capabilities.supportedVideoOptions
            if (supported.isEmpty()) return
            val idx = supported.indexOf(current.videoResolution)
            val next = supported[(idx + 1) % supported.size]
            setVideoResolution(next)
        } else if (current.mode == CameraMode.PHOTO || current.mode == CameraMode.PORTRAIT) {
            _uiState.update { it.copy(aspectRatio = it.aspectRatio.next()) }
        }
    }

    fun setVideoResolution(option: VideoResolutionOption) {
        val current = _uiState.value
        if (current.isRecording) return
        if (option !in current.capabilities.supportedVideoOptions) return
        _uiState.update { it.copy(videoResolution = option) }
    }

    fun setVideoBitrate(bitrate: VideoBitrateOption) {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(videoBitrate = bitrate) }
        showBanner("Bitrate: ${bitrate.label}")
    }

    fun cycleStabilizationMode() {
        if (_uiState.value.isRecording) return
        val next = _uiState.value.stabilizationMode.next()
        setStabilizationMode(next)
    }

    fun setStabilizationMode(mode: VideoStabilizationMode) {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(stabilizationMode = mode) }
        val label = getApplication<Application>().getString(mode.labelRes)
        showBanner(
            when (mode) {
                VideoStabilizationMode.OFF -> "Stabilization $label"
                VideoStabilizationMode.STEADY -> "$label Video On"
                VideoStabilizationMode.HORIZON_LOCK -> "$label Active"
            }
        )
    }

    // Pro Manual Controls (Camera2 Interop)
    fun setManualIso(iso: Int) {
        val caps = _uiState.value.capabilities
        if (!caps.supportsManualSensor) return
        val clamped = iso.coerceIn(caps.isoMin, caps.isoMax)
        val updated = _uiState.value.manualControls.copy(isIsoAuto = false, isoValue = clamped)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.applyManualControls(updated)
    }

    fun resetIsoAuto() {
        val updated = _uiState.value.manualControls.copy(isIsoAuto = true)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.applyManualControls(updated)
    }

    fun setManualShutter(shutterNs: Long) {
        val caps = _uiState.value.capabilities
        if (!caps.supportsManualSensor) return
        val clamped = shutterNs.coerceIn(caps.exposureTimeMinNs, caps.exposureTimeMaxNs)
        val updated =
            _uiState.value.manualControls.copy(isShutterAuto = false, shutterSpeedNs = clamped)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.applyManualControls(updated)
    }

    fun resetShutterAuto() {
        val updated = _uiState.value.manualControls.copy(isShutterAuto = true)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.applyManualControls(updated)
    }

    fun setManualFocus(diopters: Float) {
        val caps = _uiState.value.capabilities
        if (caps.minFocusDistanceDiopters <= 0f) return
        val clamped = diopters.coerceIn(0f, caps.minFocusDistanceDiopters)
        val updated =
            _uiState.value.manualControls.copy(
                isManualFocus = true,
                focusDistanceDiopters = clamped,
            )
        _uiState.update {
            it.copy(
                manualControls = updated,
                isFocusLocked = false,
                focusLockState = FocusLockState.IDLE,
            )
        }
        cameraController.applyManualControls(updated)
    }

    fun resetAutoFocus() {
        val updated = _uiState.value.manualControls.copy(isManualFocus = false)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.applyManualControls(updated)
    }

    fun setWhiteBalance(mode: WhiteBalanceMode) {
        if (mode !in _uiState.value.capabilities.supportedWhiteBalances) return
        val updated = _uiState.value.manualControls.copy(whiteBalance = mode)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.applyManualControls(updated)
    }

    fun resetAllManualControls() {
        val reset = ManualControlsState()
        _uiState.update { it.copy(manualControls = reset, exposureIndex = 0) }
        cameraController.setExposureIndex(0)
        cameraController.applyManualControls(reset)
    }

    fun selectPhotoResolution(option: PhotoResolutionOption) {
        if (_uiState.value.isRecording || _uiState.value.isCapturing) return
        _uiState.update { it.copy(selectedPhotoResolution = option) }
        showBanner(option.label)
    }

    fun toggleRawCapture() {
        val current = _uiState.value
        if (!current.capabilities.supportsRawCapture || current.isCapturing) return
        val next = !current.rawCaptureEnabled
        _uiState.update { it.copy(rawCaptureEnabled = next) }
        showBanner(if (next) "RAW DNG Capture On" else "JPEG Capture Mode")
    }

    // Filters & Color Grading
    fun setFilter(filter: PhotoFilter) {
        _uiState.update {
            it.copy(
                activeFilter = filter,
                isFilterEnabled = true,
            )
        }
    }

    fun setFilterEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isFilterEnabled = enabled) }
    }

    fun updateColorGrading(
        tone: Float = _uiState.value.colorGrading.tone,
        warmth: Float = _uiState.value.colorGrading.warmth,
        saturation: Float = _uiState.value.colorGrading.saturation,
        intensity: Float = _uiState.value.colorGrading.intensity,
    ) {
        _uiState.update {
            it.copy(
                isFilterEnabled = true,
                colorGrading =
                    ColorGradingConfig(
                        tone = tone.coerceIn(-1f, 1f),
                        warmth = warmth.coerceIn(-1f, 1f),
                        saturation = saturation.coerceIn(-1f, 1f),
                        intensity = intensity.coerceIn(0f, 1f),
                    ),
            )
        }
    }

    fun resetColorStyle() {
        _uiState.update {
            it.copy(
                activeFilter = PhotoFilter.ORIGINAL,
                colorGrading = ColorGradingConfig(),
                isFilterEnabled = true,
            )
        }
    }

    fun setPortraitLighting(lighting: PortraitLighting) {
        _uiState.update { it.copy(portraitLighting = lighting) }
    }

    fun setPortraitBlurStyle(style: PortraitBlurStyle) {
        _uiState.update { it.copy(portraitBlurStyle = style) }
    }

    fun setPortraitAperture(aperture: Float) {
        _uiState.update { it.copy(portraitAperture = aperture.coerceIn(1.4f, 16f)) }
    }

    fun togglePortraitDepthSlider() {
        _uiState.update { it.copy(showPortraitDepthSlider = !it.showPortraitDepthSlider) }
    }

    fun toggleGrid() {
        val next =
            if (_uiState.value.gridStyle == GridStyle.OFF) {
                if (_uiState.value.appSettings.gridStyle != GridStyle.OFF) {
                    _uiState.value.appSettings.gridStyle
                } else {
                    GridStyle.RULE_OF_THIRDS
                }
            } else {
                GridStyle.OFF
            }
        _uiState.update { it.copy(gridStyle = next) }
    }

    fun toggleLevel() {
        _uiState.update { it.copy(showLevel = !it.showLevel) }
    }

    fun toggleDrawer(section: DrawerSection) {
        _uiState.update { state ->
            val next = if (state.drawerSection == section) DrawerSection.NONE else section
            state.copy(drawerSection = next)
        }
    }

    fun closeDrawer() {
        _uiState.update { it.copy(drawerSection = DrawerSection.NONE) }
    }

    // State-based Zoom Controls (CameraX ZoomState + Smooth Animation Interactor)
    fun setZoomRatio(ratio: Float) {
        cameraController.zoomController.setZoomRatioImmediate(ratio)
    }

    fun dragZoomBy(dragPx: Float): Float =
        cameraController.zoomController.dragByOctaveDelta(dragPx)

    fun animateZoomTo(targetRatio: Float) {
        cameraController.zoomController.animateZoomTo(viewModelScope, targetRatio)
    }

    fun setZoomDialExpanded(expanded: Boolean) {
        zoomDialCollapseJob?.cancel()
        _uiState.update { it.copy(isZoomDialExpanded = expanded) }
    }

    fun onZoomDragStart() {
        zoomDialCollapseJob?.cancel()
        cameraController.zoomController.beginInteraction()
        _uiState.update { it.copy(isZoomDialExpanded = true) }
    }

    fun onZoomDragEnd() {
        cameraController.zoomController.endInteraction()
        zoomDialCollapseJob?.cancel()
        zoomDialCollapseJob =
            viewModelScope.launch {
                delay(1800L)
                _uiState.update { it.copy(isZoomDialExpanded = false) }
            }
    }

    // Tap to focus / AE/AF lock
    fun onViewfinderTap(x: Float, y: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        if (_uiState.value.manualControls.isManualFocus) return
        val isPortrait = _uiState.value.mode == CameraMode.PORTRAIT
        triggerFocus(x, y, width, height, lockFocus = isPortrait)
    }

    fun onViewfinderLongPress(x: Float, y: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        if (_uiState.value.manualControls.isManualFocus) return
        triggerFocus(x, y, width, height, lockFocus = true)
    }

    private fun triggerFocus(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        lockFocus: Boolean,
    ) {
        val normX = (x / width).coerceIn(0.08f, 0.92f)
        val normY = (y / height).coerceIn(0.08f, 0.92f)
        val focusId = System.currentTimeMillis()
        val point = FocusPointUi(normX, normY, focusId)

        focusHideJob?.cancel()
        zoomDialCollapseJob?.cancel()

        _uiState.update {
            it.copy(
                focusPoint = point,
                portraitFocalPoint =
                    if (it.mode == CameraMode.PORTRAIT) point else it.portraitFocalPoint,
                isFocusLocked = lockFocus,
                focusLockState = FocusLockState.FOCUSING,
                showExposureSlider = false,
                drawerSection = DrawerSection.NONE,
                isZoomDialExpanded = false,
            )
        }

        cameraController.focusAt(x, y, lockFocus = lockFocus) { _ ->
            _uiState.update { current ->
                if (current.focusPoint?.id == focusId) {
                    current.copy(
                        focusLockState =
                            if (lockFocus) FocusLockState.LOCKED else FocusLockState.IDLE
                    )
                } else {
                    current
                }
            }
        }

        if (!lockFocus) {
            scheduleFocusHide()
        }
    }

    fun unlockFocus() {
        focusHideJob?.cancel()
        cameraController.unlockFocus()
        _uiState.update {
            it.copy(
                isFocusLocked = false,
                focusLockState = FocusLockState.IDLE,
                focusPoint = null,
                showExposureSlider = false,
            )
        }
    }

    fun setExposureIndex(index: Int) {
        val caps = _uiState.value.capabilities
        val clamped = index.coerceIn(caps.exposureMinIndex, caps.exposureMaxIndex)
        cameraController.setExposureIndex(clamped)
        _uiState.update { it.copy(exposureIndex = clamped, showExposureSlider = true) }
        if (_uiState.value.focusPoint != null && !_uiState.value.isFocusLocked) {
            scheduleFocusHide()
        }
    }

    private fun scheduleFocusHide() {
        focusHideJob?.cancel()
        focusHideJob =
            viewModelScope.launch {
                delay(4200L)
                _uiState.update { state ->
                    if (state.isFocusLocked) state
                    else state.copy(focusPoint = null, showExposureSlider = false)
                }
            }
    }

    // Shutter & Recording
    fun onShutterPressed(hasAudioPermission: Boolean) {
        val state = _uiState.value
        if (state.countdownRemaining > 0) {
            cancelCountdown()
            return
        }

        if (state.mode.isVideoMode) {
            toggleVideoRecording(hasAudioPermission)
            return
        }

        val timerSec = state.timerDuration.seconds
        if (timerSec > 0) {
            startCountdownCapture(timerSec)
        } else {
            capturePhotoNow()
        }
    }

    private fun startCountdownCapture(seconds: Int) {
        countdownJob?.cancel()
        countdownJob =
            viewModelScope.launch {
                for (remaining in seconds downTo 1) {
                    _uiState.update { it.copy(countdownRemaining = remaining) }
                    if (_uiState.value.appSettings.timerSoundEnabled) {
                        cameraController.playTimerBeep()
                    }
                    delay(1000L)
                }
                _uiState.update { it.copy(countdownRemaining = 0) }
                capturePhotoNow()
            }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _uiState.update { it.copy(countdownRemaining = 0) }
    }

    private fun capturePhotoNow() {
        val state = _uiState.value
        if (state.isCapturing) return

        val shouldScreenFlash = state.isFrontCamera && state.flashMode == FlashMode.ON
        viewModelScope.launch {
            if (shouldScreenFlash) {
                _uiState.update { it.copy(screenFlashActive = true) }
                delay(180L)
            }

            _uiState.update {
                it.copy(
                    isCapturing = true,
                    shutterFlashTick = System.currentTimeMillis(),
                )
            }

            val currentSnapshot = _uiState.value
            val isoTag =
                if (!currentSnapshot.manualControls.isIsoAuto) {
                    "ISO ${currentSnapshot.manualControls.isoValue}"
                } else null
            val shutterTag =
                if (!currentSnapshot.manualControls.isShutterAuto) {
                    formatShutterLabel(currentSnapshot.manualControls.shutterSpeedNs)
                } else null

            cameraController.capturePhoto(
                playShutterSound = currentSnapshot.appSettings.shutterSoundEnabled,
                saveLocation = currentSnapshot.appSettings.saveLocation,
                onImageProxy = { proxy ->
                    viewModelScope.launch {
                        try {
                            val current = _uiState.value
                            val result =
                                mediaRepo.saveCapturedPhoto(
                                    imageProxy = proxy,
                                    isFrontCamera = current.isFrontCamera,
                                    aspectRatio = current.effectiveAspectRatio,
                                    filter = current.activeFilter,
                                    colorGrading = current.colorGrading,
                                    isFilterEnabled = current.isFilterEnabled,
                                    mode = current.mode,
                                    portraitLighting = current.portraitLighting,
                                    portraitBlurStyle = current.portraitBlurStyle,
                                    portraitAperture = current.portraitAperture,
                                    focusNormX = current.portraitFocalPoint.normalizedX,
                                    focusNormY = current.portraitFocalPoint.normalizedY,
                                    jpegQuality = current.appSettings.photoQualityPercent,
                                    saveLocation = current.appSettings.saveLocation,
                                    isoLabel = isoTag,
                                    shutterLabel = shutterTag,
                                )
                            result
                                .onSuccess { captured ->
                                    _uiState.update { s ->
                                        s.copy(
                                            isCapturing = false,
                                            screenFlashActive = false,
                                            capturedItems = listOf(captured) + s.capturedItems,
                                        )
                                    }
                                    showBanner(
                                        getApplication<Application>()
                                            .getString(R.string.status_saved_photo)
                                    )
                                }
                                .onFailure { err ->
                                    _uiState.update { s ->
                                        s.copy(isCapturing = false, screenFlashActive = false)
                                    }
                                    showBanner(
                                        err.localizedMessage
                                            ?: getApplication<Application>()
                                                .getString(R.string.status_capture_failed)
                                    )
                                }
                        } finally {
                            proxy.close()
                        }
                    }
                },
                onRawSaved = { uri, fileName ->
                    viewModelScope.launch {
                        _uiState.update { s ->
                            s.copy(isCapturing = false, screenFlashActive = false)
                        }
                        if (uri != null) {
                            val item =
                                CapturedMedia(
                                    uri = uri,
                                    isVideo = false,
                                    displayName = fileName,
                                    timestampMs = System.currentTimeMillis(),
                                    modeLabel = "RAW",
                                    relativePath = currentSnapshot.appSettings.saveLocation.imageRelativePath,
                                    isoLabel = isoTag,
                                    shutterLabel = shutterTag,
                                )
                            _uiState.update { s ->
                                s.copy(capturedItems = listOf(item) + s.capturedItems)
                            }
                            refreshMediaLibrary()
                            showBanner(
                                getApplication<Application>().getString(R.string.status_saved_raw)
                            )
                        }
                    }
                },
                onError = { errMsg ->
                    _uiState.update {
                        it.copy(isCapturing = false, screenFlashActive = false)
                    }
                    showBanner(errMsg)
                },
            )
        }
    }

    private fun toggleVideoRecording(hasAudioPermission: Boolean) {
        val state = _uiState.value
        if (state.isRecording) {
            cameraController.stopRecording()
            recordingTickerJob?.cancel()
            _uiState.update { it.copy(isRecording = false, isRecordingPaused = false) }
            return
        }

        if (!state.capabilities.supportsVideoRecording) {
            showBanner(
                getApplication<Application>().getString(R.string.status_video_unsupported)
            )
            return
        }

        val torchOn = !state.isFrontCamera && state.flashMode == FlashMode.ON
        cameraController.startRecording(
            hasAudioPermission = hasAudioPermission,
            flashTorchEnabled = torchOn,
            playSound = state.appSettings.shutterSoundEnabled,
            saveLocation = state.appSettings.saveLocation,
            onStarted = {
                _uiState.update {
                    it.copy(
                        isRecording = true,
                        isRecordingPaused = false,
                        recordingElapsedMs = 0L,
                        drawerSection = DrawerSection.NONE,
                    )
                }
                startRecordingTicker()
            },
            onFinalized = { uri, error ->
                recordingTickerJob?.cancel()
                val elapsed = _uiState.value.recordingElapsedMs
                _uiState.update {
                    it.copy(
                        isRecording = false,
                        isRecordingPaused = false,
                        recordingElapsedMs = 0L,
                    )
                }
                if (uri != null) {
                    val item =
                        CapturedMedia(
                            uri = uri,
                            isVideo = true,
                            displayName = "VID_${System.currentTimeMillis()}.mp4",
                            timestampMs = System.currentTimeMillis(),
                            modeLabel =
                                "${_uiState.value.videoResolution.resLabel} ${_uiState.value.videoResolution.fpsLabel}fps",
                            durationMs = elapsed,
                            relativePath = _uiState.value.appSettings.saveLocation.videoRelativePath,
                        )
                    _uiState.update { s ->
                        s.copy(capturedItems = listOf(item) + s.capturedItems)
                    }
                    showBanner(
                        getApplication<Application>().getString(R.string.status_saved_video)
                    )
                    refreshMediaLibrary()
                } else if (error != null) {
                    showBanner(error)
                }
            },
        )
    }

    fun togglePauseRecording() {
        val state = _uiState.value
        if (!state.isRecording) return
        if (state.isRecordingPaused) {
            cameraController.resumeRecording()
            _uiState.update { it.copy(isRecordingPaused = false) }
        } else {
            if (cameraController.togglePauseRecording()) {
                _uiState.update { it.copy(isRecordingPaused = true) }
            }
        }
    }

    fun captureVideoSnapshot() {
        if (!_uiState.value.isRecording) return
        val bitmap = cameraController.capturePreviewBitmap() ?: return
        viewModelScope.launch {
            val current = _uiState.value
            _uiState.update { it.copy(shutterFlashTick = System.currentTimeMillis()) }
            mediaRepo
                .saveBitmapPhoto(
                    bitmap = bitmap,
                    filter = current.activeFilter,
                    colorGrading = current.colorGrading,
                    isFilterEnabled = current.isFilterEnabled,
                    mode = CameraMode.PHOTO,
                    portraitLighting = current.portraitLighting,
                    jpegQuality = current.appSettings.photoQualityPercent,
                    saveLocation = current.appSettings.saveLocation,
                )
                .onSuccess { captured ->
                    _uiState.update { s ->
                        s.copy(capturedItems = listOf(captured) + s.capturedItems)
                    }
                    showBanner(
                        getApplication<Application>().getString(R.string.status_saved_photo)
                    )
                }
        }
    }

    private fun startRecordingTicker() {
        recordingTickerJob?.cancel()
        recordingTickerJob =
            viewModelScope.launch {
                while (true) {
                    delay(200L)
                    if (!_uiState.value.isRecordingPaused) {
                        _uiState.update {
                            it.copy(recordingElapsedMs = it.recordingElapsedMs + 200L)
                        }
                    }
                }
            }
    }

    // Gallery Navigation & Operations
    fun openGallery(initialIndex: Int? = 0) {
        if (_uiState.value.isRecording) return
        refreshMediaLibrary()
        _uiState.update {
            it.copy(
                isGalleryOpen = true,
                gallerySelectedIndex = initialIndex,
                drawerSection = DrawerSection.NONE,
            )
        }
    }

    fun openGalleryGrid() {
        _uiState.update { it.copy(gallerySelectedIndex = null) }
    }

    fun openGalleryViewer(index: Int) {
        _uiState.update { it.copy(gallerySelectedIndex = index.coerceAtLeast(0)) }
    }

    fun closeGallery() {
        _uiState.update { it.copy(isGalleryOpen = false, gallerySelectedIndex = null) }
    }

    suspend fun loadExifDetails(media: CapturedMedia): CapturedMedia =
        mediaRepo.loadExifDetails(media)

    fun saveCopyToStorage(media: CapturedMedia) {
        viewModelScope.launch {
            mediaRepo
                .saveCopyToStorage(media)
                .onSuccess {
                    refreshMediaLibrary()
                    showBanner(
                        getApplication<Application>().getString(R.string.gallery_copy_saved)
                    )
                }
                .onFailure {
                    showBanner(
                        getApplication<Application>().getString(R.string.gallery_copy_failed)
                    )
                }
        }
    }

    fun deleteMedia(media: CapturedMedia) {
        viewModelScope.launch {
            val deleted = mediaRepo.deleteMedia(media.uri)
            if (deleted) {
                _uiState.update { state ->
                    val remaining = state.capturedItems.filterNot { it.uri == media.uri }
                    val nextIdx =
                        when {
                            remaining.isEmpty() -> null
                            state.gallerySelectedIndex == null -> null
                            else -> state.gallerySelectedIndex.coerceIn(0, remaining.lastIndex)
                        }
                    state.copy(
                        capturedItems = remaining,
                        gallerySelectedIndex = nextIdx,
                    )
                }
            }
        }
    }

    // Settings Screen Navigation & Persistence
    fun openSettings() {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(isSettingsOpen = true, drawerSection = DrawerSection.NONE) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false) }
    }

    fun updatePhotoQuality(percent: Int) {
        viewModelScope.launch { settingsRepo.setPhotoQuality(percent) }
    }

    fun updatePreferredVideoResolution(option: VideoResolutionOption) {
        if (option !in _uiState.value.capabilities.supportedVideoOptions) return
        _uiState.update { it.copy(videoResolution = option) }
        viewModelScope.launch { settingsRepo.setPreferredVideoResolution(option) }
    }

    fun updateGridStyle(style: GridStyle) {
        _uiState.update { it.copy(gridStyle = style) }
        viewModelScope.launch { settingsRepo.setGridStyle(style) }
    }

    fun updateDefaultCameraFront(front: Boolean) {
        viewModelScope.launch { settingsRepo.setDefaultCameraFront(front) }
    }

    fun updateDefaultStabilization(mode: VideoStabilizationMode) {
        _uiState.update { it.copy(stabilizationMode = mode) }
        viewModelScope.launch { settingsRepo.setDefaultStabilization(mode) }
    }

    fun updateSaveLocation(location: SaveLocationOption) {
        viewModelScope.launch { settingsRepo.setSaveLocation(location) }
    }

    fun updateShutterSound(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setShutterSoundEnabled(enabled) }
    }

    fun updateTimerSound(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setTimerSoundEnabled(enabled) }
    }

    fun updateAppTheme(theme: AppThemeOption) {
        viewModelScope.launch { settingsRepo.setAppTheme(theme) }
    }

    private fun showBanner(message: String) {
        bannerHideJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerHideJob =
            viewModelScope.launch {
                delay(2200L)
                _uiState.update { it.copy(statusBanner = null) }
            }
    }

    override fun onCleared() {
        super.onCleared()
        cameraController.release()
    }
}

fun formatShutterLabel(ns: Long): String {
    if (ns >= 1_000_000_000L) {
        return String.format(Locale.US, "%.1fs", ns / 1_000_000_000f)
    }
    val denom = (1_000_000_000.0 / ns.coerceAtLeast(1L)).roundToInt().coerceAtLeast(1)
    return "1/${denom}s"
}
