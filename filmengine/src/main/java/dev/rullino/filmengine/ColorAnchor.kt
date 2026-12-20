package dev.rullino.filmengine

import kotlin.math.abs

/**
 * Chromatic anchoring (D-001): estimates a global linear-light colour transform that maps the
 * still photo onto the viewfinder frame seen at the shutter, so the photo keeps the colours and
 * exposure the user saw. Applied by the shader before the film effect (`uAnchor`).
 *
 * Inputs are small, aligned, upright images (sRGB-encoded ARGB ints) of the same size.
 */
object ColorAnchor {
    val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    /** IDENTITY: too few usable samples. MISFRAMED: skipped, viewfinder frame and photo do not match. */
    enum class Method { MATRIX, GAINS, IDENTITY, MISFRAMED }

    /** [matrix] is column-major (GLSL mat3): out = M * in. */
    data class Result(val matrix: FloatArray, val method: Method, val samples: Int)

    private const val MIN_SAMPLES = 40
    private const val RIDGE = 0.05

    fun estimate(still: IntArray, preview: IntArray): Result {
        require(still.size == preview.size)
        val s = ArrayList<DoubleArray>()
        val p = ArrayList<DoubleArray>()
        for (i in still.indices) {
            val a = linear(still[i])
            val b = linear(preview[i])
            // Skip clipped and near-black samples: they carry no reliable colour.
            if (a.any { it > 0.85 } || b.any { it > 0.85 }) continue
            if (luma(a) < 0.01 || luma(b) < 0.01) continue
            s += a
            p += b
        }
        if (s.size < MIN_SAMPLES) return Result(IDENTITY.copyOf(), Method.IDENTITY, s.size)

        // Ridge least squares towards identity: rows m_c = (SᵀS + λI)⁻¹ (Sᵀp_c + λ e_c).
        val sts = Array(3) { DoubleArray(3) }
        val stp = Array(3) { DoubleArray(3) }
        for (k in s.indices) for (i in 0..2) for (j in 0..2) {
            sts[i][j] += s[k][i] * s[k][j]
            stp[i][j] += s[k][i] * p[k][j]
        }
        val lambda = RIDGE * (sts[0][0] + sts[1][1] + sts[2][2]) / 3
        for (i in 0..2) { sts[i][i] += lambda; for (c in 0..2) if (i == c) stp[i][c] += lambda }
        val inv = invert3(sts)
        val rows = Array(3) { c -> DoubleArray(3) { i -> (0..2).sumOf { j -> inv?.get(i)?.get(j)?.times(stp[j][c]) ?: 0.0 } } }

        val plausible = inv != null && (0..2).all { c ->
            rows[c][c] in 0.4..2.5 && (0..2).all { i -> i == c || abs(rows[c][i]) < 0.4 }
        }
        if (plausible) {
            // Column-major: element (row c, col i) at [i * 3 + c].
            val m = FloatArray(9) { idx -> rows[idx % 3][idx / 3].toFloat() }
            return Result(m, Method.MATRIX, s.size)
        }
        // Fallback: per-channel gains from the mean ratio.
        val gains = DoubleArray(3) { c -> p.sumOf { it[c] } / s.sumOf { it[c] }.coerceAtLeast(1e-6) }
        if (gains.any { it !in 0.4..2.5 }) return Result(IDENTITY.copyOf(), Method.IDENTITY, s.size)
        return Result(floatArrayOf(gains[0].toFloat(), 0f, 0f, 0f, gains[1].toFloat(), 0f, 0f, 0f, gains[2].toFloat()), Method.GAINS, s.size)
    }

    fun linear(argb: Int) = doubleArrayOf(
        ToneCurve.srgbToLinear((argb shr 16 and 255) / 255f).toDouble(),
        ToneCurve.srgbToLinear((argb shr 8 and 255) / 255f).toDouble(),
        ToneCurve.srgbToLinear((argb and 255) / 255f).toDouble(),
    )

    private fun luma(c: DoubleArray) = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]

    private fun invert3(m: Array<DoubleArray>): Array<DoubleArray>? {
        val det = m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) -
            m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
            m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])
        if (abs(det) < 1e-12) return null
        val r = Array(3) { DoubleArray(3) }
        for (i in 0..2) for (j in 0..2) {
            val a = m[(j + 1) % 3][(i + 1) % 3] * m[(j + 2) % 3][(i + 2) % 3]
            val b = m[(j + 1) % 3][(i + 2) % 3] * m[(j + 2) % 3][(i + 1) % 3]
            r[i][j] = (a - b) / det
        }
        return r
    }
}
