package dev.rullino.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Surface
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.core.content.ContextCompat
import android.graphics.Bitmap
import dev.rullino.filmengine.Bitmaps
import dev.rullino.filmengine.FilmLook
import dev.rullino.filmengine.FilmPresets
import dev.rullino.filmengine.FilmRenderer
import dev.rullino.filmengine.FlashLayer
import dev.rullino.filmengine.FrameGeometry
import dev.rullino.filmengine.PhotoProcessor
import dev.rullino.filmengine.RenderTarget
import kotlin.math.roundToInt
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Viewfinder that renders the CameraX preview stream through the film pipeline (OpenGL ES 3).
 *
 * Path: CameraX Preview → SurfaceTexture (OES texture) → [FilmRenderer] → screen.
 * The host must forward lifecycle calls to [onResume] / [onPause].
 */
class FilmViewfinderView(context: Context) : GLSurfaceView(context) {

    /**
     * The viewfinder at the shutter: [reference] without effect (for anchoring), [seen] as shown,
     * [flashReference] without effect and wider (for the flash map, F-008a).
     */
    class Snapshot(val reference: Bitmap, val seen: Bitmap, val flashReference: Bitmap)

    /** Set by the host; read on the GL thread every frame. */
    @Volatile var look: FilmLook = FilmPresets.UsaEGetta.look
    @Volatile var effectEnabled: Boolean = true
    /** The flash will fire: show the approximate flash layer (F-008). */
    @Volatile var flashPreview: Boolean = false
        set(value) {
            if (field != value) { field = value; requestRender() }
        }

    private val main = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    // Camera stream state (written on the main thread, read on the GL thread).
    @Volatile private var bufferSize: Size? = null
    @Volatile private var rotationDegrees: Int = 0
    @Volatile private var samplerRotationDegrees: Int = 0

    // Main-thread state.
    private var surfaceTexture: SurfaceTexture? = null
    private var pendingRequest: SurfaceRequest? = null
    private var preview: Preview? = null

    /** Pass this to [Preview.setSurfaceProvider]. */
    val surfaceProvider = Preview.SurfaceProvider { request ->
        pendingRequest?.willNotProvideSurface()
        pendingRequest = request
        request.addRequestCancellationListener(mainExecutor) {
            if (pendingRequest === request) pendingRequest = null
        }
        provideIfReady()
    }

    fun attach(preview: Preview) {
        this.preview = preview
        preview.setSurfaceProvider(mainExecutor, surfaceProvider)
    }

    private val glRenderer = GlRenderer()

    /** Grabs the current frame on the GL thread; [callback] runs on the main thread (null if not ready). */
    fun snapshot(callback: (Snapshot?) -> Unit) {
        queueEvent {
            val shot = runCatching { glRenderer.snapshot() }.getOrNull()
            main.post { callback(shot) }
        }
    }

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setRenderer(glRenderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    private fun provideIfReady() {
        val st = surfaceTexture ?: return
        val request = pendingRequest ?: return
        pendingRequest = null
        val res = request.resolution
        st.setDefaultBufferSize(res.width, res.height)
        bufferSize = res
        request.setTransformationInfoListener(mainExecutor) { info ->
            rotationDegrees = info.rotationDegrees
            samplerRotationDegrees = if (info.hasCameraTransform()) {
                // The SurfaceTexture matrix already turns the buffer to the natural orientation;
                // only the display rotation remains (back camera: -degrees). See FrameGeometry.
                (360 - displayRotationDegrees()) % 360
            } else {
                info.rotationDegrees
            }
            requestRender()
        }
        val surface = Surface(st)
        request.provideSurface(surface, mainExecutor) { surface.release() }
    }

    private fun displayRotationDegrees(): Int = when (display?.rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    /** Called on the main thread when the GL thread has (re)created the camera texture. */
    private fun onSurfaceTextureReady(st: SurfaceTexture) {
        val replaced = surfaceTexture != null
        surfaceTexture = st
        if (replaced) {
            // GL context was recreated: ask CameraX for a new stream into the new texture.
            preview?.setSurfaceProvider(mainExecutor, surfaceProvider)
        } else {
            provideIfReady()
        }
    }

    private inner class GlRenderer : Renderer {
        private var renderer: FilmRenderer? = null
        private var oesTex = 0
        private var st: SurfaceTexture? = null
        private val stMatrix = FloatArray(16)
        private var viewW = 1
        private var viewH = 1
        private var frame = 0

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            renderer = FilmRenderer()
            oesTex = FilmRenderer.createOesTexture()
            val texture = SurfaceTexture(oesTex)
            texture.setOnFrameAvailableListener { requestRender() }
            st?.release()
            st = texture
            main.post { onSurfaceTextureReady(texture) }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            viewW = width
            viewH = height
            GLES30.glViewport(0, 0, width, height)
        }

        override fun onDrawFrame(gl: GL10?) {
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            val texture = st ?: return
            val size = bufferSize ?: return
            texture.updateTexImage()
            texture.getTransformMatrix(stMatrix)
            val geometry = FrameGeometry(
                size.width, size.height, rotationDegrees, viewW, viewH, samplerRotationDegrees,
            )
            renderer?.draw(oesTex, stMatrix, geometry, look, effectEnabled, frame++, flash = flashLayer())
        }

        private fun flashLayer() = if (flashPreview) FlashLayer.Preview else FlashLayer.None

        /** Renders the current camera frame offscreen at stream resolution (GL thread). */
        fun snapshot(): Snapshot? {
            val film = renderer ?: return null
            val size = bufferSize ?: return null
            val swap = rotationDegrees % 180 != 0
            val w = if (swap) size.height else size.width
            val h = if (swap) size.width else size.height
            val geometry = FrameGeometry(size.width, size.height, rotationDegrees, w, h, samplerRotationDegrees, flipViewY = true)
            val target = RenderTarget(w, h)
            try {
                target.render { film.draw(oesTex, stMatrix, geometry, look, false, frame) }
                val smallW = PhotoProcessor.SMALL_WIDTH
                val smallH = (smallW * h.toFloat() / w).roundToInt()
                val full = target.readBitmap()
                val reference = Bitmaps.boxDownscale(full, smallW, smallH)
                val flashW = PhotoProcessor.FLASH_MAP_WIDTH
                val flashReference = Bitmaps.boxDownscale(full, flashW, (flashW * h.toFloat() / w).roundToInt())
                full.recycle()
                target.render { film.draw(oesTex, stMatrix, geometry, look, effectEnabled, frame, flash = flashLayer()) }
                val seen = target.readBitmap().let { full ->
                    Bitmaps.boxDownscale(full, SEEN_WIDTH, (SEEN_WIDTH * h.toFloat() / w).roundToInt()).also { full.recycle() }
                }
                return Snapshot(reference, seen, flashReference)
            } finally {
                target.release()
                GLES30.glViewport(0, 0, viewW, viewH)
            }
        }
    }

    private companion object {
        const val SEEN_WIDTH = 384
    }
}
