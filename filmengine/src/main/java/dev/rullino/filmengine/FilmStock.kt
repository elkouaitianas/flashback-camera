package dev.rullino.filmengine

/**
 * A film stock for the film model (F-011, method A): negative → lab print/scan.
 *
 * Our own clean-room model (D-002). The parameters describe a film's *behaviour*, not a copy of a
 * trademarked product. [FilmModel] turns a stock into a colour transform and bakes it into a 3D LUT
 * that the viewfinder and the photo share (D-001 coherence).
 *
 * Units: exposures and densities are in stops (1 = a factor of two in light).
 */
data class FilmStock(
    val id: String,
    val displayName: String,
    val iso: Int,

    // --- Input ---
    /** Exposure shift in stops, applied to the scene before the film. */
    val exposureEv: Float = 0f,
    /**
     * Highlight recovery of the phone's tone mapping (0 = none). The phone squeezes highlights
     * towards 1.0; this expands them back so the film's own shoulder decides how they roll off.
     */
    val highlightExpansion: Float = 0.75f,

    /**
     * Display input level that prints as paper white (1 = only true white). Below 1, everything
     * brighter clips hard, as on a digital sensor (no film shoulder).
     */
    val clipPoint: Float = 1f,

    // --- Negative ---
    /** Layer sensitivity balance (≠ 1 = a film balanced for another light, e.g. tungsten). */
    val balance: Rgb = Rgb(1f),
    /**
     * Spectral overlap between the three layers: each layer also sees this share of the other two
     * colours. Positive = softer, more pastel colours; negative = purer, more saturated colours.
     */
    val crosstalk: Float = 0.05f,
    /** Relative contrast of each layer. Differences make colours shift between shadows and highlights. */
    val layerGamma: Rgb = Rgb(1f),
    /** Where each layer's toe starts, in stops below mid grey (negative). Shadows lose that colour first. */
    val toe: Rgb = Rgb(-5f),
    /** Where each layer's shoulder starts, in stops above mid grey. Highlights compress past it. */
    val shoulder: Rgb = Rgb(5f),
    /** Softness of toe and shoulder, in stops. */
    val curveSoftness: Float = 1.2f,
    /** Interlayer (inhibitor) effect: each layer pushes away from the average density. Adds colour depth. */
    val interlayer: Float = 0.1f,

    // --- Print / scan ---
    /** Overall contrast at mid grey (1 = the phone's own contrast). */
    val contrast: Float = 1.1f,
    /** Display value of the deepest black, per channel (tinted, never fully 0). */
    val black: Rgb = Rgb(0.03f),
    /** Display value of paper white. */
    val white: Float = 0.97f,
    /** Display value that mid grey (18 %) prints at. */
    val midGrey: Float = 0.46f,
    /** Lab colour balance at mid grey: multipliers on the printed mid grey (warm, cool…). */
    val labTint: Rgb = Rgb(1f),

    // --- Colour character (perceptual, Oklab) ---
    /** Overall chroma multiplier after printing. */
    val saturation: Float = 1f,
    /** Hue-selective adjustments (skin, skies, foliage…). */
    val hueBands: List<HueBand> = emptyList(),

    // --- Black and white ---
    /** Non-null = black-and-white film: weights of R, G, B in the single layer's sensitivity. */
    val monochrome: Rgb? = null,
    /** Paper tone of a black-and-white print (multipliers, 1 = neutral). */
    val paperTone: Rgb = Rgb(1f),
)

/**
 * A hue-selective adjustment in Oklab. The weight falls off smoothly with hue distance and fades
 * in with chroma, so greys are never touched.
 */
data class HueBand(
    /** Centre of the band, Oklab hue angle in degrees (≈ 30 red, 60 orange/skin, 110 yellow, 142 green, 195 cyan, 264 blue, 330 magenta). */
    val hueDeg: Float,
    /** Half-width in degrees: the weight is 0 at this distance. */
    val widthDeg: Float,
    /** Hue rotation in degrees at the band centre (positive = towards higher hue angles). */
    val shiftDeg: Float = 0f,
    /** Chroma multiplier at the band centre. */
    val chroma: Float = 1f,
    /** Lightness offset (Oklab L, 0…1) at the band centre. */
    val lightness: Float = 0f,
)
