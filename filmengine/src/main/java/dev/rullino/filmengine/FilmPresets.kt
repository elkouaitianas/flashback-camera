package dev.rullino.filmengine

/**
 * A preset as the user sees it: a film ([FilmStock], colour and tone) plus its spatial look
 * (optics, glow, grain). F-011a/F-011b: six presets. Names are provisional and descriptive
 * (P-001): each is inspired by a family of films or cameras, not a copy of a trademarked product.
 */
data class FilmPreset(val look: FilmLook) {
    val id: String get() = look.stock.id
    val displayName: String get() = look.stock.displayName
    val iso: Int get() = look.stock.iso
}

object FilmPresets {
    /** Disposable camera: cheap soft lens with CA and vignette, coarse colour grain, some glow. */
    val UsaEGetta = FilmPreset(
        FilmLook(
            stock = FilmStocks.UsaEGetta,
            chromaticAberration = 0.004f, edgeSoftness = 0.006f, vignetteK = 0.26f, distortion = 0.02f,
            glowThreshold = 0.6f, halationAmount = 0.45f, bloomAmount = 0.12f,
            grainAmount = 0.06f, grainCellsPerHeight = 560f, grainChroma = 0.30f,
        ),
    )

    /** Warm ISO 200 film in a decent compact: fine grain, gentle vignette, a little warm glow. */
    val Oro = FilmPreset(
        FilmLook(
            stock = FilmStocks.Oro,
            chromaticAberration = 0.0015f, edgeSoftness = 0.002f, vignetteK = 0.12f,
            glowThreshold = 0.65f, halationAmount = 0.2f, bloomAmount = 0.1f,
            grainAmount = 0.03f, grainCellsPerHeight = 950f, grainChroma = 0.20f,
        ),
    )

    /** Early-2000s digital compact (F-011b): oversharpened, shadow noise with colour blotches, no grain. */
    val Digitale = FilmPreset(
        FilmLook(
            stock = FilmStocks.Digitale,
            chromaticAberration = 0.0012f, vignetteK = 0.04f,
            sharpenAmount = 0.9f, sharpenRadius = 0.0008f,
            grainAmount = 0.035f, grainCellsPerHeight = 1100f, grainChroma = 0.8f, grainShadowBias = 1f,
        ),
    )

    /** Slide film, ISO 100: very fine grain, clean optics, a touch of vignette. */
    val Diapositiva = FilmPreset(
        FilmLook(
            stock = FilmStocks.Diapositiva,
            chromaticAberration = 0.0015f, edgeSoftness = 0.001f, vignetteK = 0.15f,
            grainAmount = 0.02f, grainCellsPerHeight = 1200f, grainChroma = 0.15f,
        ),
    )

    /** Night film, ISO 800: strong red halation around lights, bloom, marked grain. */
    val Notte = FilmPreset(
        FilmLook(
            stock = FilmStocks.Notte,
            chromaticAberration = 0.002f, edgeSoftness = 0.003f, vignetteK = 0.18f,
            glowThreshold = 0.5f, halationAmount = 1.0f, bloomAmount = 0.3f, glowRadius = 1.3f,
            grainAmount = 0.06f, grainCellsPerHeight = 600f, grainChroma = 0.35f,
        ),
    )

    /** Black and white, ISO 400: marked monochrome grain, vignette. */
    val BiancoENero = FilmPreset(
        FilmLook(
            stock = FilmStocks.BiancoENero,
            chromaticAberration = 0.001f, edgeSoftness = 0.002f, vignetteK = 0.18f,
            grainAmount = 0.065f, grainCellsPerHeight = 650f, grainChroma = 0f,
        ),
    )

    val all = listOf(UsaEGetta, Oro, Digitale, Diapositiva, Notte, BiancoENero)

    /** Unknown ids (presets removed in F-011, e.g. on an old roll) fall back to Usa e getta. */
    fun byId(id: String?): FilmPreset = all.firstOrNull { it.id == id } ?: UsaEGetta

    /** Names of the presets removed in F-011, so old rolls still show the film they were shot on. */
    private val removedNames = mapOf(
        "dorato" to "Dorato", "ritratto" to "Ritratto", "vivido" to "Vivido",
        "verde" to "Verde", "anni_90" to "Anni '90", "compatta" to "Compatta",
    )

    /** Display name of the film a roll was loaded with, including removed presets. */
    fun nameOf(id: String?): String = all.firstOrNull { it.id == id }?.displayName ?: removedNames[id] ?: UsaEGetta.displayName
}
