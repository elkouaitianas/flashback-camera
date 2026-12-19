package dev.rullino.filmengine

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Synthetic flash/no-flash pair for tests (no photos): a dim warm room with a lamp, a person
 * near the camera (lit by the flash) and a far wall (barely lit, inverse square law).
 * Values are linear light; [encode] turns them into 8-bit sRGB ARGB pixels.
 */
class FlashScene(val w: Int, val h: Int) {
    /** Flash share of the photo's light, exact. */
    val truth = FloatArray(w * h)
    private val albedo = Array(w * h) { FloatArray(3) }
    private val ambient = FloatArray(w * h)
    private val flash = FloatArray(w * h)

    init {
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val u = (x + 0.5f) / w
            val v = (y + 0.5f) / h  // 0 = top
            // Person: head + body ellipses near the centre, 1.5 m; wall 4 m; floor in between.
            val head = sq((u - 0.5f) / 0.13f) + sq((v - 0.38f) / 0.10f) < 1f
            val body = sq((u - 0.5f) / 0.26f) + sq((v - 0.80f) / 0.30f) < 1f
            val floor = v > 0.82f && !body
            val a: FloatArray
            val dist: Float
            when {
                head -> { a = floatArrayOf(0.55f, 0.38f, 0.30f); dist = 1.5f }
                body -> { a = floatArrayOf(0.12f, 0.20f, 0.45f); dist = 1.6f }
                floor -> { a = floatArrayOf(0.30f, 0.22f, 0.15f); dist = 2.5f }
                else -> {
                    val t = 0.42f + 0.06f * sin(u * 40f) * sin(v * 30f)  // patterned wall
                    a = floatArrayOf(t, t * 0.95f, t * 0.85f); dist = 4f
                }
            }
            albedo[i] = a
            // Ambient: dim, plus a lamp glow top-right.
            val lamp = exp(-(sq((u - 0.82f) / 0.10f) + sq((v - 0.18f) / 0.10f)))
            ambient[i] = 0.08f + 0.9f * lamp
            flash[i] = 1.2f / (dist * dist)
            truth[i] = flash[i] / (flash[i] + ambient[i])
        }
    }

    /** Viewfinder (no flash), with its own exposure gain. */
    fun viewfinder(gain: Float, shiftX: Int = 0): IntArray = render(gain, withFlash = false, shiftX = shiftX)

    /** Photo (with flash), with the still's exposure gain. */
    fun photo(gain: Float, withFlash: Boolean = true): IntArray = render(gain, withFlash, 0)

    private fun render(gain: Float, withFlash: Boolean, shiftX: Int): IntArray = IntArray(w * h) { i ->
        val y = i / w
        val x = (i % w - shiftX).coerceIn(0, w - 1)
        val j = y * w + x
        val light = ambient[j] + if (withFlash) flash[j] else 0f
        val a = albedo[j]
        encode(a[0] * light * gain, a[1] * light * gain, a[2] * light * gain)
    }

    companion object {
        private fun sq(v: Float) = v * v

        fun encode(r: Float, g: Float, b: Float): Int {
            fun c(v: Float) = Math.round(ToneCurve.linearToSrgb(max(0f, v).coerceAtMost(1f)) * 255f)
            return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
        }
    }
}
