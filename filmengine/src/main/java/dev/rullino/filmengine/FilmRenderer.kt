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
    private val identityLut: Int
    private val blackTexture: Int
    private val loc = HashMap<String, Int>()
    private val glow: FilmGlow

    // Procedural LUT texture, regenerated when the recipe changes.
    private var lutTexture = 0
    private var lutRecipe: LutRecipe? = null

    init {
        program = linkProgram(
            FilmShaders.VERTEX,
            if (externalInput) FilmShaders.FRAGMENT_OES else FilmShaders.FRAGMENT_2D,
        )
        identityLut = createLutTexture(2, ByteArray(8 * 3).also { d ->
            var i = 0
            for (b in 0..1) for (g in 0..1) for (r in 0..1) {
                d[i++] = (r * 255).toByte(); d[i++] = (g * 255).toByte(); d[i++] = (b * 255).toByte()
            }
        })
        blackTexture = createBlackTexture()
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val buf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(quad).also { it.position(0) }
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        glow = FilmGlow(::drawQuad)
    }

    private fun u(name: String) = loc.getOrPut(name) { GLES30.glGetUniformLocation(program, name) }

    /**
     * Draws one frame. With a glow look, the glow passes run first unless [prepareGlow] is false:
     * a photo drawn in stripes calls [prepareGlow] once, then draws every stripe without it.
     */
    fun draw(
        sourceTexture: Int,
        stMatrix: FloatArray,
        geometry: FrameGeometry,
        look: FilmLook,
        effectEnabled: Boolean,
        seed: Int,
        anchor: FloatArray = ColorAnchor.IDENTITY,
        prepareGlow: Boolean = true,
        flash: FlashLayer = FlashLayer.None,
    ) {
        val withGlow = effectEnabled && look.hasGlow
        if (withGlow && prepareGlow) prepareGlow(sourceTexture, stMatrix, geometry, look, anchor, flash)
        setUniforms(sourceTexture, stMatrix, geometry, look, anchor, if (effectEnabled) 1 else 0, seed, flash)
        GLES30.glUniformMatrix3fv(u("uViewToImage"), 1, false, geometry.viewToImage, 0)
        GLES30.glUniform1i(u("uGlow"), if (withGlow) 1 else 0)
        drawQuad(program)
    }

    /** Computes the glow of this source (highlights → blurred halation and bloom textures). */
    fun prepareGlow(
        sourceTexture: Int,
        stMatrix: FloatArray,
        geometry: FrameGeometry,
        look: FilmLook,
        anchor: FloatArray = ColorAnchor.IDENTITY,
        flash: FlashLayer = FlashLayer.None,
    ) {
        glow.run(geometry.imageAspect, look.glowRadius) {
            setUniforms(sourceTexture, stMatrix, geometry, look, anchor, effect = 2, seed = 0, flash = flash)
            // The working target covers the whole upright image: view coordinates = image coordinates.
            GLES30.glUniformMatrix3fv(u("uViewToImage"), 1, false, IDENTITY3, 0)
            GLES30.glUniform1i(u("uGlow"), 0)
            drawQuad(program)
        }
    }

    private fun setUniforms(
        sourceTexture: Int,
        stMatrix: FloatArray,
        geometry: FrameGeometry,
        look: FilmLook,
        anchor: FloatArray,
        effect: Int,
        seed: Int,
        flash: FlashLayer,
    ) {
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        val target = if (externalInput) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES30.GL_TEXTURE_2D
        GLES30.glBindTexture(target, sourceTexture)
        GLES30.glUniform1i(u("uTex"), 0)
        // LUT slot (D-003): procedural LUT when the look has one, identity otherwise.
        val recipe = look.lut
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, if (recipe != null) lutFor(recipe) else identityLut)
        GLES30.glUniform1i(u("uLut"), 1)
        GLES30.glUniform1f(u("uLutSize"), if (recipe != null) ProceduralLut.SIZE.toFloat() else 2f)
        GLES30.glUniform1f(u("uLutAmount"), if (recipe != null) 1f else 0f)
        // Glow textures (black placeholders until a glow has been prepared).
        val glowReady = look.hasGlow && effect == 1
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (glowReady) glow.halationTexture else blackTexture)
        GLES30.glUniform1i(u("uHalation"), 2)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (glowReady) glow.bloomTexture else blackTexture)
        GLES30.glUniform1i(u("uBloom"), 3)
        // Flash layer (F-008).
        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, (flash as? FlashLayer.Map)?.texture ?: blackTexture)
        GLES30.glUniform1i(u("uFlashMap"), 4)
        GLES30.glUniform1i(u("uFlash"), when (flash) { FlashLayer.None -> 0; is FlashLayer.Map -> 1; FlashLayer.Preview -> 2 })
        val drop = 2f.pow(-((flash as? FlashLayer.Map)?.ambientDropStops ?: FlashStyle.AMBIENT_DROP_STOPS))
        val tint = FlashStyle.AMBIENT_TINT
        GLES30.glUniform3f(u("uFlashAmbient"), tint.r * drop, tint.g * drop, tint.b * drop)
        val boost = if (flash == FlashLayer.Preview) FlashStyle.PREVIEW_SUBJECT_BOOST_STOPS else 0f
        GLES30.glUniform1f(u("uFlashSubject"), 2f.pow(FlashStyle.SUBJECT_GAIN_STOPS + boost))
        GLES30.glUniform1f(u("uFlashHotspot"), FlashStyle.HOTSPOT)
        GLES30.glUniform2f(u("uFlashPreview"), FlashStyle.PREVIEW_STRENGTH, FlashStyle.PREVIEW_SPREAD)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniformMatrix3fv(u("uImageToBuffer"), 1, false, geometry.imageToBuffer, 0)
        GLES30.glUniformMatrix4fv(u("uStMatrix"), 1, false, stMatrix, 0)
        GLES30.glUniform1f(u("uImageAspect"), geometry.imageAspect)
        GLES30.glUniform1i(u("uEffect"), effect)
        GLES30.glUniformMatrix3fv(u("uAnchor"), 1, false, anchor, 0)
        GLES30.glUniform1f(u("uDistortion"), look.distortion)
        GLES30.glUniform1f(u("uCa"), look.chromaticAberration)
        GLES30.glUniform1f(u("uSoftness"), look.edgeSoftness)
        GLES30.glUniform1f(u("uVignetteK"), look.vignetteK)
        GLES30.glUniform1f(u("uExposure"), 2f.pow(look.exposureEv))
        GLES30.glUniform3fv(u("uWbGain"), 1, look.wbGain.toArray(), 0)
        GLES30.glUniform1f(u("uGlowThreshold"), look.glowThreshold)
        val halo = look.halationTint
        GLES30.glUniform3f(u("uHalationTint"), halo.r * look.halationAmount, halo.g * look.halationAmount, halo.b * look.halationAmount)
        GLES30.glUniform1f(u("uBloomAmount"), look.bloomAmount)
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
    }

    private fun lutFor(recipe: LutRecipe): Int {
        if (recipe != lutRecipe || lutTexture == 0) {
            if (lutTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(lutTexture), 0)
            lutTexture = createLutTexture(ProceduralLut.SIZE, ProceduralLut.generate(recipe))
            lutRecipe = recipe
        }
        return lutTexture
    }

    private fun drawQuad(prog: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val aPos = GLES30.glGetAttribLocation(prog, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        GLES30.glDeleteProgram(program)
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteTextures(3, intArrayOf(identityLut, blackTexture, lutTexture), 0)
        glow.release()
    }

    companion object {
        private val IDENTITY3 = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

        /** RGB8 3D texture, red fastest (layout of [ProceduralLut.generate]). */
        private fun createLutTexture(size: Int, data: ByteArray): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, ids[0])
            val buf = ByteBuffer.allocateDirect(data.size).put(data).also { it.position(0) }
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8, size, size, size, 0, GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, buf)
            for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, p, GLES30.GL_LINEAR)
            }
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_TEXTURE_WRAP_R)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, p, GLES30.GL_CLAMP_TO_EDGE)
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
            return ids[0]
        }

        /** 1×1 black 2D texture bound to the glow samplers when there is no glow. */
        private fun createBlackTexture(): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            val px = ByteBuffer.allocateDirect(4).put(byteArrayOf(0, 0, 0, -1)).also { it.position(0) }
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            return ids[0]
        }

        /** Uploads a flash map ([FlashMap.Result.toTextureBytes]) as a GL_R8 texture. */
        fun createFlashMapTexture(width: Int, height: Int, bytes: ByteArray): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            val buf = ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.position(0) }
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, width, height, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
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

        internal fun linkProgram(vs: String, fs: String): Int {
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
