package dev.rullino.filmengine

import android.opengl.GLES30
import kotlin.math.roundToInt

/**
 * Glow pyramid (halation + bloom, P4.F1): multi-pass work at a fixed size relative to the image,
 * so the halo looks the same in the viewfinder (camera stream) and in the full-resolution photo.
 *
 * Passes, image height [WORK_HEIGHT] px at level 0:
 * - extract highlights → level 0 (film shader, `uEffect = 2`);
 * - blur down to level 1 and level 2 → up to level 1 = halation (tight);
 * - continue down to level 4 → up to level 1 = bloom (wide).
 *
 * Owned by [FilmRenderer]; GL thread only.
 */
internal class FilmGlow(private val drawQuad: (program: Int) -> Unit) {
    private val down = FilmRenderer.linkProgram(FilmShaders.VERTEX, FilmShaders.KAWASE_DOWN)
    private val up = FilmRenderer.linkProgram(FilmShaders.VERTEX, FilmShaders.KAWASE_UP)
    private var format = GLES30.GL_RGBA16F
    private var targets: List<RenderTarget> = emptyList()
    private var workW = 0

    val halationTexture: Int get() = targets[HALATION].texture
    val bloomTexture: Int get() = targets[BLOOM].texture

    /** Working size for an image of this aspect (width / height). */
    fun workSize(imageAspect: Float): Pair<Int, Int> =
        maxOf(1, (WORK_HEIGHT * imageAspect).roundToInt()) to WORK_HEIGHT

    /**
     * Runs all glow passes. [extract] must draw the film shader in extraction mode into the bound
     * level-0 target. The caller's framebuffer, viewport and scissor state are restored.
     */
    fun run(imageAspect: Float, radius: Float, extract: () -> Unit) {
        val fb = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, it, 0) }[0]
        val viewport = IntArray(4).also { GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, it, 0) }
        val scissor = GLES30.glIsEnabled(GLES30.GL_SCISSOR_TEST)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        try {
            ensureTargets(workSize(imageAspect).first)
            val (l0, d1, d2, d3, d4) = targets
            l0.bind()
            extract()
            blur(down, l0, d1, radius)
            blur(down, d1, d2, radius)
            blur(up, d2, targets[HALATION], radius)
            blur(down, d2, d3, radius)
            blur(down, d3, d4, radius)
            blur(up, d4, targets[U3], radius)
            blur(up, targets[U3], targets[U2], radius)
            blur(up, targets[U2], targets[BLOOM], radius)
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fb)
            GLES30.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
            if (scissor) GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        }
    }

    private fun blur(program: Int, src: RenderTarget, dst: RenderTarget, radius: Float) {
        dst.bind()
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.texture)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uSrc"), 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uTexel"), 1f / src.width, 1f / src.height)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uOffset"), radius)
        GLES30.glUniformMatrix3fv(GLES30.glGetUniformLocation(program, "uViewToImage"), 1, false, IDENTITY3, 0)
        drawQuad(program)
    }

    private fun ensureTargets(w: Int) {
        if (w == workW && targets.isNotEmpty()) return
        releaseTargets()
        val sizes = ArrayList<Pair<Int, Int>>()
        var lw = w
        var lh = WORK_HEIGHT
        repeat(LEVELS + 1) {
            sizes += lw to lh
            lw = maxOf(1, (lw + 1) / 2)
            lh = maxOf(1, (lh + 1) / 2)
        }
        // Order: L0, D1, D2, D3, D4, U3 (=L3), U2 (=L2), halation (=L1), bloom (=L1).
        val layout = listOf(0, 1, 2, 3, 4, 3, 2, 1, 1).map { sizes[it] }
        targets = layout.map { (tw, th) -> newTarget(tw, th) }
        workW = w
    }

    private fun newTarget(w: Int, h: Int): RenderTarget = try {
        RenderTarget(w, h, format)
    } catch (e: IllegalStateException) {
        if (format == GLES30.GL_RGBA8) throw e
        // No float render targets on this GPU: fall back to 8 bits (slightly coarser glow).
        format = GLES30.GL_RGBA8
        RenderTarget(w, h, format)
    }

    private fun releaseTargets() {
        targets.forEach { it.release() }
        targets = emptyList()
        workW = 0
    }

    fun release() {
        releaseTargets()
        GLES30.glDeleteProgram(down)
        GLES30.glDeleteProgram(up)
    }

    companion object {
        /** Image height of the glow source, in pixels (fixed: the glow scales with the image). */
        const val WORK_HEIGHT = 480
        /** Pyramid depth (bloom); halation stops at level 2. */
        const val LEVELS = 4
        private const val U3 = 5
        private const val U2 = 6
        private const val HALATION = 7
        private const val BLOOM = 8
        private val IDENTITY3 = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    }
}
