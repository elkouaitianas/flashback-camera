package dev.rullino.filmengine

/** RGB triple used for per-channel look parameters. */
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
 * Pipeline order (see [FilmShaders]): optics → linearize → vignette/exposure → emulsion
 * (cast, saturation, characteristic curve) → LUT slot → lab (split-tone) → grain → dither.
 */
data class FilmLook(
    // --- Optics ---
    /** Lateral chromatic aberration: red/blue magnification difference at the frame edge. */
    val chromaticAberration: Float = 0f,
    /** Edge softness: blur radius at the top edge, in units of image height (grows with r²). */
    val edgeSoftness: Float = 0f,
    /** Vignette strength: gain = (1 + k * r²)⁻², r = distance from centre / half image height. */
    val vignetteK: Float = 0f,

    // --- Emulsion ---
    /** Exposure shift applied in linear light, in stops (negative = slight underexposure). */
    val exposureEv: Float = 0f,
    /** Film cast: gains applied in linear light on top of the camera's white balance. */
    val wbGain: Rgb = Rgb(1f),
    /** Saturation multiplier in linear light (1 = unchanged). */
    val saturation: Float = 1f,
    /** Slope of the characteristic curve per stop (higher = more contrast). */
    val contrast: Float = 0.75f,
    /** Curve pivot per channel, in stops relative to mid grey. A lower pivot brightens the channel. */
    val pivot: Rgb = Rgb(0.55f),
    /** Display value of the deepest black, per channel (lifted, tinted blacks of a print scan). */
    val blackLift: Rgb = Rgb(0.03f),
    /** Display value of input white (paper white). */
    val white: Float = 0.97f,

    // --- Lab / scan ---
    /** Display-space tint added in the shadows (weight (1 - y)²). Small signed values. */
    val shadowTint: Rgb = Rgb(0f),
    /** Display-space tint added in the highlights (weight y²). Small signed values. */
    val highlightTint: Rgb = Rgb(0f),

    // --- Grain ---
    /** Grain amplitude in display units, at mid tones. */
    val grainAmount: Float = 0f,
    /** Grain cells per image height (relative size: independent of resolution). */
    val grainCellsPerHeight: Float = 800f,
    /** Share of independent per-channel (colour) grain, 0 = monochrome grain. */
    val grainChroma: Float = 0f,
)
