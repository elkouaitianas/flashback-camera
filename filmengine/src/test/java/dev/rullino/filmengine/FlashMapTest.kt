package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FlashMapTest {
    private val w = 192
    private val h = 256
    private val scene = FlashScene(w, h)

    /**
     * What the map can measure: the flash share relative to the least flash-lit areas (the base
     * percentile), 1 − (1 − s) / (1 − s_base). Absolute shares cannot be told apart from an
     * exposure difference using luminance ratios alone.
     */
    private val relativeTruth: FloatArray = run {
        val base = scene.truth.sorted()[((scene.truth.size - 1) * FlashMap.BASE_PERCENTILE).toInt()]
        FloatArray(scene.truth.size) { (1f - (1f - scene.truth[it]) / (1f - base)).coerceIn(0f, 1f) }
    }

    private fun meanError(map: FlashMap.Result): Float {
        var e = 0.0
        for (i in map.share.indices) e += abs(map.share[i] - relativeTruth[i])
        return (e / map.share.size).toFloat()
    }

    @Test fun recoversTheFlashShare() {
        val map = FlashMap.estimate(scene.photo(1.0f), scene.viewfinder(1.6f), w, h)
        assertTrue("mean error ${meanError(map)}", meanError(map) < 0.08f)
        assertTrue(map.detected)
        // Person near (mostly flash), wall far (mostly ambient).
        val face = map.share[(0.38f * h).toInt() * w + w / 2]
        val wall = map.share[(0.15f * h).toInt() * w + w / 6]
        assertTrue("face $face", face > 0.7f)
        assertTrue("wall $wall", wall < 0.2f)
    }

    @Test fun doesNotDependOnTheExposureDifference() {
        val a = FlashMap.estimate(scene.photo(0.5f), scene.viewfinder(1.0f), w, h)
        val b = FlashMap.estimate(scene.photo(1.0f), scene.viewfinder(0.4f), w, h)
        var diff = 0.0
        for (i in a.share.indices) diff += abs(a.share[i] - b.share[i])
        assertTrue("mean diff ${diff / a.share.size}", diff / a.share.size < 0.04)
    }

    @Test fun noFlashGivesAnEmptyMap() {
        val map = FlashMap.estimate(scene.photo(0.7f, withFlash = false), scene.viewfinder(1.3f), w, h)
        assertFalse("fraction ${map.flashFraction}", map.detected)
        assertTrue(map.flashFraction < 0.03f)
    }

    @Test fun toleratesASmallShift() {
        val map = FlashMap.estimate(scene.photo(1.0f), scene.viewfinder(1.6f, shiftX = 2), w, h)
        assertTrue("mean error ${meanError(map)}", meanError(map) < 0.12f)
    }

    @Test fun textureBytesAreBottomFirst() {
        val share = FloatArray(4 * 2) { if (it < 4) 1f else 0f }  // top row white
        val r = FlashMap.Result(share, 4, 2, 1f, 0.5f)
        val bytes = r.toTextureBytes()
        assertEquals(0, bytes[0].toInt() and 255)        // bottom row first
        assertEquals(255, bytes[4].toInt() and 255)
    }
}
