package dev.rullino.filmengine

/**
 * Maps the viewfinder to the camera buffer.
 *
 * Coordinate spaces, all in [0,1]² with the origin bottom-left (GL convention):
 * - view: the on-screen viewfinder rectangle;
 * - image: the upright photo (what the user will get);
 * - buffer: the camera buffer as delivered, before rotation (then SurfaceTexture's matrix applies).
 *
 * Effects are computed in image space so they match the photo regardless of screen size.
 */
class FrameGeometry(
    bufferWidth: Int,
    bufferHeight: Int,
    /** Clockwise rotation that makes the buffer upright (CameraX `rotationDegrees`). */
    val rotationDegrees: Int,
    viewWidth: Int,
    viewHeight: Int,
) {
    init {
        require(rotationDegrees in setOf(0, 90, 180, 270)) { "rotation $rotationDegrees" }
        require(bufferWidth > 0 && bufferHeight > 0 && viewWidth > 0 && viewHeight > 0)
    }

    private val swap = rotationDegrees % 180 != 0

    /** Upright image aspect ratio (width / height). */
    val imageAspect: Float =
        if (swap) bufferHeight.toFloat() / bufferWidth else bufferWidth.toFloat() / bufferHeight

    private val viewAspect = viewWidth.toFloat() / viewHeight

    /**
     * Column-major 3×3 affine matrix: view → image, centre crop ("fill"). When the view has the
     * photo's aspect ratio (as in the app) it is the identity: the viewfinder shows the full frame.
     */
    val viewToImage: FloatArray = run {
        var sx = 1f
        var sy = 1f
        if (viewAspect < imageAspect) sx = viewAspect / imageAspect else sy = imageAspect / viewAspect
        floatArrayOf(sx, 0f, 0f, 0f, sy, 0f, 0.5f - 0.5f * sx, 0.5f - 0.5f * sy, 1f)
    }

    /**
     * Column-major 3×3 matrix: image → buffer. The buffer turned clockwise by [rotationDegrees]
     * is upright, so here we turn the image counter-clockwise by the same angle.
     */
    val imageToBuffer: FloatArray = when (rotationDegrees) {
        0 -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        // (x, y) -> (1 - y, x)
        90 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, 0f, 1f, 0f, 1f)
        // (x, y) -> (1 - x, 1 - y)
        180 -> floatArrayOf(-1f, 0f, 0f, 0f, -1f, 0f, 1f, 1f, 1f)
        // (x, y) -> (y, 1 - x)
        else -> floatArrayOf(0f, -1f, 0f, 1f, 0f, 0f, 0f, 1f, 1f)
    }

    companion object {
        /** Applies a column-major 3×3 affine matrix to a point. */
        fun transform(m: FloatArray, x: Float, y: Float): Pair<Float, Float> =
            Pair(m[0] * x + m[3] * y + m[6], m[1] * x + m[4] * y + m[7])
    }
}
