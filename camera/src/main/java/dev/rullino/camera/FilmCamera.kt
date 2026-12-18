package dev.rullino.camera

import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CaptureRequest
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

    /** A captured still: JPEG bytes as delivered, with the ViewPort crop and the upright rotation. */
    class Still(val jpeg: ByteArray, val cropRect: Rect, val rotationDegrees: Int, val width: Int, val height: Int)

    fun bind(owner: LifecycleOwner, view: FilmViewfinderView, onError: (Throwable) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                val ratio43 = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                val preview = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio43).build())
                    .build()
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(98)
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

    /** Locks AE/AWB (so the photo keeps the viewfinder's exposure and colour), shoots, unlocks. */
    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun capture(): Still {
        val cam = checkNotNull(camera) { "camera not ready" }
        val capture = checkNotNull(imageCapture) { "camera not ready" }
        val control = Camera2CameraControl.from(cam.cameraControl)
        val lock = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
            .build()
        runCatching { control.addCaptureRequestOptions(lock).await() }
        try {
            val image = suspendCancellableCoroutine<ImageProxy> { cont ->
                capture.takePicture(mainExecutor, object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)
                    override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
                })
            }
            return image.use {
                val buffer = it.planes[0].buffer
                val bytes = ByteArray(buffer.remaining()).also { b -> buffer.get(b) }
                Still(bytes, Rect(it.cropRect), it.imageInfo.rotationDegrees, it.width, it.height)
            }
        } finally {
            runCatching { control.clearCaptureRequestOptions().await() }
        }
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
