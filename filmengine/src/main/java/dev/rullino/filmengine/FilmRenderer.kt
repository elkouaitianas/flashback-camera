package dev.rullino.filmengine

import android.opengl.GLES11Ext
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/**
 * Draws a source texture through the film pipeline into the current framebuffer.
 * [externalInput] = true for the camera OES texture (viewfinder), false for a 2D texture (photo).
 * Must be created, used and released on the thread that owns the GL context.
 */
class FilmRenderer(private val externalInput: Boolean = true) {
    private val program: Int
    private val vbo: Int
    private val lutTexture: Int
    private val loc = HashMap<String, Int>()

    init {
        program = linkProgram(
            FilmShaders.VERTEX,
            if (externalInput) FilmShaders.FRAGMENT_OES else FilmShaders.FRAGMENT_2D,
        )
        lutTexture = createIdentityLut()
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val buf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(quad).also { it.position(0) }
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun u(name: String) = loc.getOrPut(name) { GLES30.glGetUniformLocation(program, name) }

    fun draw(
        sourceTexture: Int,
        stMatrix: FloatArray,
        geometry: FrameGeometry,
        look: FilmLook,
        effectEnabled: Boolean,
        seed: Int,
        anchor: FloatArray = ColorAnchor.IDENTITY,
    ) {
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        val target = if (externalInput) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES30.GL_TEXTURE_2D
        GLES30.glBindTexture(target, sourceTexture)
        GLES30.glUniform1i(u("uTex"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture)
        GLES30.glUniform1i(u("uLut"), 1)
        GLES30.glUniform1f(u("uLutSize"), 2f)
        GLES30.glUniform1f(u("uLutAmount"), 0f)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniformMatrix3fv(u("uViewToImage"), 1, false, geometry.viewToImage, 0)
        GLES30.glUniformMatrix3fv(u("uImageToBuffer"), 1, false, geometry.imageToBuffer, 0)
        GLES30.glUniformMatrix4fv(u("uStMatrix"), 1, false, stMatrix, 0)
        GLES30.glUniform1f(u("uImageAspect"), geometry.imageAspect)
        GLES30.glUniform1i(u("uEffect"), if (effectEnabled) 1 else 0)
        GLES30.glUniformMatrix3fv(u("uAnchor"), 1, false, anchor, 0)
        GLES30.glUniform1f(u("uCa"), look.chromaticAberration)
        GLES30.glUniform1f(u("uSoftness"), look.edgeSoftness)
        GLES30.glUniform1f(u("uVignetteK"), look.vignetteK)
        GLES30.glUniform1f(u("uExposure"), 2f.pow(look.exposureEv))
        GLES30.glUniform3fv(u("uWbGain"), 1, look.wbGain.toArray(), 0)
        GLES30.glUniform1f(u("uSaturation"), look.saturation)
        GLES30.glUniform1f(u("uContrast"), look.contrast)
        GLES30.glUniform3fv(u("uPivot"), 1, look.pivot.toArray(), 0)
        GLES30.glUniform3fv(u("uLift"), 1, look.blackLift.toArray(), 0)
        GLES30.glUniform1f(u("uWhite"), look.white)
        GLES30.glUniform3fv(u("uShadowTint"), 1, look.shadowTint.toArray(), 0)
        GLES30.glUniform3fv(u("uHighlightTint"), 1, look.highlightTint.toArray(), 0)
        GLES30.glUniform1f(u("uGrainAmount"), look.grainAmount)
        GLES30.glUniform1f(u("uGrainCells"), look.grainCellsPerHeight)
        GLES30.glUniform1f(u("uGrainChroma"), look.grainChroma)
        GLES30.glUniform1ui(u("uSeed"), seed)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val aPos = GLES30.glGetAttribLocation(program, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        GLES30.glDeleteProgram(program)
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteTextures(1, intArrayOf(lutTexture), 0)
    }

    companion object {
        /** 2×2×2 identity LUT bound to the LUT slot until calibrated LUTs exist (D-003). */
        private fun createIdentityLut(): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, ids[0])
            val data = ByteBuffer.allocateDirect(8 * 3)
            for (b in 0..1) for (g in 0..1) for (r in 0..1) {
                data.put((r * 255).toByte()).put((g * 255).toByte()).put((b * 255).toByte())
            }
            data.position(0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8, 2, 2, 2, 0, GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, data)
            for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, p, GLES30.GL_LINEAR)
            }
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_TEXTURE_WRAP_R)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, p, GLES30.GL_CLAMP_TO_EDGE)
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
            return ids[0]
        }

        /** Creates an external texture for a camera SurfaceTexture. */
        fun createOesTexture(): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            return ids[0]
        }

        private fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) {
                val log = GLES30.glGetShaderInfoLog(s)
                GLES30.glDeleteShader(s)
                throw IllegalStateException("Shader compile failed: $log")
            }
            return s
        }

        private fun linkProgram(vs: String, fs: String): Int {
            val v = compile(GLES30.GL_VERTEX_SHADER, vs)
            val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, v)
            GLES30.glAttachShader(p, f)
            GLES30.glLinkProgram(p)
            GLES30.glDeleteShader(v)
            GLES30.glDeleteShader(f)
            val ok = IntArray(1)
            GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) {
                val log = GLES30.glGetProgramInfoLog(p)
                GLES30.glDeleteProgram(p)
                throw IllegalStateException("Program link failed: $log")
            }
            return p
        }
    }
}
