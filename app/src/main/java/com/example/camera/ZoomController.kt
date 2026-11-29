package com.example.camera

import android.content.Context
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.ZoomState
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ZoomControllerState(
    val zoomRatio: Float = 1f,
    val linearZoom: Float = 0f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 8f,
    val isAnimating: Boolean = false,
    val isInteracting: Boolean = false,
)

/**
 * State-based zoom controller backed by CameraX [ZoomState] and a smooth frame-paced
 * [ZoomAnimationInteractor]. Coalesces in-flight CameraControl futures so rapid drags,
 * pinches, and preset transitions remain fluid and lag-free without binder queue congestion.
 */
class ZoomController(context: Context) {

    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private val _state = MutableStateFlow(ZoomControllerState())
    val state: StateFlow<ZoomControllerState> = _state.asStateFlow()

    private var activeCamera: Camera? = null
    private var observedCameraInfo: CameraInfo? = null
    private var zoomObserver: Observer<ZoomState>? = null

    private var inFlightZoomFuture = false
    private var pendingZoomRatio: Float? = null

    private var animationJob: Job? = null
    private var lastTouchSyncTimeMs = 0L

    fun attachCamera(camera: Camera, lifecycleOwner: LifecycleOwner) {
        detachObserver()
        activeCamera = camera
        inFlightZoomFuture = false
        pendingZoomRatio = null

        val info = camera.cameraInfo
        val initial = info.zoomState.value
        if (initial != null) {
            _state.update {
                it.copy(
                    zoomRatio = initial.zoomRatio,
                    linearZoom = initial.linearZoom,
                    minZoomRatio = initial.minZoomRatio,
                    maxZoomRatio = initial.maxZoomRatio,
                )
            }
        }

        val observer =
            Observer<ZoomState> { zs ->
                val now = System.currentTimeMillis()
                val shouldAcceptHardwareRatio =
                    !_state.value.isAnimating &&
                        !_state.value.isInteracting &&
                        (now - lastTouchSyncTimeMs > 180L)
                _state.update { current ->
                    current.copy(
                        zoomRatio = if (shouldAcceptHardwareRatio) zs.zoomRatio else current.zoomRatio,
                        linearZoom =
                            if (shouldAcceptHardwareRatio) zs.linearZoom else current.linearZoom,
                        minZoomRatio = zs.minZoomRatio,
                        maxZoomRatio = zs.maxZoomRatio,
                    )
                }
            }
        observedCameraInfo = info
        zoomObserver = observer
        info.zoomState.observe(lifecycleOwner, observer)
    }

    fun detach() {
        animationJob?.cancel()
        animationJob = null
        detachObserver()
        activeCamera = null
        inFlightZoomFuture = false
        pendingZoomRatio = null
    }

    private fun detachObserver() {
        val info = observedCameraInfo
        val obs = zoomObserver
        if (info != null && obs != null) {
            info.zoomState.removeObserver(obs)
        }
        observedCameraInfo = null
        zoomObserver = null
    }

    fun resetToDefault() {
        animationJob?.cancel()
        animationJob = null
        val minZ = _state.value.minZoomRatio
        val maxZ = _state.value.maxZoomRatio
        val defaultZoom = 1f.coerceIn(minZ, maxZ)
        _state.update {
            it.copy(
                zoomRatio = defaultZoom,
                linearZoom = ratioToLinearApprox(defaultZoom, minZ, maxZ),
                isAnimating = false,
                isInteracting = false,
            )
        }
    }

    fun beginInteraction() {
        animationJob?.cancel()
        animationJob = null
        _state.update { it.copy(isAnimating = false, isInteracting = true) }
    }

    fun endInteraction() {
        lastTouchSyncTimeMs = System.currentTimeMillis()
        _state.update { it.copy(isInteracting = false) }
    }

    /**
     * Applies an immediate zoom ratio change (used by sliders and pinch-to-zoom).
     * Cancels preset animations and dispatches directly with future coalescing for zero finger lag.
     */
    fun setZoomRatioImmediate(ratio: Float) {
        animationJob?.cancel()
        animationJob = null
        lastTouchSyncTimeMs = System.currentTimeMillis()
        val snap = _state.value
        val minZ = snap.minZoomRatio.coerceAtLeast(0.5f)
        val maxZ = snap.maxZoomRatio.coerceAtLeast(minZ)
        val clamped = ratio.coerceIn(minZ, maxZ)
        _state.update {
            it.copy(
                zoomRatio = clamped,
                linearZoom = ratioToLinearApprox(clamped, minZ, maxZ),
                isAnimating = false,
            )
        }
        dispatchZoomToCamera(clamped)
    }

