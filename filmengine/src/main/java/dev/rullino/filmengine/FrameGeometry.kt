package dev.rullino.filmengine

/**
 * Maps the viewfinder to the camera buffer.
 *
 * Coordinate spaces, all in [0,1]² with the origin bottom-left (GL convention):
 * - view: the on-screen viewfinder rectangle;
 * - image: the upright photo (what the user will get);
 * - buffer: the texture coordinates the shader samples, before the SurfaceTexture matrix.
 *
 * Effects are computed in image space so they match the photo regardless of screen size.
 *
 * Two rotations are kept apart:
 * - [rotationDegrees], the total clockwise turn from the camera buffer to the upright photo
 *   (CameraX `rotationDegrees`). It decides the photo's aspect ratio.
 * - [samplerRotationDegrees], the part the shader must still apply. When the stream carries the
 *   camera transform (CameraX `hasCameraTransform()`), the SurfaceTexture matrix already turns
 *   the buffer to the device's natural orientation, so only the display rotation remains.
 *   Verified in androidx `PreviewTransformation.getRemainingRotationDegrees()`.
 */
class FrameGeometry(
    bufferWidth: Int,
    bufferHeight: Int,
    val rotationDegrees: Int,
    viewWidth: Int,
    viewHeight: Int,
    val samplerRotationDegrees: Int = rotationDegrees,
    /** Render the image upside down, so `glReadPixels` returns rows top-first (bitmap order). */
    flipViewY: Boolean = false,
) {
    init {
        val valid = setOf(0, 90, 180, 270)
        require(rotationDegrees in valid) { "rotation $rotationDegrees" }
        require(samplerRotationDegrees in valid) { "sampler rotation $samplerRotationDegrees" }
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
        if (flipViewY) {
            floatArrayOf(sx, 0f, 0f, 0f, -sy, 0f, 0.5f - 0.5f * sx, 0.5f + 0.5f * sy, 1f)
        } else {
            floatArrayOf(sx, 0f, 0f, 0f, sy, 0f, 0.5f - 0.5f * sx, 0.5f - 0.5f * sy, 1f)
        }
    }

    /**
     * Column-major 3×3 matrix: image → buffer. The sampled texture turned clockwise by
     * [samplerRotationDegrees] is upright, so here we turn the image counter-clockwise by it.
     */
    val imageToBuffer: FloatArray = when (samplerRotationDegrees) {
        0 -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        // (x, y) -> (1 - y, x)
        90 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, 0f, 1f, 0f, 1f)
        // (x, y) -> (1 - x, 1 - y)
        180 -> floatArrayOf(-1f, 0f, 0f, 0f, -1f, 0f, 1f, 1f, 1f)
        // (x, y) -> (y, 1 - x)
        else -> floatArrayOf(0f, -1f, 0f, 1f, 0f, 0f, 0f, 1f, 1f)
    }

    companion object {
        /** Texture matrix for a bitmap uploaded with GLUtils (row 0 = top): flips v. */
        val BITMAP_TEXTURE_MATRIX = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, -1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 1f, 0f, 1f,
        )

        /** Applies a column-major 3×3 affine matrix to a point. */
        fun transform(m: FloatArray, x: Float, y: Float): Pair<Float, Float> =
            Pair(m[0] * x + m[3] * y + m[6], m[1] * x + m[4] * y + m[7])
    }
}
