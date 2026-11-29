package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.camera.CameraController
import com.example.media.MediaStoreRepository
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CameraUiState
import com.example.model.CapturedMedia
import com.example.model.ColorGradingConfig
import com.example.model.DrawerSection
import com.example.model.FlashMode
import com.example.model.FocusLockState
import com.example.model.FocusPointUi
import com.example.model.PhotoFilter
import com.example.model.PortraitBlurStyle
import com.example.model.PortraitLighting
import com.example.model.TimerDuration
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import com.example.sensor.HorizonLevelObserver
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val mediaRepo = MediaStoreRepository(application)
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
    private var smoothZoomJob: Job? = null
    private var dragSmoothJob: Job? = null
    private var dragZoomTarget: Float = 1f

    init {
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
            mode = current.mode,
            flashMode = current.flashMode,
            videoResolution = current.videoResolution,
            stabilizationMode = current.stabilizationMode,
            onCapabilitiesChanged = { caps ->
                _uiState.update {
                    it.copy(
                        capabilities = caps,
                        cameraAvailable = caps.hasBackCamera || caps.hasFrontCamera,
                        exposureIndex =
                            it.exposureIndex.coerceIn(
                                caps.exposureMinIndex,
                                caps.exposureMaxIndex,
                            ),
                    )
                }
            },
            onZoomStateChanged = { ratio ->
                if (smoothZoomJob?.isActive != true && dragSmoothJob?.isActive != true) {
                    _uiState.update { it.copy(zoomRatio = ratio) }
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
        _uiState.update {
            it.copy(
                mode = mode,
                isFocusLocked = if (mode == CameraMode.PORTRAIT) it.isFocusLocked else false,
                focusLockState =
                    if (mode == CameraMode.PORTRAIT) it.focusLockState else FocusLockState.IDLE,
                drawerSection =
                    if (mode.isVideoMode && it.drawerSection == DrawerSection.FILTERS) {
                        DrawerSection.NONE
                    } else {
                        it.drawerSection
                    },
            )
        }
    }

    fun flipCamera() {
        val current = _uiState.value
        if (current.isRecording || current.countdownRemaining > 0) return
        if (!current.capabilities.hasFrontCamera || !current.capabilities.hasBackCamera) return
        focusHideJob?.cancel()
        smoothZoomJob?.cancel()
        dragSmoothJob?.cancel()
        dragZoomTarget = 1f
        cameraController.unlockFocus()
        _uiState.update {
            it.copy(
                isFrontCamera = !it.isFrontCamera,
                zoomRatio = 1f,
                exposureIndex = 0,
                focusPoint = null,
                portraitFocalPoint = FocusPointUi(0.5f, 0.43f, 0L),
                isFocusLocked = false,
                focusLockState = FocusLockState.IDLE,
                showExposureSlider = false,
            )
        }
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

    fun setTimerDuration(timer: TimerDuration) {
        if (_uiState.value.isRecording || _uiState.value.countdownRemaining > 0) return
        _uiState.update { it.copy(timerDuration = timer) }
    }

    fun setAspectRatio(ratio: AspectRatioOption) {
        _uiState.update { it.copy(aspectRatio = ratio) }
    }

    fun cycleTopFormatBadge() {
        val current = _uiState.value
        if (current.mode.isVideoMode) {
            _uiState.update { it.copy(videoResolution = it.videoResolution.next()) }
        } else if (current.mode == CameraMode.PHOTO || current.mode == CameraMode.PORTRAIT) {
            _uiState.update { it.copy(aspectRatio = it.aspectRatio.next()) }
        }
    }

    fun setVideoResolution(option: VideoResolutionOption) {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(videoResolution = option) }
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
                VideoStabilizationMode.HORIZON_LOCK -> "S26 $label Active"
            }
        )
    }

    fun setFilter(filter: PhotoFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun updateColorGrading(
        tone: Float = _uiState.value.colorGrading.tone,
        warmth: Float = _uiState.value.colorGrading.warmth,
        saturation: Float = _uiState.value.colorGrading.saturation,
        intensity: Float = _uiState.value.colorGrading.intensity,
    ) {
        _uiState.update {
            it.copy(
                colorGrading =
                    ColorGradingConfig(
                        tone = tone.coerceIn(-1f, 1f),
                        warmth = warmth.coerceIn(-1f, 1f),
                        saturation = saturation.coerceIn(-1f, 1f),
                        intensity = intensity.coerceIn(0f, 1f),
                    )
            )
        }
    }

    fun resetColorStyle() {
        _uiState.update {
            it.copy(
                activeFilter = PhotoFilter.ORIGINAL,
                colorGrading = ColorGradingConfig(),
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
        _uiState.update { it.copy(showGrid = !it.showGrid) }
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

    fun setZoomRatio(ratio: Float) {
        smoothZoomJob?.cancel()
        val caps = _uiState.value.capabilities
        dragZoomTarget = ratio.coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
        if (dragSmoothJob?.isActive == true) return
        dragSmoothJob =
            viewModelScope.launch {
                while (true) {
                    val current = _uiState.value.zoomRatio
                    val target = dragZoomTarget
                    val diff = target - current
                    if (kotlin.math.abs(diff) < 0.004f) {
                        cameraController.setZoomRatio(target)
                        _uiState.update { it.copy(zoomRatio = target) }
                        break
                    }
                    // Smooth exponential damping in octave space for silky, slow-settled lens tracking
                    val curOct = kotlin.math.ln(current.coerceAtLeast(0.1f)) / kotlin.math.ln(2f)
                    val tgtOct = kotlin.math.ln(target.coerceAtLeast(0.1f)) / kotlin.math.ln(2f)
                    val nextOct = curOct + (tgtOct - curOct) * 0.24f
                    val next = kotlin.math.exp(nextOct * kotlin.math.ln(2f))
                        .coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
                    cameraController.setZoomRatio(next)
                    _uiState.update { it.copy(zoomRatio = next) }
                    delay(10L)
                }
            }
    }

    fun animateZoomTo(targetRatio: Float) {
        dragSmoothJob?.cancel()
        val caps = _uiState.value.capabilities
        val clampedTarget = targetRatio.coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
        val start = _uiState.value.zoomRatio
        if (kotlin.math.abs(clampedTarget - start) < 0.015f) {
            cameraController.setZoomRatio(clampedTarget)
            _uiState.update { it.copy(zoomRatio = clampedTarget) }
            return
        }
        smoothZoomJob?.cancel()
        smoothZoomJob =
            viewModelScope.launch {
                val startOct = kotlin.math.ln(start.coerceAtLeast(0.1f)) / kotlin.math.ln(2f)
                val targetOct = kotlin.math.ln(clampedTarget.coerceAtLeast(0.1f)) / kotlin.math.ln(2f)
                val octaveSpan = kotlin.math.abs(targetOct - startOct)
                // Slow, cinematic optical zoom duration (560ms .. 840ms) proportional to focal distance
                val durationMs = (540f + octaveSpan * 120f).coerceIn(540f, 840f)
                val startNs = System.nanoTime()
                while (true) {
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
                    val progress = (elapsedMs / durationMs).coerceIn(0f, 1f)
                    // Smooth sine ease-in-out curve for gentle acceleration and landing
                    val eased = (0.5 * (1.0 - kotlin.math.cos(Math.PI * progress))).toFloat()
                    val nextOct = startOct + (targetOct - startOct) * eased
                    val next = kotlin.math.exp(nextOct * kotlin.math.ln(2f))
                        .coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
                    cameraController.setZoomRatio(next)
                    _uiState.update { it.copy(zoomRatio = next) }
                    if (progress >= 1f) break
                    delay(10L)
                }
                cameraController.setZoomRatio(clampedTarget)
                _uiState.update { it.copy(zoomRatio = clampedTarget) }
            }
    }

    fun setZoomDialExpanded(expanded: Boolean) {
        zoomDialCollapseJob?.cancel()
        _uiState.update { it.copy(isZoomDialExpanded = expanded) }
    }

    fun onZoomDragStart() {
        zoomDialCollapseJob?.cancel()
        _uiState.update { it.copy(isZoomDialExpanded = true) }
    }

    fun onZoomDragEnd() {
        zoomDialCollapseJob?.cancel()
        zoomDialCollapseJob =
            viewModelScope.launch {
                delay(1800L)
                _uiState.update { it.copy(isZoomDialExpanded = false) }
            }
    }

    fun onViewfinderTap(x: Float, y: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        val isPortrait = _uiState.value.mode == CameraMode.PORTRAIT
        triggerFocus(
            x = x,
            y = y,
            width = width,
            height = height,
            lockFocus = isPortrait,
        )
    }

    fun onViewfinderLongPress(x: Float, y: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        triggerFocus(
            x = x,
            y = y,
            width = width,
            height = height,
            lockFocus = true,
        )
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
                portraitFocalPoint = if (it.mode == CameraMode.PORTRAIT) point else it.portraitFocalPoint,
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

            cameraController.capturePhoto(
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
                                    mode = current.mode,
                                    portraitLighting = current.portraitLighting,
                                    portraitBlurStyle = current.portraitBlurStyle,
                                    portraitAperture = current.portraitAperture,
                                    focusNormX = current.portraitFocalPoint.normalizedX,
                                    focusNormY = current.portraitFocalPoint.normalizedY,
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
                            displayName = "Video_${System.currentTimeMillis()}.mp4",
                            timestampMs = System.currentTimeMillis(),
                            modeLabel = _uiState.value.mode.name,
                            durationMs = elapsed,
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
                    mode = CameraMode.PHOTO,
                    portraitLighting = current.portraitLighting,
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

    fun openGallery(initialIndex: Int = 0) {
        if (_uiState.value.isRecording) return
        _uiState.update {
            it.copy(
                isGalleryOpen = true,
                gallerySelectedIndex = initialIndex.coerceAtLeast(0),
            )
        }
    }

    fun closeGallery() {
        _uiState.update { it.copy(isGalleryOpen = false) }
    }

    fun deleteMedia(media: CapturedMedia) {
        viewModelScope.launch {
            val deleted = mediaRepo.deleteMedia(media.uri)
            if (deleted) {
                _uiState.update { state ->
                    val remaining = state.capturedItems.filterNot { it.uri == media.uri }
                    state.copy(
                        capturedItems = remaining,
                        isGalleryOpen = remaining.isNotEmpty() && state.isGalleryOpen,
                    )
                }
            }
        }
    }

    fun deleteMediaByUri(uri: Uri) {
        val found = _uiState.value.capturedItems.firstOrNull { it.uri == uri } ?: return
        deleteMedia(found)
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