    /**
     * Applies an incremental horizontal drag delta in perceptual logarithmic octave space
     * relative to the authoritative current zoom state so sliding tracks the finger 1:1.
     */
    fun dragByOctaveDelta(dragPx: Float, pixelsPerOctave: Float = 215f): Float {
        val snap = _state.value
        val minZ = snap.minZoomRatio.coerceAtLeast(0.5f)
        val maxZ = snap.maxZoomRatio.coerceAtLeast(minZ + 0.1f)
        val curOct = ln(snap.zoomRatio.coerceAtLeast(0.1f)) / ln(2f)
        val minOct = ln(minZ) / ln(2f)
        val maxOct = ln(maxZ) / ln(2f)
        val octaveDelta = -dragPx / pixelsPerOctave
        val nextOct = (curOct + octaveDelta).coerceIn(minOct, maxOct)
        val nextZoom = exp(nextOct * ln(2f)).coerceIn(minZ, maxZ)
        setZoomRatioImmediate(nextZoom)
        return nextOct
    }

    /**
     * Smooth Animation Interactor for discrete zoom transitions (preset pills like 0.5x/1x/2x/5x).
     * Runs in logarithmic octave space with cosine ease-in-out (~210-340ms) for snappy fluidity.
     */
    fun animateZoomTo(scope: CoroutineScope, targetRatio: Float) {
        val snap = _state.value
        val minZ = snap.minZoomRatio.coerceAtLeast(0.5f)
        val maxZ = snap.maxZoomRatio.coerceAtLeast(minZ)
        val clampedTarget = targetRatio.coerceIn(minZ, maxZ)
        val start = snap.zoomRatio

        animationJob?.cancel()
        if (abs(clampedTarget - start) < 0.01f) {
            setZoomRatioImmediate(clampedTarget)
            return
        }

        animationJob =
            scope.launch {
                val startOct = ln(start.coerceAtLeast(0.1f)) / ln(2f)
                val targetOct = ln(clampedTarget.coerceAtLeast(0.1f)) / ln(2f)
                val octaveSpan = abs(targetOct - startOct)
                val durationMs = (210f + octaveSpan * 70f).coerceIn(210f, 340f)
                val startNs = System.nanoTime()

                _state.update { it.copy(isAnimating = true, isInteracting = false) }
                try {
                    while (true) {
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
                        val progress = (elapsedMs / durationMs).coerceIn(0f, 1f)
                        val eased = (0.5 * (1.0 - cos(Math.PI * progress))).toFloat()
                        val nextOct = startOct + (targetOct - startOct) * eased
                        val nextZoom = exp(nextOct * ln(2f)).coerceIn(minZ, maxZ)

                        lastTouchSyncTimeMs = System.currentTimeMillis()
                        _state.update {
                            it.copy(
                                zoomRatio = nextZoom,
                                linearZoom = ratioToLinearApprox(nextZoom, minZ, maxZ),
                            )
                        }
                        dispatchZoomToCamera(nextZoom)
                        if (progress >= 1f) break
                        delay(8L)
                    }
                    lastTouchSyncTimeMs = System.currentTimeMillis()
                    _state.update {
                        it.copy(
                            zoomRatio = clampedTarget,
                            linearZoom = ratioToLinearApprox(clampedTarget, minZ, maxZ),
                            isAnimating = false,
                        )
                    }
                    dispatchZoomToCamera(clampedTarget)
                } finally {
                    _state.update { it.copy(isAnimating = false) }
                }
            }
    }

    private fun dispatchZoomToCamera(ratio: Float) {
        val cam = activeCamera ?: return
        val clamped = ratio.coerceIn(_state.value.minZoomRatio, _state.value.maxZoomRatio)
        if (inFlightZoomFuture) {
            pendingZoomRatio = clamped
            return
        }
        sendZoomRatio(cam, clamped)
    }

    private fun sendZoomRatio(cam: Camera, ratio: Float) {
        inFlightZoomFuture = true
        pendingZoomRatio = null
        val future = cam.cameraControl.setZoomRatio(ratio)
        future.addListener(
            {
                inFlightZoomFuture = false
                val queued = pendingZoomRatio
                pendingZoomRatio = null
                if (queued != null && activeCamera === cam) {
                    sendZoomRatio(cam, queued)
                }
            },
            mainExecutor,
        )
    }

    private fun ratioToLinearApprox(ratio: Float, minZ: Float, maxZ: Float): Float {
        if (maxZ <= minZ) return 0f
        val num = (1f / ratio) - (1f / minZ)
        val den = (1f / maxZ) - (1f / minZ)
        return if (abs(den) < 1e-6f) 0f else (num / den).coerceIn(0f, 1f)
    }
}
