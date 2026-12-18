package dev.rullino.filmengine

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/**
 * CPU reference of the shader's characteristic curve (same formula as `filmCurve` in
 * [FilmShaders]). Used by unit tests now and by GPU/CPU parity tests in P4.2.
 *
 * Input: linear light (sRGB primaries, 1.0 = sensor/ISP white). Output: display-encoded value.
 */
object ToneCurve {
    const val MID_GREY = 0.18f
    const val STOPS_LO = -8f
    val STOPS_HI = (ln(1.0 / MID_GREY) / ln(2.0)).toFloat()

    private fun sigmoid(t: Float) = 1f / (1f + exp(-t))

    fun apply(linear: Float, contrast: Float, pivot: Float, lift: Float, white: Float): Float {
        val stops = (ln(max(linear, 1e-6f) / MID_GREY) / ln(2f)).coerceIn(STOPS_LO, STOPS_HI)
        val s0 = sigmoid(contrast * (STOPS_LO - pivot))
        val s1 = sigmoid(contrast * (STOPS_HI - pivot))
        val s = sigmoid(contrast * (stops - pivot))
        return lift + (white - lift) * (s - s0) / (s1 - s0)
    }

    fun srgbToLinear(v: Float): Float =
        if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

    fun linearToSrgb(v: Float): Float =
        if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
}
