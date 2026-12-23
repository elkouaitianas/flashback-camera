package dev.rullino.filmengine

/**
 * The six films of F-011a (with F-011b: Digitale 2000 replaces Ritratto), draft 3 for the offline contact sheets (pushed far apart after PO feedback) (F-011, step 2).
 * Names are provisional and descriptive (P-001): each one is inspired by a family of films,
 * not a copy of a trademarked product.
 */
object FilmStocks {
    /**
     * Disposable camera, ISO 800, made for the flash. Strong crossover: cyan-green shadows, warm
     * yellow-orange highlights; punchy contrast; hot reds and yellows; greens pushed toward teal.
     */
    val UsaEGetta = FilmStock(
        id = "usa_e_getta", displayName = "Usa e getta", iso = 800,
        crosstalk = 0.02f, layerGamma = Rgb(1.10f, 1.0f, 0.86f),
        toe = Rgb(-4.6f, -4.2f, -4.3f), shoulder = Rgb(4.0f, 4.4f, 4.2f), interlayer = 0.15f,
        contrast = 1.32f, black = Rgb(0.02f, 0.04f, 0.04f), white = 0.96f,
        labTint = Rgb(1.02f, 1.04f, 0.90f), saturation = 1.12f,
        hueBands = listOf(
            HueBand(hueDeg = 30f, widthDeg = 35f, chroma = 1.2f),                    // hot reds
            HueBand(hueDeg = 100f, widthDeg = 35f, shiftDeg = -6f, chroma = 1.2f),   // yellows
            HueBand(hueDeg = 142f, widthDeg = 50f, shiftDeg = 22f, chroma = 0.85f),  // greens → teal
            HueBand(hueDeg = 255f, widthDeg = 45f, shiftDeg = -18f, chroma = 0.9f),  // blues → cyan
        ),
    )

    /**
     * Warm consumer film, ISO 200: everything golden. Amber mids, honey skin, strong yellows and
     * oranges, blues turned toward a soft cyan, creamy highlights.
     */
    val Oro = FilmStock(
        id = "oro", displayName = "Oro", iso = 200,
        exposureEv = 0.15f, crosstalk = 0.04f, layerGamma = Rgb(1.04f, 1.0f, 0.92f),
        toe = Rgb(-4.4f, -4.7f, -5.0f), interlayer = 0.12f,
        contrast = 1.08f, black = Rgb(0.035f, 0.025f, 0.015f), white = 0.965f,
        labTint = Rgb(1.12f, 1.03f, 0.80f), saturation = 1.05f,
        hueBands = listOf(
            HueBand(hueDeg = 70f, widthDeg = 50f, shiftDeg = -6f, chroma = 1.25f),    // orange/yellow glow
            HueBand(hueDeg = 142f, widthDeg = 45f, shiftDeg = -15f, chroma = 0.9f),   // greens → olive
            HueBand(hueDeg = 255f, widthDeg = 55f, shiftDeg = -20f, chroma = 0.7f),   // blues → soft cyan
        ),
    )

    /**
     * Not a film: an early-2000s compact digital camera (F-011b, replaces Ritratto). Cool, clean
     * white balance; contrasty, glossy colours (saturated blues and reds, yellow-greens, pinkish
     * skin); clean black shadows; highlights that clip hard instead of rolling off.
     * Oversharpening, digital noise and the harsh flash belong to the shader (step 3).
     */
    val Digitale = FilmStock(
        id = "digitale", displayName = "Digitale 2000", iso = 200,
        exposureEv = 0.1f, highlightExpansion = 0f, clipPoint = 0.9f,
        crosstalk = -0.03f, toe = Rgb(-6f), shoulder = Rgb(8f), curveSoftness = 0.8f, interlayer = 0f,
        contrast = 1.25f, black = Rgb(0.01f, 0.01f, 0.014f), white = 1.0f, midGrey = 0.48f,
        labTint = Rgb(0.96f, 1.0f, 1.06f), saturation = 1.15f,
        hueBands = listOf(
            HueBand(hueDeg = 50f, widthDeg = 35f, shiftDeg = -8f, chroma = 1.05f),    // pinkish skin
            HueBand(hueDeg = 130f, widthDeg = 45f, shiftDeg = -12f, chroma = 1.15f),  // yellow-greens
            HueBand(hueDeg = 255f, widthDeg = 50f, shiftDeg = -4f, chroma = 1.2f),    // glossy blues
        ),
    )

    /**
     * Slide film, ISO 100: dramatic. Very high contrast, inky blacks, dense saturated colours,
     * deep cobalt skies, rich reds; a touch cool.
     */
    val Diapositiva = FilmStock(
        id = "diapositiva", displayName = "Diapositiva", iso = 100,
        exposureEv = -0.35f, highlightExpansion = 0.6f,
        crosstalk = -0.02f, toe = Rgb(-3.0f), shoulder = Rgb(3.2f), curveSoftness = 0.9f, interlayer = 0.2f,
        contrast = 1.6f, black = Rgb(0.008f, 0.008f, 0.014f), white = 0.98f, midGrey = 0.42f,
        labTint = Rgb(0.98f, 1.0f, 1.05f), saturation = 1.2f,
        hueBands = listOf(
            HueBand(hueDeg = 255f, widthDeg = 50f, shiftDeg = -5f, chroma = 1.12f, lightness = -0.03f), // deep skies
            HueBand(hueDeg = 30f, widthDeg = 35f, chroma = 1.15f),                                       // rich reds
            HueBand(hueDeg = 142f, widthDeg = 40f, chroma = 1.15f, lightness = -0.02f),                  // deep greens
        ),
    )

    /**
     * Night film, ISO 800, balanced for artificial light: a clear teal-blue cast, cyan shadows,
     * while lamps and warm lights stay orange. The red halos come from the shader (step 3).
     */
    val Notte = FilmStock(
        id = "notte", displayName = "Notte", iso = 800,
        exposureEv = 0.2f, crosstalk = 0.04f, layerGamma = Rgb(1.08f, 1.0f, 0.95f),
        toe = Rgb(-4.8f, -4.4f, -4.3f), interlayer = 0.15f,
        contrast = 1.15f, black = Rgb(0.015f, 0.035f, 0.05f), white = 0.96f,
        labTint = Rgb(0.86f, 1.0f, 1.16f), saturation = 1.05f,
        hueBands = listOf(
            HueBand(hueDeg = 60f, widthDeg = 40f, chroma = 1.35f, lightness = 0.02f), // lamps stay orange
            HueBand(hueDeg = 30f, widthDeg = 30f, chroma = 1.2f),                     // neon reds
            HueBand(hueDeg = 195f, widthDeg = 60f, shiftDeg = 8f, chroma = 1.25f),    // teal
        ),
    )

    /**
     * Black and white, ISO 400, with a red-filter response: darker skies, bright skin, strong
     * contrast, full blacks, slightly warm paper.
     */
    val BiancoENero = FilmStock(
        id = "bianco_e_nero", displayName = "Bianco e nero", iso = 400,
        monochrome = Rgb(0.55f, 0.38f, 0.07f), toe = Rgb(-3.8f), shoulder = Rgb(4.2f),
        contrast = 1.5f, black = Rgb(0.012f), white = 0.97f, midGrey = 0.45f,
        paperTone = Rgb(1.0f, 0.985f, 0.95f),
    )

    val all = listOf(UsaEGetta, Oro, Digitale, Diapositiva, Notte, BiancoENero)
}
