package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmPresetsTest {
    private fun grey(v: Float) = floatArrayOf(v, v, v)

    @Test fun sixPresetsOnePerFilm() {
        // F-011a with F-011b: Usa e getta, Oro, Digitale 2000, Diapositiva, Notte, Bianco e nero.
        assertEquals(listOf("usa_e_getta", "oro", "digitale", "diapositiva", "notte", "bianco_e_nero"), FilmPresets.all.map { it.id })
        assertEquals(FilmStocks.all, FilmPresets.all.map { it.look.stock })
    }

    @Test fun removedPresetsFallBackToUsaEGetta() {
        // Rolls loaded with a pre-F-011 preset continue with Usa e getta.
        for (old in listOf("dorato", "ritratto", "vivido", "verde", "anni_90", "compatta", null)) {
            assertEquals(FilmPresets.UsaEGetta, FilmPresets.byId(old))
        }
    }

    @Test fun oldRollsKeepTheirFilmName() {
        assertEquals("Dorato", FilmPresets.nameOf("dorato"))
        assertEquals("Anni '90", FilmPresets.nameOf("anni_90"))
        assertEquals("Diapositiva", FilmPresets.nameOf("diapositiva"))
        assertEquals("Usa e getta", FilmPresets.nameOf("mai_esistito"))
    }

    @Test fun referenceMatchesTheFilmModelAtTheCentre() {
        // Without vignette (centre) and anchoring, the pipeline is exactly the film LUT.
        for (p in FilmPresets.all) {
            val model = FilmModel(p.look.stock)
            for (c in listOf(grey(0.2f), grey(0.6f), floatArrayOf(0.8f, 0.4f, 0.3f), floatArrayOf(0.2f, 0.5f, 0.8f))) {
                val ref = FilmColorReference.apply(c, 0f, p.look)
                val exact = model.apply(c)
                for (k in 0..2) assertEquals("${p.id} $k", exact[k], ref[k], 0.012f)
            }
        }
    }

    @Test fun greyRampIsMonotonicAndInRange() {
        for (p in FilmPresets.all) {
            var prev = -1f
            for (i in 0..255) {
                val out = FilmColorReference.apply(grey(i / 255f), 0f, p.look)
                val y = 0.2126f * out[0] + 0.7152f * out[1] + 0.0722f * out[2]
                assertTrue("${p.id} not monotonic at $i", y >= prev - 1e-4f)
                for (v in out) assertTrue("${p.id} out of range", v in 0f..1f)
                prev = y
            }
        }
    }

    @Test fun vignetteDarkensCorners() {
        for (p in FilmPresets.all.filter { it.look.vignetteK > 0f }) {
            val centre = FilmColorReference.apply(grey(0.6f), 0f, p.look).average()
            val corner = FilmColorReference.apply(grey(0.6f), 1.5625f, p.look).average()
            assertTrue(p.id, corner < centre)
        }
    }

    @Test fun fasterFilmHasCoarserGrain() {
        val fast = FilmPresets.UsaEGetta.look      // ISO 800
        val slow = FilmPresets.Diapositiva.look    // ISO 100
        assertTrue(fast.grainCellsPerHeight < slow.grainCellsPerHeight)
        assertTrue(fast.grainAmount > slow.grainAmount)
    }

    @Test fun onlyDigitaleIsDigital() {
        // Sharpening and shadow noise belong to the digital compact; films have grain in the mid tones.
        val digital = FilmPresets.all.filter { it.look.sharpenAmount > 0f || it.look.grainShadowBias > 0f }
        assertEquals(listOf("digitale"), digital.map { it.id })
    }

    @Test fun notteHasTheStrongestHalation() {
        val notte = FilmPresets.Notte.look.halationAmount
        for (p in FilmPresets.all.filter { it != FilmPresets.Notte }) assertTrue(p.id, p.look.halationAmount < notte)
    }

    @Test fun blackAndWhiteGrainIsMonochrome() {
        assertEquals(0f, FilmPresets.BiancoENero.look.grainChroma)
    }
}
