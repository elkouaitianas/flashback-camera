package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneCurveTest {
    private val look = FilmPresets.UsaEGetta.look

    private fun curve(lin: Float, pivot: Float = look.pivot.g, lift: Float = look.blackLift.g) =
        ToneCurve.apply(lin, look.contrast, pivot, lift, look.white)

    @Test fun endpointsMapToLiftAndWhite() {
        assertEquals(look.blackLift.g, curve(0f), 1e-4f)
        assertEquals(look.white, curve(1f), 1e-4f)
    }

    @Test fun midGreyStaysNearDisplayMidGrey() {
        // sRGB encodes 18% grey at ~0.46; the v0 curve keeps it within ±0.05
        // (the look's exposure offset then brings it closer).
        assertEquals(0.46f, curve(0.18f), 0.05f)
    }

    @Test fun curveIsMonotonic() {
        var prev = -1f
        for (i in 0..1000) {
            val y = curve(i / 1000f)
            assertTrue("not monotonic at $i", y >= prev)
            prev = y
        }
    }

    @Test fun lowerPivotBrightensChannel() {
        // Red pivot < blue pivot gives the warm cast of Usa e getta.
        assertTrue(curve(0.18f, look.pivot.r) > curve(0.18f, look.pivot.b))
    }

    @Test fun srgbRoundTrip() {
        for (i in 0..100) {
            val v = i / 100f
            assertEquals(v, ToneCurve.linearToSrgb(ToneCurve.srgbToLinear(v)), 1e-5f)
        }
    }
}
