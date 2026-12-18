package dev.rullino.filmengine

/**
 * The curated presets: the six of F-003 plus "Compatta" (F-010, P4.F1). Names are provisional and descriptive (P-001); each preset
 * is inspired by a film family, not a copy of a trademarked product.
 *
 * P4.2: hand-tuned parameters (M-P4.2). Calibration with LUTs comes later (D-003, Q-08).
 */
data class FilmPreset(
    val id: String,
    val displayName: String,
    val iso: Int,
    val look: FilmLook,
    /** Burned-in date stamp (Anni '90 only by default, F-006). */
    val dateStamp: Boolean = false,
)

object FilmPresets {
    // Lab signatures shared by several presets.
    private val frontierShadows = Rgb(-0.012f, 0.004f, 0.010f)   // cool cyan-green shadows
    private val frontierHighlights = Rgb(0.006f, 0.004f, -0.008f)
    private val noritsuShadows = Rgb(0.008f, -0.002f, -0.004f)   // warm, neutral shadows
    private val noritsuHighlights = Rgb(0.008f, 0.004f, -0.010f)

    val UsaEGetta = FilmPreset(
        id = "usa_e_getta", displayName = "Usa e getta", iso = 800,
        look = FilmLook(
            chromaticAberration = 0.004f, edgeSoftness = 0.006f, vignetteK = 0.22f,
            exposureEv = -0.15f, wbGain = Rgb(1.04f, 1.0f, 0.95f), saturation = 1.08f,
            contrast = 0.75f, pivot = Rgb(0.47f, 0.55f, 0.67f),
            blackLift = Rgb(0.030f, 0.040f, 0.045f), white = 0.97f,
            shadowTint = frontierShadows, highlightTint = frontierHighlights,
            grainAmount = 0.055f, grainCellsPerHeight = 600f, grainChroma = 0.30f,
        ),
    )

    val Dorato = FilmPreset(
        id = "dorato", displayName = "Dorato", iso = 200,
        look = FilmLook(
            chromaticAberration = 0.0015f, edgeSoftness = 0.002f, vignetteK = 0.12f,
            exposureEv = -0.1f, wbGain = Rgb(1.045f, 1.0f, 0.935f), saturation = 1.14f,
            contrast = 0.78f, pivot = Rgb(0.49f, 0.55f, 0.64f),
            blackLift = Rgb(0.032f, 0.030f, 0.028f), white = 0.97f,
            shadowTint = noritsuShadows, highlightTint = Rgb(0.010f, 0.006f, -0.012f),
            grainAmount = 0.030f, grainCellsPerHeight = 950f, grainChroma = 0.20f,
        ),
    )

    val Ritratto = FilmPreset(
        id = "ritratto", displayName = "Ritratto", iso = 400,
        look = FilmLook(
            chromaticAberration = 0.0005f, edgeSoftness = 0f, vignetteK = 0.06f,
            exposureEv = 0.0f, wbGain = Rgb(1.02f, 1.0f, 0.97f), saturation = 0.92f,
            contrast = 0.64f, pivot = Rgb(0.50f, 0.52f, 0.56f),
            blackLift = Rgb(0.035f, 0.034f, 0.036f), white = 0.98f,
            shadowTint = noritsuShadows, highlightTint = noritsuHighlights,
            grainAmount = 0.028f, grainCellsPerHeight = 850f, grainChroma = 0.15f,
        ),
    )

    val Vivido = FilmPreset(
        id = "vivido", displayName = "Vivido", iso = 400,
        look = FilmLook(
            chromaticAberration = 0.002f, edgeSoftness = 0.003f, vignetteK = 0.14f,
            exposureEv = -0.1f, wbGain = Rgb(1.03f, 1.0f, 0.96f), saturation = 1.28f,
            contrast = 0.84f, pivot = Rgb(0.50f, 0.56f, 0.62f),
            blackLift = Rgb(0.028f, 0.030f, 0.034f), white = 0.97f,
            shadowTint = frontierShadows, highlightTint = frontierHighlights,
            grainAmount = 0.040f, grainCellsPerHeight = 750f, grainChroma = 0.25f,
        ),
    )

    val Verde = FilmPreset(
        id = "verde", displayName = "Verde", iso = 400,
        look = FilmLook(
            chromaticAberration = 0.002f, edgeSoftness = 0.003f, vignetteK = 0.14f,
            exposureEv = -0.1f, wbGain = Rgb(0.98f, 1.02f, 1.0f), saturation = 1.10f,
            contrast = 0.80f, pivot = Rgb(0.58f, 0.51f, 0.56f),
            blackLift = Rgb(0.028f, 0.036f, 0.037f), white = 0.97f,
            shadowTint = Rgb(-0.010f, 0.007f, 0.004f), highlightTint = Rgb(0.004f, -0.002f, 0.0f),
            grainAmount = 0.042f, grainCellsPerHeight = 750f, grainChroma = 0.25f,
        ),
    )

    val Anni90 = FilmPreset(
        id = "anni_90", displayName = "Anni '90", iso = 400, dateStamp = true,
        look = FilmLook(
            chromaticAberration = 0.003f, edgeSoftness = 0.004f, vignetteK = 0.20f,
            exposureEv = -0.05f, wbGain = Rgb(1.05f, 0.98f, 0.94f), saturation = 0.86f,
            contrast = 0.62f, pivot = Rgb(0.48f, 0.55f, 0.64f),
            blackLift = Rgb(0.075f, 0.060f, 0.062f), white = 0.93f,
            shadowTint = frontierShadows, highlightTint = Rgb(0.012f, 0.006f, -0.014f),
            grainAmount = 0.050f, grainCellsPerHeight = 650f, grainChroma = 0.35f,
        ),
    )

    /**
     * Cheap 35 mm compact on ISO 400 film (F-010): wide soft lens with strong vignette and
     * barrel distortion, glowing highlights (halation + bloom), midtone contrast, creamy whites,
     * cool/violet shadows, warm skin, muted greens (procedural LUT).
     */
    val Compatta = FilmPreset(
        id = "compatta", displayName = "Compatta", iso = 400,
        look = FilmLook(
            chromaticAberration = 0.004f, edgeSoftness = 0.008f, vignetteK = 0.30f, distortion = 0.05f,
            exposureEv = -0.1f, wbGain = Rgb(1.035f, 1.0f, 0.96f), saturation = 1.0f,
            contrast = 0.86f, pivot = Rgb(0.50f, 0.56f, 0.62f),
            blackLift = Rgb(0.034f, 0.030f, 0.046f), white = 0.95f,
            glowThreshold = 0.5f, halationAmount = 1.0f, bloomAmount = 0.3f, glowRadius = 1.3f,
            lut = LutRecipe(greenSaturation = 0.62f, greenHueShiftDeg = -10f),
            shadowTint = Rgb(0.002f, -0.006f, 0.012f), highlightTint = Rgb(0.010f, 0.006f, -0.006f),
            grainAmount = 0.050f, grainCellsPerHeight = 720f, grainChroma = 0.30f,
        ),
    )

    val all = listOf(UsaEGetta, Dorato, Ritratto, Vivido, Verde, Anni90, Compatta)

    fun byId(id: String?): FilmPreset = all.firstOrNull { it.id == id } ?: UsaEGetta
}
