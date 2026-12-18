package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProceduralLutTest {
    private val recipe = FilmPresets.Compatta.look.lut!!

    @Test fun neutralRecipeIsIdentity() {
        val table = ProceduralLut.generate(LutRecipe())
        val n = ProceduralLut.SIZE
        var i = 0
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            for (v in intArrayOf(r, g, b)) {
                assertEquals(Math.round(v * 255f / (n - 1)), table[i++].toInt() and 255)
            }
        }
    }

    @Test fun greysAreUntouched() {
        for (i in 0..20) {
            val v = i / 20f
            val out = ProceduralLut.transform(floatArrayOf(v, v, v), recipe)
            for (c in out) assertEquals(v, c, 1e-5f)
        }
    }

    @Test fun transformIsContinuous() {
        // Small input steps give small output steps everywhere (no hue wrap-around jumps).
        val step = 1f / 64
        var worst = 0f
        for (r in 0..64) for (g in 0..64) for (b in 0..64) {
            val c = floatArrayOf(r * step, g * step, b * step)
            val o = ProceduralLut.transform(c, recipe)
            for (axis in 0..2) {
                if (c[axis] + step > 1f) continue
                val d = c.copyOf().also { it[axis] += step }
                val od = ProceduralLut.transform(d, recipe)
                for (k in 0..2) worst = maxOf(worst, abs(od[k] - o[k]))
            }
        }
        assertTrue("max output step $worst for input step $step", worst < 4 * step)
    }

    @Test fun greensAreMutedAndShiftedTowardYellow() {
        val green = floatArrayOf(0.25f, 0.6f, 0.25f)
        val out = ProceduralLut.transform(green, recipe)
        assertTrue(out.max() - out.min() < 0.35f * 0.8f)  // less chroma
        assertTrue(out[0] - out[2] > 0.005f)               // hue toward yellow: red above blue
    }

    @Test fun sampleMatchesTransformAtNodesAndBetween() {
        val table = ProceduralLut.generate(recipe)
        var worst = 0f
        for (i in 0..40) {
            val c = floatArrayOf((i * 7 % 41) / 40f, (i * 13 % 41) / 40f, i / 40f)
            val a = ProceduralLut.sample(table, c)
            val b = ProceduralLut.transform(c, recipe)
            for (k in 0..2) worst = maxOf(worst, abs(a[k] - b[k]))
        }
        assertTrue("LUT interpolation error $worst", worst < 0.02f)
    }
}
