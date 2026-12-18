package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmPresetsTest {
    private fun grey(v: Float) = floatArrayOf(v, v, v)

    @Test fun sevenPresetsWithUniqueIds() {
        // The six of F-003 plus "Compatta" (F-010).
        assertEquals(7, FilmPresets.all.size)
        assertEquals(7, FilmPresets.all.map { it.id }.toSet().size)
        assertEquals(FilmPresets.UsaEGetta, FilmPresets.byId("unknown"))
    }

    @Test fun onlyAnni90HasDateStampByDefault() {
        assertEquals(listOf("anni_90"), FilmPresets.all.filter { it.dateStamp }.map { it.id })
    }

    @Test fun greyRampIsMonotonicAndInRange() {
        for (p in FilmPresets.all) {
            val prev = FloatArray(3) { -1f }
            for (i in 0..255) {
                val out = FilmColorReference.apply(grey(i / 255f), 0f, p.look)
                for (c in 0..2) {
                    assertTrue("${p.id} ch$c not monotonic at $i", out[c] >= prev[c] - 1e-6f)
                    assertTrue("${p.id} out of range", out[c] in 0f..1f)
                    prev[c] = out[c]
                }
            }
        }
    }

    @Test fun greysKeepAMildCast() {
        // A film cast is wanted, but neutral greys must not turn into a strong colour.
        for (p in FilmPresets.all) for (v in listOf(0.2f, 0.46f, 0.8f)) {
            val out = FilmColorReference.apply(grey(v), 0f, p.look)
            val spread = out.max() - out.min()
            assertTrue("${p.id} grey $v cast too strong: $spread", spread < 0.08f)
        }
    }

    @Test fun midGreyStaysMidTone() {
        for (p in FilmPresets.all) {
            val y = FilmColorReference.apply(grey(0.46f), 0f, p.look).average()
            assertTrue("${p.id} mid grey -> $y", y in 0.38..0.56)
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
        val fast = FilmPresets.UsaEGetta.look   // ISO 800
        val slow = FilmPresets.Dorato.look      // ISO 200
        assertTrue(fast.grainCellsPerHeight < slow.grainCellsPerHeight)
        assertTrue(fast.grainAmount > slow.grainAmount)
    }

    @Test fun onlyCompattaUsesGlowDistortionAndLut() {
        val special = FilmPresets.all.filter { it.look.hasGlow || it.look.distortion != 0f || it.look.lut != null }
        assertEquals(listOf("compatta"), special.map { it.id })
    }

    @Test fun compattaMutesGreensButKeepsSkin() {
        val look = FilmPresets.Compatta.look
        val noLut = look.copy(lut = null)
        fun chroma(c: FloatArray) = c.max() - c.min()
        val foliage = floatArrayOf(0.30f, 0.50f, 0.20f)
        assertTrue(chroma(FilmColorReference.apply(foliage, 0f, look)) < chroma(FilmColorReference.apply(foliage, 0f, noLut)) - 0.03f)
        val skin = floatArrayOf(0.78f, 0.58f, 0.48f)
        val a = FilmColorReference.apply(skin, 0f, look)
        val b = FilmColorReference.apply(skin, 0f, noLut)
        for (c in 0..2) assertEquals(b[c], a[c], 1.5f / 255f)
    }
}
