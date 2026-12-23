package dev.rullino.filmengine

/**
 * The six films of F-011a, first draft for the offline contact sheets (F-011, step 2).
 * Names are provisional and descriptive (P-001): each one is inspired by a family of films,
 * not a copy of a trademarked product.
 */
object FilmStocks {
    /** Disposable camera, ISO 800, made for the flash: green-cyan shadows, full colours. */
    val UsaEGetta = FilmStock(
        id = "usa_e_getta", displayName = "Usa e getta", iso = 800,
        crosstalk = 0.04f, layerGamma = Rgb(0.96f, 1.0f, 1.04f),
        toe = Rgb(-4.8f, -4.3f, -4.4f), shoulder = Rgb(4.2f, 4.6f, 4.4f), interlayer = 0.08f,
        contrast = 1.18f, black = Rgb(0.025f, 0.042f, 0.038f), white = 0.96f,
        labTint = Rgb(1.03f, 1.0f, 0.95f), saturation = 1.04f,
        hueBands = listOf(
            HueBand(hueDeg = 30f, widthDeg = 35f, chroma = 1.12f),               // reds pop
            HueBand(hueDeg = 142f, widthDeg = 45f, shiftDeg = 8f, chroma = 0.92f), // greens toward teal
        ),
    )

    /** Warm consumer film, ISO 200: golden skin, strong yellows and reds, restrained blues. */
    val Oro = FilmStock(
        id = "oro", displayName = "Oro", iso = 200,
        crosstalk = 0.05f, layerGamma = Rgb(1.03f, 1.0f, 0.94f),
        toe = Rgb(-4.4f, -4.7f, -5.0f), interlayer = 0.15f,
        contrast = 1.12f, black = Rgb(0.028f, 0.022f, 0.017f), white = 0.97f,
        labTint = Rgb(1.06f, 1.01f, 0.89f), saturation = 1.02f,
        hueBands = listOf(
            HueBand(hueDeg = 75f, widthDeg = 45f, shiftDeg = -4f, chroma = 1.15f), // orange/yellow glow
            HueBand(hueDeg = 264f, widthDeg = 50f, shiftDeg = -10f, chroma = 0.85f), // blues toward cyan, softer
        ),
    )

    /** Portrait film, ISO 400: soft contrast, pastel colours, faithful skin, highlights that hold. */
    val Ritratto = FilmStock(
        id = "ritratto", displayName = "Ritratto", iso = 400,
        crosstalk = 0.06f, toe = Rgb(-5.0f), shoulder = Rgb(6f), interlayer = 0.05f,
        contrast = 0.98f, black = Rgb(0.03f, 0.029f, 0.032f), white = 0.97f, midGrey = 0.47f,
        labTint = Rgb(1.02f, 1.0f, 0.98f), saturation = 0.92f,
        hueBands = listOf(
            HueBand(hueDeg = 55f, widthDeg = 30f, chroma = 1.05f, lightness = 0.01f), // gentle skin
            HueBand(hueDeg = 142f, widthDeg = 45f, chroma = 0.85f),
        ),
    )

    /** Slide film, ISO 100: deep blacks, high contrast, saturated colours, intense blue skies. */
    val Diapositiva = FilmStock(
        id = "diapositiva", displayName = "Diapositiva", iso = 100,
        exposureEv = -0.2f, highlightExpansion = 0.6f,
        crosstalk = 0.0f, toe = Rgb(-3.2f), shoulder = Rgb(3.4f), curveSoftness = 1.0f, interlayer = 0.06f,
        contrast = 1.3f, black = Rgb(0.012f, 0.012f, 0.02f), white = 0.98f, midGrey = 0.44f,
        labTint = Rgb(1.0f, 1.0f, 1.02f), saturation = 0.97f,
        hueBands = listOf(
            HueBand(hueDeg = 255f, widthDeg = 45f, shiftDeg = 4f, chroma = 1.2f, lightness = -0.02f), // deep blue skies
            HueBand(hueDeg = 142f, widthDeg = 40f, chroma = 1.08f),
        ),
    )

    /**
     * Night film, ISO 800, balanced for artificial light: cool by day, cyan shadows, warm lights.
     * The red halos around lights come from the shader's halation (step 3).
     */
    val Notte = FilmStock(
        id = "notte", displayName = "Notte", iso = 800,
        balance = Rgb(0.86f, 0.97f, 1.18f), crosstalk = 0.06f, layerGamma = Rgb(1.04f, 1.0f, 0.97f),
        toe = Rgb(-4.8f, -4.4f, -4.3f), interlayer = 0.12f,
        contrast = 1.12f, black = Rgb(0.018f, 0.03f, 0.04f), white = 0.96f,
        labTint = Rgb(0.98f, 1.0f, 1.04f), saturation = 0.98f,
        hueBands = listOf(
            HueBand(hueDeg = 60f, widthDeg = 40f, chroma = 1.1f),                  // warm lights stay warm
            HueBand(hueDeg = 195f, widthDeg = 50f, shiftDeg = 6f, chroma = 1.1f),  // teal
        ),
    )

    /** Black and white, ISO 400: marked grain (shader), full blacks, rich mid tones. */
    val BiancoENero = FilmStock(
        id = "bianco_e_nero", displayName = "Bianco e nero", iso = 400,
        monochrome = Rgb(0.34f, 0.54f, 0.12f), toe = Rgb(-4.0f), shoulder = Rgb(4.4f),
        contrast = 1.3f, black = Rgb(0.02f), white = 0.97f, midGrey = 0.45f,
        paperTone = Rgb(1.0f, 0.99f, 0.975f),
    )

    val all = listOf(UsaEGetta, Oro, Ritratto, Diapositiva, Notte, BiancoENero)
}
