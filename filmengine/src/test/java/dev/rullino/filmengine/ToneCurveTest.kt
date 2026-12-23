package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Test

class ToneCurveTest {
    @Test fun srgbRoundTrip() {
        for (i in 0..100) {
            val v = i / 100f
            assertEquals(v, ToneCurve.linearToSrgb(ToneCurve.srgbToLinear(v)), 1e-5f)
        }
    }

    @Test fun midGreyEncodesNear046() {
        assertEquals(0.4613f, ToneCurve.linearToSrgb(0.18f), 1e-3f)
    }
}
