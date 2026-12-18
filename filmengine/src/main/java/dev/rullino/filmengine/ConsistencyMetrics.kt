package dev.rullino.filmengine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Viewfinder vs photo consistency (P4.3 acceptance metrics): framing offset, mean ΔE2000 and
 * luminance difference in stops, measured on small grain-free renders of the same size.
 */
object ConsistencyMetrics {
    /** Proposed targets (consistency deep dive). */
    const val TARGET_DELTA_E = 2.0
    const val TARGET_STOPS = 1.0 / 6.0
    const val TARGET_FRAMING = 0.98

    data class Report(
        val deltaE: Double,
        val luminanceStops: Double,
        /** Overlap of the two framings in [0,1] (1 = identical), from the best integer shift. */
        val framing: Double,
        val shiftX: Int,
        val shiftY: Int,
    ) {
        val deltaEOk get() = deltaE <= TARGET_DELTA_E
        val luminanceOk get() = abs(luminanceStops) <= TARGET_STOPS
        val framingOk get() = framing >= TARGET_FRAMING
    }

    /** [a] = viewfinder, [b] = photo; ARGB ints, same [w] × [h]. */
    fun compare(a: IntArray, b: IntArray, w: Int, h: Int, maxShift: Int = w / 12): Report {
        require(a.size == w * h && b.size == w * h)
        val (dx, dy) = bestShift(a, b, w, h, maxShift)
        val margin = maxShift
        var de = 0.0
        var ya = 0.0
        var yb = 0.0
        var n = 0
        for (y in margin until h - margin) for (x in margin until w - margin) {
            val pa = a[y * w + x]
            val pb = b[(y + dy) * w + (x + dx)]
            de += deltaE2000(lab(pa), lab(pb))
            ya += lumaLinear(pa)
            yb += lumaLinear(pb)
            n++
        }
        val framing = (1.0 - abs(dx).toDouble() / w) * (1.0 - abs(dy).toDouble() / h)
        return Report(de / n, ln(yb / ya) / ln(2.0), framing, dx, dy)
    }

    /** Integer shift (dx, dy) of [b] that best matches [a], by sum of absolute luma differences. */
    fun bestShift(a: IntArray, b: IntArray, w: Int, h: Int, maxShift: Int): Pair<Int, Int> {
        val la = DoubleArray(a.size) { lumaLinear(a[it]).pow(1 / 2.2) }
        val lb = DoubleArray(b.size) { lumaLinear(b[it]).pow(1 / 2.2) }
        var best = Double.MAX_VALUE
        var bx = 0
        var by = 0
        for (dy in -maxShift..maxShift) for (dx in -maxShift..maxShift) {
            var sum = 0.0
            var n = 0
            for (y in maxShift until h - maxShift) for (x in maxShift until w - maxShift) {
                sum += abs(la[y * w + x] - lb[(y + dy) * w + (x + dx)])
                n++
            }
            // Slight preference for no shift, so flat images do not drift.
            val cost = sum / n + 1e-4 * (abs(dx) + abs(dy))
            if (cost < best) { best = cost; bx = dx; by = dy }
        }
        return bx to by
    }

    fun lumaLinear(argb: Int): Double {
        val c = ColorAnchor.linear(argb)
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
    }

    /** sRGB (D65) → CIE L*a*b*. */
    fun lab(argb: Int): DoubleArray {
        val (r, g, b) = ColorAnchor.linear(argb).toList()
        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
        val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883
        fun f(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116
        return doubleArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }

    /** CIEDE2000 colour difference (Sharma, Wu, Dalal 2005). */
    fun deltaE2000(l1: DoubleArray, l2: DoubleArray): Double {
        val (L1, a1, b1) = l1.toList()
        val (L2, a2, b2) = l2.toList()
        val c1 = hypot(a1, b1)
        val c2 = hypot(a2, b2)
        val cm = (c1 + c2) / 2
        val g = 0.5 * (1 - sqrt(cm.pow(7) / (cm.pow(7) + 25.0.pow(7))))
        val a1p = (1 + g) * a1
        val a2p = (1 + g) * a2
        val c1p = hypot(a1p, b1)
        val c2p = hypot(a2p, b2)
        fun hue(b: Double, a: Double): Double {
            if (a == 0.0 && b == 0.0) return 0.0
            val h = Math.toDegrees(atan2(b, a))
            return if (h < 0) h + 360 else h
        }
        val h1p = hue(b1, a1p)
        val h2p = hue(b2, a2p)
        val dL = L2 - L1
        val dC = c2p - c1p
        var dh = 0.0
        if (c1p * c2p != 0.0) {
            dh = h2p - h1p
            if (dh > 180) dh -= 360 else if (dh < -180) dh += 360
        }
        val dH = 2 * sqrt(c1p * c2p) * sin(Math.toRadians(dh / 2))
        val lm = (L1 + L2) / 2
        val cpm = (c1p + c2p) / 2
        var hm = h1p + h2p
        if (c1p * c2p != 0.0) {
            hm = if (abs(h1p - h2p) <= 180) hm / 2 else if (h1p + h2p < 360) (hm + 360) / 2 else (hm - 360) / 2
        }
        val t = 1 - 0.17 * cos(Math.toRadians(hm - 30)) + 0.24 * cos(Math.toRadians(2 * hm)) +
            0.32 * cos(Math.toRadians(3 * hm + 6)) - 0.20 * cos(Math.toRadians(4 * hm - 63))
        val dTheta = 30 * exp(-((hm - 275) / 25).pow(2))
        val rc = 2 * sqrt(cpm.pow(7) / (cpm.pow(7) + 25.0.pow(7)))
        val sl = 1 + 0.015 * (lm - 50).pow(2) / sqrt(20 + (lm - 50).pow(2))
        val sc = 1 + 0.045 * cpm
        val sh = 1 + 0.015 * cpm * t
        val rt = -sin(Math.toRadians(2 * dTheta)) * rc
        return sqrt((dL / sl).pow(2) + (dC / sc).pow(2) + (dH / sh).pow(2) + rt * (dC / sc) * (dH / sh))
    }
}
