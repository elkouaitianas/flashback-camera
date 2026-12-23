package dev.rullino.filmengine

/** RGB triple used for per-channel parameters. */
data class Rgb(val r: Float, val g: Float, val b: Float) {
    constructor(v: Float) : this(v, v, v)

    fun toArray() = floatArrayOf(r, g, b)
}

/**
 * Everything a preset does to the image, shared by the viewfinder and the photo pipeline.
 *
 * Colour and tone come from the film model ([stock], baked into a 3D LUT, F-011). The rest are the
 * spatial effects the LUT cannot do: optics, glow, grain or digital noise, sharpening.
 * Spatial effects use units relative to the image height (never pixels), so the same look gives
 * the same result at preview size and at full photo resolution.
 *
 * Pipeline order (see [FilmShaders]): optics (distortion, CA, softness, sharpening) → linearize →
 * anchor, vignette, flash → glow (halation + bloom) → film LUT → grain / noise → dither.
 */
data class FilmLook(
    /** Colour and tone (F-011): the film model, applied as a 3D LUT. */
    val stock: FilmStock,

    // --- Optics ---
    /** Lateral chromatic aberration: red/blue magnification difference at the frame edge. */
    val chromaticAberration: Float = 0f,
    /** Edge softness: blur radius at the top edge, in units of image height (grows with r²). */
    val edgeSoftness: Float = 0f,
    /** Vignette strength: gain = (1 + k * r²)⁻², r = distance from centre / half image height. */
    val vignetteK: Float = 0f,
    /**
     * Barrel distortion of a cheap wide lens: sampling radius scales by (1 + k·r²), normalized
     * so the frame corners stay in place (the centre is slightly magnified). 0 = none.
     */
    val distortion: Float = 0f,
    /** Digital oversharpening (unsharp mask) strength, 0 = none. Early digital compacts (F-011b). */
    val sharpenAmount: Float = 0f,
    /** Unsharp-mask radius, in units of image height. */
    val sharpenRadius: Float = 0.0008f,

    // --- Glow: computed at a fixed relative size, so it matches in viewfinder and photo ---
    /** Linear-light level (brightest channel) where highlights start to glow. Must be < 0.95. */
    val glowThreshold: Float = 0.6f,
    /** Halation: tight red-orange halo around bright lights (light reflected back into the red layer). */
    val halationAmount: Float = 0f,
    /** Colour of the halation (multiplies the halo's luminance). */
    val halationTint: Rgb = Rgb(1f, 0.38f, 0.12f),
    /** Bloom: wide, neutral spread of highlight energy (energy is moved, not added). */
    val bloomAmount: Float = 0f,
    /** Scale of both glow radii (1 = default spread). */
    val glowRadius: Float = 1f,

    // --- Grain (film) or noise (digital) ---
    /** Grain amplitude in display units, at its strongest tone. */
    val grainAmount: Float = 0f,
    /** Grain cells per image height (relative size: independent of resolution). */
    val grainCellsPerHeight: Float = 800f,
    /** Share of independent per-channel (colour) grain, 0 = monochrome grain. */
    val grainChroma: Float = 0f,
    /**
     * Where the grain lives: 0 = film grain, strongest in the mid tones; 1 = digital noise,
     * strongest in the shadows.
     */
    val grainShadowBias: Float = 0f,
) {
    init {
        require(glowThreshold in 0f..0.95f) { "glowThreshold must be in [0, 0.95]" }
        require(grainShadowBias in 0f..1f) { "grainShadowBias must be in [0, 1]" }
    }

    val hasGlow: Boolean get() = halationAmount > 0f || bloomAmount > 0f
}
