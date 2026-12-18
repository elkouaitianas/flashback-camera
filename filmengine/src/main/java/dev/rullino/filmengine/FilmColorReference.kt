package dev.rullino.filmengine

import kotlin.math.pow

/**
 * CPU reference of the shader's colour path for a uniform area (no grain, no dither).
 * Distortion, chromatic aberration and edge softness do not change a uniform area, and neither
 * does the glow: halation only appears where the blurred highlights exceed the local ones, and
 * bloom moves energy (blur − local = 0 on a uniform area without vignette).
 *
 * It is the ground truth for the GPU parity check (`tools/shader_preview/parity_check.py`) and
 * documents the pipeline order in plain code. Keep it in step with [FilmShaders].
 */
object FilmColorReference {
    private val LUMA = floatArrayOf(0.2126f, 0.7152f, 0.0722f)

    /**
     * @param srgb camera pixel, sRGB-encoded, components in [0,1]
     * @param anchor chromatic anchoring matrix (column-major), identity by default
     * @param r2 squared distance from the image centre, in half-image-height units
     * @return display-encoded output, components in [0,1]
     */
    fun apply(srgb: FloatArray, r2: Float, look: FilmLook, anchor: FloatArray = ColorAnchor.IDENTITY): FloatArray {
        val gain = 2f.pow(look.exposureEv) / (1f + look.vignetteK * r2).pow(2)
        val wb = look.wbGain.toArray()
        val src = FloatArray(3) { ToneCurve.srgbToLinear(srgb[it]) }
        // Column-major 3×3, as uploaded to the shader.
        val anchored = FloatArray(3) { r -> maxOf(anchor[r] * src[0] + anchor[3 + r] * src[1] + anchor[6 + r] * src[2], 0f) }
        val lin = FloatArray(3) { anchored[it] * gain * wb[it] }
        val luma = lin.indices.sumOf { (lin[it] * LUMA[it]).toDouble() }.toFloat()
        for (i in 0..2) lin[i] = maxOf(luma + (lin[i] - luma) * look.saturation, 0f)

        val pivot = look.pivot.toArray()
        val lift = look.blackLift.toArray()
        var disp = FloatArray(3) { ToneCurve.apply(lin[it], look.contrast, pivot[it], lift[it], look.white) }
        look.lut?.let { disp = ProceduralLut.sample(lutTable(it), disp) }

        val y = (disp.indices.sumOf { (disp[it] * LUMA[it]).toDouble() }.toFloat()).coerceIn(0f, 1f)
        val st = look.shadowTint.toArray()
        val ht = look.highlightTint.toArray()
        return FloatArray(3) { (disp[it] + st[it] * (1 - y) * (1 - y) + ht[it] * y * y).coerceIn(0f, 1f) }
    }

    private val tables = HashMap<LutRecipe, ByteArray>()
    private fun lutTable(r: LutRecipe) = synchronized(tables) { tables.getOrPut(r) { ProceduralLut.generate(r) } }
}
