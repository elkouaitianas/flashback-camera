package dev.rullino.filmengine

import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorAnchorTest {
    private fun encode(lin: DoubleArray): Int {
        fun c(v: Double) = (ToneCurve.linearToSrgb(v.coerceIn(0.0, 1.0).toFloat()) * 255).roundToInt()
        return (0xFF shl 24) or (c(lin[0]) shl 16) or (c(lin[1]) shl 8) or c(lin[2])
    }

    /** Column-major 3×3 applied to a vector. */
    private fun apply(m: DoubleArray, v: DoubleArray) =
        DoubleArray(3) { r -> m[r] * v[0] + m[3 + r] * v[1] + m[6 + r] * v[2] }

    @Test fun recoversExposureAndWhiteBalanceShift() {
        val truth = doubleArrayOf(1.12, 0.03, 0.0, -0.02, 0.96, 0.02, 0.0, 0.01, 0.88)
        val rnd = Random(7)
        val still = IntArray(48 * 64)
        val preview = IntArray(still.size)
        for (i in still.indices) {
            val lin = DoubleArray(3) { 0.02 + 0.6 * rnd.nextDouble() }
            still[i] = encode(lin)
            preview[i] = encode(apply(truth, ColorAnchor.linear(still[i])))
        }
        val r = ColorAnchor.estimate(still, preview)
        assertEquals(ColorAnchor.Method.MATRIX, r.method)
        for (k in 0..8) assertEquals("element $k", truth[k], r.matrix[k].toDouble(), 0.03)
    }

    @Test fun identityWhenNoUsableSamples() {
        val black = IntArray(100) { 0xFF000000.toInt() }
        assertEquals(ColorAnchor.Method.IDENTITY, ColorAnchor.estimate(black, black).method)
    }

    @Test fun identicalImagesGiveNearIdentity() {
        val rnd = Random(3)
        val img = IntArray(2000) { (0xFF shl 24) or rnd.nextInt(30, 220) shl 16 or (rnd.nextInt(30, 220) shl 8) or rnd.nextInt(30, 220) }
        val r = ColorAnchor.estimate(img, img)
        for (k in 0..8) assertEquals(ColorAnchor.IDENTITY[k].toDouble(), r.matrix[k].toDouble(), 0.01)
    }
}
