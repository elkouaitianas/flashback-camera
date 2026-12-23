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
    /**
     * @param srgb camera pixel, sRGB-encoded, components in [0,1]
     * @param anchor chromatic anchoring matrix (column-major), identity by default
     * @param r2 squared distance from the image centre, in half-image-height units
     * @return display-encoded output, components in [0,1]
     */
    fun apply(srgb: FloatArray, r2: Float, look: FilmLook, anchor: FloatArray = ColorAnchor.IDENTITY): FloatArray {
        val gain = 1f / (1f + look.vignetteK * r2).pow(2)
        val src = FloatArray(3) { ToneCurve.srgbToLinear(srgb[it]) }
        // Column-major 3×3, as uploaded to the shader.
        val lin = FloatArray(3) { r -> maxOf(anchor[r] * src[0] + anchor[3 + r] * src[1] + anchor[6 + r] * src[2], 0f) * gain }
        // Film (F-011): re-encode, then the baked LUT with trilinear sampling, as the GPU does.
        val coded = FloatArray(3) { ToneCurve.linearToSrgb(lin[it].coerceIn(0f, 1f)) }
        return FilmModel.sample(FilmLuts.get(look.stock), FilmModel.LUT_SIZE, coded).let { o ->
            FloatArray(3) { o[it].coerceIn(0f, 1f) }
        }
    }
}
