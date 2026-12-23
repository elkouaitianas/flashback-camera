package dev.rullino.filmengine

import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmModelTest {
    private val models = FilmStocks.all.map { FilmModel(it) }

    private fun grey(v: Float) = floatArrayOf(v, v, v)
    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    @Test fun sixFilmsWithUniqueIds() {
        assertEquals(6, FilmStocks.all.size)
        assertEquals(6, FilmStocks.all.map { it.id }.toSet().size)
    }

    @Test fun greyRampIsMonotonic() {
        for (m in models) {
            var prev = -1f
            for (i in 0..255) {
                val y = luma(m.apply(grey(i / 255f)))
                assertTrue("${m.stock.id} not monotonic at $i", y >= prev - 1e-5f)
                prev = y
            }
        }
    }

    @Test fun midGreyPrintsAtMidGreyTimesLabTint() {
        for (m in models) {
            // Display value that is 18 % linear after the film's exposure shift: the film's mid grey.
            val input = 0.18f / Math.pow(2.0, m.stock.exposureEv.toDouble()).toFloat()
            val out = m.apply(grey(ToneCurve.linearToSrgb(input)))
            val tint = if (m.stock.monochrome != null) m.stock.paperTone.toArray() else m.stock.labTint.toArray()
            for (c in 0..2) {
                val expected = ToneCurve.linearToSrgb(ToneCurve.srgbToLinear(m.stock.midGrey) * tint[c])
                // Exposure shifts and the recovery move mid grey a little; the print must stay close.
                assertEquals("${m.stock.id} channel $c", expected, out[c], 0.06f)
            }
        }
    }

    @Test fun whitePrintsAtPaperWhiteAndBlackAtFilmBlack() {
        for (m in models) {
            val white = m.apply(grey(1f))
            val black = m.apply(grey(0f))
            val tone = if (m.stock.monochrome != null) m.stock.paperTone.toArray() else floatArrayOf(1f, 1f, 1f)
            for (c in 0..2) {
                val expectedWhite = ToneCurve.linearToSrgb(ToneCurve.srgbToLinear(m.stock.white) * tone[c])
                assertEquals("${m.stock.id} white $c", expectedWhite, white[c], 0.01f)
                // Blacks may carry the film's cast (layers whose toe starts earlier), but never wash out.
                assertTrue("${m.stock.id} black $c washed out: ${black[c]}", black[c] <= 0.10f)
                assertTrue("${m.stock.id} black $c crushed to 0", black[c] > 0f)
            }
        }
    }

    @Test fun digitalClipsHighlightsWhileFilmRollsThemOff() {
        // Digitale 2000: anything above the clip point is paper white, like a digital sensor.
        val digital = FilmModel(FilmStocks.Digitale)
        val clipped = digital.apply(grey(0.93f))
        for (c in 0..2) assertEquals(1f, clipped[c], 0.002f)
        // Film keeps separation in the same highlights (a shoulder, not a wall).
        val film = FilmModel(FilmStocks.UsaEGetta)
        assertTrue(luma(film.apply(grey(0.98f))) - luma(film.apply(grey(0.88f))) > 0.01f)
    }

    @Test fun blackAndWhiteHasNoColour() {
        val m = FilmModel(FilmStocks.BiancoENero)
        val colours = listOf(floatArrayOf(0.8f, 0.1f, 0.1f), floatArrayOf(0.1f, 0.3f, 0.9f), floatArrayOf(0.9f, 0.7f, 0.5f))
        for (c in colours) {
            val o = m.apply(c)
            // Only the (near neutral) paper tone may tint it.
            assertTrue("not monochrome: ${o.toList()}", max(abs(o[0] - o[1]), abs(o[1] - o[2])) < 0.02f)
        }
    }

    @Test fun blackAndWhiteSeparatesColoursByBrightness() {
        val m = FilmModel(FilmStocks.BiancoENero)
        val yellow = m.apply(floatArrayOf(0.95f, 0.85f, 0.2f))[1]
        val blue = m.apply(floatArrayOf(0.1f, 0.2f, 0.8f))[1]
        assertTrue("yellow $yellow should print lighter than blue $blue", yellow > blue + 0.2f)
    }

    @Test fun outputStaysInGamut() {
        val steps = 12
        for (m in models) for (r in 0..steps) for (g in 0..steps) for (b in 0..steps) {
            val o = m.apply(floatArrayOf(r / steps.toFloat(), g / steps.toFloat(), b / steps.toFloat()))
            for (v in o) assertTrue("${m.stock.id} out of range: $v", v in 0f..1f && !v.isNaN())
        }
    }

    @Test fun hueBandsLeaveGreysAlone() {
        val stock = FilmStocks.UsaEGetta
        val without = FilmModel(stock.copy(hueBands = emptyList(), saturation = 1f))
        val with = FilmModel(stock)
        for (v in listOf(0.1f, 0.3f, 0.5f, 0.8f)) {
            val a = without.apply(grey(v))
            val b = with.apply(grey(v))
            for (c in 0..2) assertEquals(a[c], b[c], 0.004f)
        }
    }

    @Test fun shadowsCarryTheFilmsCast() {
        // Usa e getta: green-cyan shadows; Oro: warm shadows; Notte: cool shadows.
        val dark = grey(0.06f)
        FilmModel(FilmStocks.UsaEGetta).apply(dark).let { assertTrue("Usa e getta shadows ${it.toList()}", it[1] > it[0]) }
        FilmModel(FilmStocks.Oro).apply(dark).let { assertTrue("Oro shadows ${it.toList()}", it[0] > it[2]) }
        FilmModel(FilmStocks.Notte).apply(dark).let { assertTrue("Notte shadows ${it.toList()}", it[2] > it[0]) }
    }

    @Test fun filmsAreClearlyDifferent() {
        // Mean colour difference on a set of everyday colours: each pair of films must differ visibly.
        val samples = listOf(
            floatArrayOf(0.88f, 0.67f, 0.55f), floatArrayOf(0.43f, 0.63f, 0.86f), floatArrayOf(0.25f, 0.39f, 0.17f),
            floatArrayOf(0.78f, 0.16f, 0.16f), floatArrayOf(0.2f, 0.2f, 0.2f), floatArrayOf(0.94f, 0.78f, 0.16f),
        )
        val outs = models.map { m -> samples.map { m.apply(it) } }
        for (i in models.indices) for (j in i + 1 until models.size) {
            val diff = samples.indices.map { k -> (0..2).maxOf { c -> abs(outs[i][k][c] - outs[j][k][c]) } }.average()
            assertTrue("${models[i].stock.id} vs ${models[j].stock.id} too similar: $diff", diff > 0.06)
        }
    }

    @Test fun bakedLutMatchesTheModel() {
        val m = FilmModel(FilmStocks.Oro)
        val size = 9
        val lut = m.bakeLut(size)
        // At the nodes the LUT is exact.
        for (r in listOf(0, 4, 8)) for (g in listOf(0, 3, 8)) for (b in listOf(0, 5, 8)) {
            val rgb = floatArrayOf(r / 8f, g / 8f, b / 8f)
            val o = FilmModel.sample(lut, size, rgb)
            val e = m.apply(rgb)
            for (c in 0..2) assertEquals(e[c], o[c], 1e-5f)
        }
        // Between nodes, the production size stays close to the exact model.
        val full = m.bakeLut()
        val rgb = floatArrayOf(0.61f, 0.47f, 0.33f)
        val o = FilmModel.sample(full, FilmModel.LUT_SIZE, rgb)
        val e = m.apply(rgb)
        for (c in 0..2) assertEquals(e[c], o[c], 0.01f)
    }
}
