package dev.rullino.filmengine

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class ConsistencyMetricsTest {
    private fun de(a: DoubleArray, b: DoubleArray) = ConsistencyMetrics.deltaE2000(a, b)

    @Test fun deltaE2000MatchesSharmaReferencePairs() {
        // Sharma, Wu, Dalal (2005), test data pairs 1, 7, 17, 25.
        assertEquals(2.0425, de(doubleArrayOf(50.0, 2.6772, -79.7751), doubleArrayOf(50.0, 0.0, -82.7485)), 1e-4)
        assertEquals(2.3669, de(doubleArrayOf(50.0, 0.0, 0.0), doubleArrayOf(50.0, -1.0, 2.0)), 1e-4)
        assertEquals(27.1492, de(doubleArrayOf(50.0, 2.5, 0.0), doubleArrayOf(73.0, 25.0, -18.0)), 1e-4)
        assertEquals(1.2644, de(doubleArrayOf(60.2574, -34.0099, 36.2677), doubleArrayOf(60.4626, -34.1751, 39.4387)), 1e-4)
    }

    private fun pattern(w: Int, h: Int, seed: Int): IntArray {
        val rnd = Random(seed)
        val cells = Array(h / 4 + 2) { IntArray(w / 4 + 2) { rnd.nextInt(20, 235) } }
        return IntArray(w * h) { i ->
            val v = cells[i / w / 4][i % w / 4]
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    @Test fun identicalImagesArePerfect() {
        val a = pattern(96, 128, 1)
        val r = ConsistencyMetrics.compare(a, a, 96, 128)
        assertEquals(0.0, r.deltaE, 1e-9)
        assertEquals(0.0, r.luminanceStops, 1e-9)
        assertEquals(1.0, r.framing, 1e-9)
    }

    @Test fun detectsFramingShift() {
        val w = 96
        val h = 128
        val a = pattern(w, h, 2)
        // b shows the scene moved by (+3, -2): b(x, y) = a(x - 3, y + 2).
        val b = IntArray(w * h) { i ->
            val x = (i % w - 3).coerceIn(0, w - 1)
            val y = (i / w + 2).coerceIn(0, h - 1)
            a[y * w + x]
        }
        val r = ConsistencyMetrics.compare(a, b, w, h)
        assertEquals(3, r.shiftX)
        assertEquals(-2, r.shiftY)
        assertEquals(0.0, r.deltaE, 1e-9)
    }

    @Test fun luminanceInStops() {
        val a = IntArray(96 * 128) { 0xFF767676.toInt() }   // ~18% grey
        val lin = ToneCurve.srgbToLinear(0x76 / 255f) * 2
        val v = (ToneCurve.linearToSrgb(lin) * 255).toInt()
        val b = IntArray(a.size) { (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        assertEquals(1.0, ConsistencyMetrics.compare(a, b, 96, 128).luminanceStops, 0.03)
    }
}
