package dev.rullino.filmengine

import kotlin.math.pow

/** sRGB transfer functions (same formulas as `srgbToLinear` / `linearToSrgb` in [FilmShaders]). */
object ToneCurve {
    fun srgbToLinear(v: Float): Float =
        if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

    fun linearToSrgb(v: Float): Float =
        if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
}
