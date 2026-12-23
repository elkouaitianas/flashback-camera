package dev.rullino.filmengine

import java.io.File
import java.util.Locale
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Exports each film's baked LUT as a `.cube` file for the offline contact sheets (F-011, step 2).
 * This is a tool, not a check: it runs only when asked, so normal test runs skip it.
 *
 * ```
 * ./gradlew :filmengine:testDebugUnitTest --tests '*LookSheetExportTest*' -Plookdev.out=build/lookdev
 * python3 tools/lookdev/contact_sheet.py build/lookdev tools/lookdev/photos [more photo folders]
 * ```
 *
 * The LUT is exactly what the GPU will sample (same model, same size), so the sheets show the
 * same colours as the phone, apart from grain, halation and vignette.
 */
class LookSheetExportTest {

    @Test fun exportLuts() {
        val outArg = System.getProperty("lookdev.out")
        assumeTrue("lookdev.out not set", outArg != null)
        val out = File(outArg!!).let { if (it.isAbsolute) it else File(File(System.getProperty("user.dir")).parentFile, outArg) }
        out.mkdirs()
        val index = StringBuilder()
        for (stock in FilmStocks.all) {
            val size = FilmModel.LUT_SIZE
            val lut = FilmModel(stock).bakeLut(size)
            val sb = StringBuilder("TITLE \"${stock.displayName}\"\nLUT_3D_SIZE $size\n")
            for (i in lut.indices step 3) {
                sb.append(String.format(Locale.ROOT, "%.6f %.6f %.6f\n", lut[i], lut[i + 1], lut[i + 2]))
            }
            File(out, "${stock.id}.cube").writeText(sb.toString())
            index.append("${stock.id}\t${stock.displayName}\t${stock.iso}\n")
        }
        File(out, "films.tsv").writeText(index.toString())
    }
}
