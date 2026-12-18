package dev.rullino.filmengine

/** Linear-light RGB triple used for per-channel look parameters. */
data class Rgb(val r: Float, val g: Float, val b: Float) {
    constructor(v: Float) : this(v, v, v)

    fun toArray() = floatArrayOf(r, g, b)
}

/**
 * Parameters of the film look, shared by the viewfinder and (from P4.3) the photo pipeline.
 *
 * Spatial effects use units relative to the image height (never pixels), so the same look gives
 * the same result at preview size and at full photo resolution.
 *
 * P4.1: a single hand-tuned look ("Usa e getta" v0). The six calibrated presets arrive in P4.2.
 */
data class FilmLook(
    /** Exposure shift applied in linear light, in stops. */
    val exposureEv: Float,
    /** White balance gains applied in linear light (camera WB is kept; this adds the film's cast). */
    val wbGain: Rgb,
    /** Slope of the characteristic curve per stop (higher = more contrast). */
    val contrast: Float,
    /** Curve pivot per channel, in stops relative to mid grey. A lower pivot brightens that channel. */
    val pivot: Rgb,
    /** Display value of the deepest black (lifted blacks of a print scan), per channel. */
    val blackLift: Rgb,
    /** Display value of input white (paper white). */
    val white: Float,
    /** Saturation multiplier in linear light (1 = unchanged). */
    val saturation: Float,
    /** Vignette strength: gain = (1 + k * r²)⁻², r = distance from centre / half image height. */
    val vignetteK: Float,
    /** Grain amplitude in display units, at mid tones. */
    val grainAmount: Float,
    /** Grain cells per image height (relative size: independent of resolution). */
    val grainCellsPerHeight: Float,
) {
    companion object {
        /** First real-time look for P4.1: high-speed disposable film, plastic lens. Not calibrated. */
        val DisposableV0 = FilmLook(
            exposureEv = -0.15f,
            wbGain = Rgb(1.04f, 1.0f, 0.95f),
            contrast = 0.75f,
            pivot = Rgb(0.47f, 0.55f, 0.67f),
            blackLift = Rgb(0.030f, 0.040f, 0.045f),
            white = 0.97f,
            saturation = 1.08f,
            vignetteK = 0.22f,
            grainAmount = 0.055f,
            grainCellsPerHeight = 650f,
        )
    }
}
