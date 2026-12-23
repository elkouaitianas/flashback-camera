package dev.rullino.camera

import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.camera2Interop
import dev.rullino.filmengine.FlashStyle
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import android.util.Rational
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.common.util.concurrent.ListenableFuture
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Back camera with two outputs (architecture B, D-001):
 * - Preview → [FilmViewfinderView] (film effect live);
 * - ImageCapture at full quality, without effect, developed later by the same shader.
 * Both share one [ViewPort], so they get the same sensor crop (same framing).
 */
class FilmCamera(private val context: Context) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null

    /**
     * A captured still: JPEG bytes as delivered, with the ViewPort crop and the upright rotation.
     * [flashFired] comes from the JPEG's EXIF (null when the tag is missing).
     */
    data class Still(
        val jpeg: ByteArray,
        val cropRect: Rect,
        val rotationDegrees: Int,
        val width: Int,
        val height: Int,
        val flashFired: Boolean?,
        /** How a flash shot was exposed (null without flash). */
        val flashExposure: FlashExposure? = null,
        /** Sharpening and noise reduction the camera reports for this photo (M-F011.3), when known. */
        val processing: String? = null,
    )

    /**
     * F-008b. [fixed]: true = fixed short exposure with the LED on (the camera darkens the
     * background itself); false = fallback, automatic exposure with the camera's flash and
     * exposure compensation, for the [reason] given.
     * [exposureNs]/[iso] are what the camera reported for the photo, when known.
     */
    class FlashExposure(
        val fixed: Boolean,
        val exposureNs: Long?,
        val iso: Int?,
        val reason: String? = null,
    )

    /** Flash control (F-004 / F-008). */
    enum class Flash { AUTO, ON, OFF }

    /**
     * M-F011.3: ask the camera for minimal sharpening and noise reduction (A/B test of the phone's
     * own processing). Applied when the camera is (re)bound: call [bind] again after a change.
     */
    var reducedProcessing: Boolean = false

    /** Current flash mode; set from the main thread. */
    var flash: Flash = Flash.AUTO
        set(value) {
            field = value
            imageCapture?.flashMode = value.toCameraX()
            notifyFlashChange()
        }

    /** AE reports that a still would need the flash (AUTO mode), from the preview's capture results. */
    @Volatile private var flashRequired = false

    /** Last automatic exposure of the preview (time ns, ISO): the ambient light measurement. */
    @Volatile private var ambient: Pair<Long, Int>? = null

    /** While a fixed-exposure flash shot is being prepared: receives every preview result. */
    @Volatile private var resultWatcher: ((TotalCaptureResult) -> Unit)? = null

    /** Result of the last still request, for checking what the camera really did. */
    @Volatile private var lastStillResult: TotalCaptureResult? = null

    /** Called on the main thread when [willFlash] may have changed. */
    var onFlashChange: ((Boolean) -> Unit)? = null
    private var lastWillFlash: Boolean? = null

    /** Whether the next shot will fire the flash, as far as the camera tells us. */
    val willFlash: Boolean get() = flash == Flash.ON || (flash == Flash.AUTO && flashRequired)

    private fun notifyFlashChange() {
        val now = willFlash
        if (now != lastWillFlash) {
            lastWillFlash = now
            onFlashChange?.invoke(now)
        }
    }

    private fun Flash.toCameraX() = when (this) {
        Flash.AUTO -> ImageCapture.FLASH_MODE_AUTO
        Flash.ON -> ImageCapture.FLASH_MODE_ON
        Flash.OFF -> ImageCapture.FLASH_MODE_OFF
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun watchAeState(builder: Preview.Builder) {
        Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                resultWatcher?.let { it(result); return }
                if (result.get(CaptureResult.CONTROL_AE_MODE) == CameraMetadata.CONTROL_AE_MODE_OFF) return
                val time = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
                if (time != null && iso != null) ambient = time to iso
                val state = result.get(CaptureResult.CONTROL_AE_STATE) ?: return
                val required = state == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED
                if (required != flashRequired) {
                    flashRequired = required
                    mainExecutor.execute { notifyFlashChange() }
                }
            }
        })
    }

    /**
     * The lightest sharpening and noise-reduction modes the back camera offers (OFF if listed,
     * else the next lightest), as request options. Empty when the camera lists none.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun minimalProcessing(provider: ProcessCameraProvider): Map<CaptureRequest.Key<Int>, Int> {
        val info = provider.availableCameraInfos.firstOrNull {
            Camera2CameraInfo.from(it).getCameraCharacteristic(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return emptyMap()
        val c2 = Camera2CameraInfo.from(info)
        val out = HashMap<CaptureRequest.Key<Int>, Int>()
        c2.getCameraCharacteristic(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)?.let { modes ->
            listOf(CameraMetadata.EDGE_MODE_OFF, CameraMetadata.EDGE_MODE_FAST).firstOrNull { it in modes }
                ?.let { out[CaptureRequest.EDGE_MODE] = it }
        }
        c2.getCameraCharacteristic(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)?.let { modes ->
            listOf(CameraMetadata.NOISE_REDUCTION_MODE_OFF, CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL, CameraMetadata.NOISE_REDUCTION_MODE_FAST)
                .firstOrNull { it in modes }?.let { out[CaptureRequest.NOISE_REDUCTION_MODE] = it }
        }
        return out
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun <T> applyOptions(extender: Camera2Interop.Extender<T>, options: Map<CaptureRequest.Key<Int>, Int>) {
        for ((key, value) in options) extender.setCaptureRequestOption(key, value)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun bind(owner: LifecycleOwner, view: FilmViewfinderView, onError: (Throwable) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                val processing = if (reducedProcessing) minimalProcessing(provider) else emptyMap()
                val ratio43 = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                val preview = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio43).build())
                    .also { watchAeState(it) }
                    .also { applyOptions(Camera2Interop.Extender(it), processing) }
                    .build()
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(98)
                    .setFlashMode(flash.toCameraX())
                    .also { applyOptions(Camera2Interop.Extender(it), processing) }
                    .camera2Interop {
                        setStillCaptureCallback({ it.run() }, object : CameraCaptureSession.CaptureCallback() {
                            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                                lastStillResult = result
                            }
                        })
                    }
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio43)
                            // ~12 MP: full quality without the memory cost of 50 MP modes.
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(4080, 3060),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                ),
                            )
                            .build(),
                    )
                    .build()
                val rotation = view.display?.rotation ?: Surface.ROTATION_0
                val viewPort = ViewPort.Builder(Rational(3, 4), rotation)
                    .setScaleType(ViewPort.FILL_CENTER)
                    .build()
                val group = UseCaseGroup.Builder()
                    .setViewPort(viewPort)
                    .addUseCase(preview)
                    .addUseCase(capture)
                    .build()
                view.attach(preview)
                provider.unbindAll()
                camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, group)
                imageCapture = capture
            } catch (t: Throwable) {
                onError(t)
            }
        }, mainExecutor)
    }

    /**
     * Shoots. Without flash, AE/AWB are locked first so the photo keeps the viewfinder's exposure
     * and colour. With flash (F-008b) the shot uses a fixed short exposure with the LED on, when
     * the camera supports manual exposure and confirms it; otherwise it falls back to the camera's
     * own flash with negative exposure compensation.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun capture(): Still {
        val cam = checkNotNull(camera) { "camera not ready" }
        val capture = checkNotNull(imageCapture) { "camera not ready" }
        val control = Camera2CameraControl.from(cam.cameraControl)
        if (!willFlash) {
            val lock = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
                .build()
            runCatching { control.addCaptureRequestOptions(lock).await() }
            try {
                return takeStill(capture)
            } finally {
                runCatching { control.clearCaptureRequestOptions().await() }
            }
        }
        val plan = fixedFlashPlan(cam)
        if (plan.exposureNs != null && plan.iso != null) {
            val fixed = tryFixedFlash(capture, control, plan.exposureNs, plan.iso)
            if (fixed != null) return fixed
            return compensatedFlash(cam, capture, control, "il telefono non ha confermato l'esposizione manuale")
        }
        return compensatedFlash(cam, capture, control, plan.reason)
    }

    private class FlashPlan(val exposureNs: Long?, val iso: Int?, val reason: String?)

    /**
     * Fixed exposure for a flash shot: [FLASH_EXPOSURE_NS], and the ISO that puts ambient light
     * [FlashStyle.AMBIENT_DROP_STOPS] below the preview's automatic exposure, capped at
     * [FLASH_MAX_ISO] (in the dark the LED, not the ISO, must light the subject).
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun fixedFlashPlan(cam: Camera): FlashPlan {
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        if (CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR !in caps) {
            return FlashPlan(null, null, "esposizione manuale non supportata")
        }
        if (info.getCameraCharacteristic(CameraCharacteristics.FLASH_INFO_AVAILABLE) != true) {
            return FlashPlan(null, null, "nessun flash")
        }
        val timeRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val isoRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val (ambientNs, ambientIso) = ambient ?: return FlashPlan(null, null, "luce ambiente non misurata")
        if (timeRange == null || isoRange == null) return FlashPlan(null, null, "limiti del sensore sconosciuti")
        val t = FLASH_EXPOSURE_NS.coerceIn(timeRange.lower, timeRange.upper)
        val ambientIsoAtT = ambientNs.toDouble() * ambientIso / t * 2.0.pow(-FlashStyle.AMBIENT_DROP_STOPS.toDouble())
        val iso = ambientIsoAtT.coerceAtMost(FLASH_MAX_ISO.toDouble()).roundToInt().coerceIn(isoRange.lower, isoRange.upper)
        return FlashPlan(t, iso, null)
    }

    /**
     * AE off at [exposureNs]/[iso], LED as torch, on preview and still alike (Camera2 options set
     * through CameraX apply to both). The still is taken only after the preview results show the
     * camera really applied them; null (nothing taken) otherwise.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private suspend fun tryFixedFlash(capture: ImageCapture, control: Camera2CameraControl, exposureNs: Long, iso: Int): Still? {
        val confirmed = CompletableDeferred<Unit>()
        var matching = 0
        resultWatcher = { r ->
            val ok = r.get(CaptureResult.CONTROL_AE_MODE) == CameraMetadata.CONTROL_AE_MODE_OFF &&
                r.get(CaptureResult.FLASH_STATE) == CameraMetadata.FLASH_STATE_FIRED &&
                (r.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L).let { kotlin.math.abs(it - exposureNs) <= exposureNs / 5 }
            matching = if (ok) matching + 1 else 0
            if (matching >= SETTLE_FRAMES) confirmed.complete(Unit)
        }
        // CameraX must not run its own flash sequence on top of ours.
        capture.flashMode = ImageCapture.FLASH_MODE_OFF
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposureNs)
            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            .setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, maxOf(exposureNs, FRAME_DURATION_NS))
            .setCaptureRequestOption(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
            .build()
        try {
            runCatching { control.addCaptureRequestOptions(options).await() }
            if (withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { confirmed.await() } == null) return null
            resultWatcher = null
            val still = takeStill(capture)
            val r = lastStillResult
            val time = r?.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            val stillIso = r?.get(CaptureResult.SENSOR_SENSITIVITY)
            // The flash is ours: EXIF may not report a torch as "fired".
            return still.copy(flashFired = true, flashExposure = FlashExposure(true, time, stillIso))
        } finally {
            resultWatcher = null
            runCatching { control.clearCaptureRequestOptions().await() }
            capture.flashMode = flash.toCameraX()
        }
    }

    /** Fallback (option B): the camera's own flash with [FLASH_COMPENSATION_EV] of exposure compensation. */
    @OptIn(ExperimentalCamera2Interop::class)
    private suspend fun compensatedFlash(cam: Camera, capture: ImageCapture, control: Camera2CameraControl, reason: String?): Still {
        val state = cam.cameraInfo.exposureState
        if (state.isExposureCompensationSupported) {
            val step = state.exposureCompensationStep.toFloat()
            val index = (FLASH_COMPENSATION_EV / step).roundToInt()
                .coerceIn(state.exposureCompensationRange.lower, state.exposureCompensationRange.upper)
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, index)
                .build()
            runCatching { control.addCaptureRequestOptions(options).await() }
        }
        try {
            val still = takeStill(capture)
            val r = lastStillResult
            return still.copy(
                flashExposure = FlashExposure(
                    false,
                    r?.get(CaptureResult.SENSOR_EXPOSURE_TIME),
                    r?.get(CaptureResult.SENSOR_SENSITIVITY),
                    reason,
                ),
            )
        } finally {
            runCatching { control.clearCaptureRequestOptions().await() }
        }
    }

    private suspend fun takeStill(capture: ImageCapture): Still {
        lastStillResult = null
        val image = suspendCancellableCoroutine<ImageProxy> { cont ->
            capture.takePicture(mainExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)
                override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
            })
        }
        val still = image.use {
            val buffer = it.planes[0].buffer
            val bytes = ByteArray(buffer.remaining()).also { b -> buffer.get(b) }
            Still(bytes, Rect(it.cropRect), it.imageInfo.rotationDegrees, it.width, it.height, flashFired(bytes))
        }
        // The capture result can arrive just after the image: wait for it briefly.
        withTimeoutOrNull(300) { while (lastStillResult == null) kotlinx.coroutines.delay(10) }
        return still.copy(processing = lastStillResult?.let(::describeProcessing))
    }

    /** "nitidezza OFF · rumore MINIMAL": what the camera says it applied to the photo. */
    private fun describeProcessing(r: TotalCaptureResult): String {
        val edge = when (r.get(CaptureResult.EDGE_MODE)) {
            CameraMetadata.EDGE_MODE_OFF -> "OFF"; CameraMetadata.EDGE_MODE_FAST -> "FAST"
            CameraMetadata.EDGE_MODE_HIGH_QUALITY -> "HQ"; CameraMetadata.EDGE_MODE_ZERO_SHUTTER_LAG -> "ZSL"
            null -> "?"; else -> "altro"
        }
        val nr = when (r.get(CaptureResult.NOISE_REDUCTION_MODE)) {
            CameraMetadata.NOISE_REDUCTION_MODE_OFF -> "OFF"; CameraMetadata.NOISE_REDUCTION_MODE_FAST -> "FAST"
            CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY -> "HQ"; CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL -> "MINIMAL"
            CameraMetadata.NOISE_REDUCTION_MODE_ZERO_SHUTTER_LAG -> "ZSL"; null -> "?"; else -> "altro"
        }
        return "nitidezza $edge · riduzione rumore $nr"
    }

    /** EXIF Flash tag, bit 0 = fired (null when the tag is missing or unreadable). */
    private fun flashFired(jpeg: ByteArray): Boolean? = runCatching {
        val value = ExifInterface(ByteArrayInputStream(jpeg)).getAttributeInt(ExifInterface.TAG_FLASH, -1)
        if (value < 0) null else value and 1 == 1
    }.getOrNull()

    companion object {
        /** F-008b: fixed exposure time of a flash shot (1/100 s, like a disposable). */
        const val FLASH_EXPOSURE_NS = 10_000_000L
        /** ISO cap for flash shots: in the dark the background goes black, the LED lights the subject. */
        const val FLASH_MAX_ISO = 800
        /** Fallback: exposure compensation with the camera's own flash. */
        const val FLASH_COMPENSATION_EV = -1.5f
        private const val FRAME_DURATION_NS = 33_333_333L
        /** Consecutive preview frames with the fixed exposure applied before the still (LED ramp-up). */
        private const val SETTLE_FRAMES = 3
        private const val CONFIRM_TIMEOUT_MS = 1500L
    }

    private suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { cont ->
        addListener({
            try {
                cont.resume(get())
            } catch (t: Throwable) {
                cont.resumeWithException(t.cause ?: t)
            }
        }, mainExecutor)
    }
}
