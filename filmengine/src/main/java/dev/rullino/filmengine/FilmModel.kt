package dev.rullino.filmengine

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The film model (F-011, method A): a clean-room, simplified model of a colour negative and its
 * lab print/scan (D-002). It is a pure colour transform, display sRGB in → display sRGB out.
 * [bakeLut] turns it into the 3D LUT used by both the viewfinder and the photo (D-001).
 *
 * Stages:
 * 1. **Scene**: sRGB → linear, exposure, recovery of the phone's squeezed highlights.
 * 2. **Negative**: three layers with overlapping sensitivities ([FilmStock.crosstalk]). Each has its
 *    own characteristic curve (toe, straight line, shoulder) in stops, then the interlayer effect.
 *    Layers that differ in curve make colours drift between shadows and highlights, as film does.
 * 3. **Print/scan**: an S-shaped print curve per channel. The lab balance is solved so that
 *    mid grey prints neutral (times [FilmStock.labTint]); tinted blacks and paper white.
 * 4. **Character**: perceptual chroma and hue-selective tweaks in Oklab ([HueBand]).
 *
 * Grain, halation, vignette and optics stay in the shader (spatial effects, not colour).
 */
class FilmModel(val stock: FilmStock) {
    private val ev = 2f.pow(stock.exposureEv)
    private val lMax = ToneCurve.srgbToLinear(stock.white)
    private val lMin = FloatArray(3) { ToneCurve.srgbToLinear(stock.black.toArray()[it]) }
    private val greyDensity: FloatArray
    private val slope: Float
    private val offset: FloatArray
    private val whiteNorm: FloatArray

    init {
        require(stock.white > stock.midGrey && stock.black.toArray().all { it < stock.midGrey }) {
            "black < midGrey < white"
        }
        greyDensity = density(FloatArray(3) { MID })
        val tint = stock.labTint.toArray()
        val mid = ToneCurve.srgbToLinear(stock.midGrey)
        // Print-curve slope: d log2(L) / d stop = contrast at mid grey (green channel).
        val s = (mid - lMin[1]) / (lMax - lMin[1])
        slope = stock.contrast * mid * LN2 / ((lMax - lMin[1]) * s * (1f - s))
        // Input white (or the clip point, after the highlight recovery) prints at paper white, per
        // channel, so whites stay clean; anything brighter than the clip point clips. Lab balance: per-channel offset so that mid grey prints at mid × tint.
        val clip = stock.clipPoint
        val whiteY = density(scene(floatArrayOf(clip, clip, clip))).let { d -> FloatArray(3) { d[it] - greyDensity[it] } }
        offset = FloatArray(3)
        whiteNorm = FloatArray(3)
        for (c in 0..2) {
            val target = ((mid * tint[c] - lMin[c]) / (lMax - lMin[c])).coerceIn(0.01f, 0.95f)
            // sigmoid(off) / sigmoid(slope·yWhite + off) grows with off: bisection.
            var lo = -20f
            var hi = 20f
            repeat(60) {
                val m = (lo + hi) / 2f
                if (sigmoid(m) / sigmoid(slope * whiteY[c] + m) < target) lo = m else hi = m
            }
            offset[c] = (lo + hi) / 2f
            whiteNorm[c] = sigmoid(slope * whiteY[c] + offset[c])
        }
    }

    /** Display sRGB (0…1) → display sRGB (0…1). */
    fun apply(display: FloatArray): FloatArray {
        val lin = scene(display)
        val d = density(lin)
        val printed = FloatArray(3) { c ->
            val y = d[c] - greyDensity[c]
            lMin[c] + (lMax - lMin[c]) * min(sigmoid(slope * y + offset[c]) / whiteNorm[c], 1f)
        }
        val out = if (stock.monochrome != null) {
            val tone = stock.paperTone.toArray()
            FloatArray(3) { printed[1] * tone[it] }
        } else {
            character(printed)
        }
        return FloatArray(3) { ToneCurve.linearToSrgb(out[it].coerceIn(0f, 1f)) }
    }

    /**
     * Scene-linear exposure from display values, with the phone's highlight squeeze undone. The
     * expansion is driven by luminance (the phone squeezes brightness, not single channels) and
     * scales all three channels together, so colour ratios (hue, saturation) are kept.
     */
    private fun scene(display: FloatArray): FloatArray {
        val lin = FloatArray(3) { ToneCurve.srgbToLinear(display[it].coerceIn(0f, 1f)) }
        val y = 0.2126f * lin[0] + 0.7152f * lin[1] + 0.0722f * lin[2]
        val gain = ev / max(1f - stock.highlightExpansion * y * y, 0.05f)
        return FloatArray(3) { lin[it] * gain }
    }

    /** Layer densities in stops (0 at mid grey for a neutral layer), after the interlayer effect. */
    private fun density(lin: FloatArray): FloatArray {
        val exposure = layerExposure(lin)
        val g = stock.layerGamma.toArray()
        val toe = stock.toe.toArray()
        val sh = stock.shoulder.toArray()
        val w = stock.curveSoftness
        val d = FloatArray(3) { c ->
            val x = log2(max(exposure[c], 1e-6f) / MID)
            g[c] * (toe[c] + w * softplus((x - toe[c]) / w) - w * softplus((x - sh[c]) / w))
        }
        if (stock.monochrome != null) return floatArrayOf(d[1], d[1], d[1])
        val mean = (d[0] + d[1] + d[2]) / 3f
        return FloatArray(3) { d[it] + stock.interlayer * (d[it] - mean) }
    }

    private fun layerExposure(lin: FloatArray): FloatArray {
        stock.monochrome?.let { m ->
            val w = m.toArray()
            val e = (w[0] * lin[0] + w[1] * lin[1] + w[2] * lin[2]) / (w[0] + w[1] + w[2])
            return floatArrayOf(e, e, e)
        }
        val b = stock.balance.toArray()
        val k = stock.crosstalk
        val e = FloatArray(3) { lin[it] * b[it] }
        return FloatArray(3) { c -> (1f - 2f * k) * e[c] + k * (e[(c + 1) % 3] + e[(c + 2) % 3]) }
    }

    /** Perceptual chroma and hue-selective tweaks, in Oklab. Input/output: linear sRGB. */
    private fun character(lin: FloatArray): FloatArray {
        if (stock.saturation == 1f && stock.hueBands.isEmpty()) return lin
        val lab = Oklab.fromLinear(lin)
        var l = lab[0]
        var c = sqrt(lab[1] * lab[1] + lab[2] * lab[2])
        var h = Math.toDegrees(atan2(lab[2], lab[1]).toDouble()).toFloat()
        // Colour adjustments fade in with chroma: greys and the film's own grey cast stay put.
        // They also fade out near paper white: there the gamut is too thin to push colour into
        // (a bright yellow is almost white), and film desaturates its highlights anyway.
        val highlight = ((l - 0.80f) / 0.18f).coerceIn(0f, 1f)
        val chromaRamp = ((c - CAST_CHROMA) / 0.05f).coerceIn(0f, 1f) * (1f - highlight * highlight * (3f - 2f * highlight))
        c *= 1f + (stock.saturation - 1f) * chromaRamp
        if (chromaRamp > 0f) {
            var dh = 0f
            var dc = 1f
            var dl = 0f
            for (band in stock.hueBands) {
                var dist = kotlin.math.abs(h - band.hueDeg) % 360f
                if (dist > 180f) dist = 360f - dist
                if (dist >= band.widthDeg) continue
                val cw = cos(Math.PI / 2 * dist / band.widthDeg).toFloat()
                val wgt = cw * cw * chromaRamp
                dh += band.shiftDeg * wgt
                dc *= 1f + (band.chroma - 1f) * wgt
                dl += band.lightness * wgt
            }
            h += dh
            c *= dc
            l += dl
        }
        val rad = Math.toRadians(h.toDouble())
        return fitGamut(Oklab.toLinear(floatArrayOf(l, c * cos(rad).toFloat(), c * sin(rad).toFloat())))
    }

    /**
     * Soft gamut compression in linear RGB, along the straight line from the colour to the grey of
     * the same luminance. The sRGB cube is convex, so the in-gamut part of that line is one
     * segment and the result changes smoothly with the input (no jumps, no tone reversals).
     * Colours up to [KNEE] of the way to the gamut edge are untouched; beyond it they are
     * compressed so that even far-out colours land just inside.
     */
    private fun fitGamut(c: FloatArray): FloatArray {
        val y = (0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]).coerceIn(0f, 1f)
        // Largest step t along grey → colour that stays inside the cube (t = 1 is the colour itself).
        var edge = Float.MAX_VALUE
        for (v in c) {
            val d = v - y
            if (d > 1e-7f) edge = min(edge, (1f - y) / d)
            if (d < -1e-7f) edge = min(edge, -y / d)
        }
        if (edge == Float.MAX_VALUE) return FloatArray(3) { y }
        val u = 1f / edge                      // where the colour sits, in units of the edge distance
        if (u <= KNEE) return c
        val compressed = KNEE + (1f - KNEE) * tanh((u - KNEE) / (1f - KNEE))
        val t = compressed / u
        return FloatArray(3) { (y + (c[it] - y) * t).coerceIn(0f, 1f) }
    }

    /**
     * The model baked into a 3D LUT: RGB float triples, red fastest, then green, then blue
     * (`glTexImage3D` layout). Input and output are display sRGB.
     */
    fun bakeLut(size: Int = LUT_SIZE): FloatArray {
        val out = FloatArray(size * size * size * 3)
        var i = 0
        val rgb = FloatArray(3)
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            rgb[0] = r / (size - 1f); rgb[1] = g / (size - 1f); rgb[2] = b / (size - 1f)
            val c = apply(rgb)
            out[i++] = c[0]; out[i++] = c[1]; out[i++] = c[2]
        }
        return out
    }

    companion object {
        const val LUT_SIZE = 49
        private const val MID = 0.18f
        /** Gamut compression starts at this fraction of the distance to the gamut edge. */
        private const val KNEE = 0.6f
        /** Oklab chroma below which a colour counts as a (cast) grey. */
        private const val CAST_CHROMA = 0.025f
        private val LN2 = ln(2f)

        private fun log2(v: Float) = ln(v) / LN2
        private fun sigmoid(t: Float) = 1f / (1f + exp(-t))
        private fun softplus(z: Float) = if (z > 20f) z else ln(1f + exp(z))

        /** Trilinear lookup in a LUT from [bakeLut]: what the GPU does with the 3D texture. */
        fun sample(lut: FloatArray, size: Int, rgb: FloatArray): FloatArray {
            val p = FloatArray(3) { rgb[it].coerceIn(0f, 1f) * (size - 1) }
            val i0 = IntArray(3) { min(floor(p[it]).toInt(), size - 2) }
            val f = FloatArray(3) { p[it] - i0[it] }
            val out = FloatArray(3)
            for (corner in 0 until 8) {
                val dr = corner and 1
                val dg = corner shr 1 and 1
                val db = corner shr 2 and 1
                val wgt = (if (dr == 1) f[0] else 1 - f[0]) * (if (dg == 1) f[1] else 1 - f[1]) *
                    (if (db == 1) f[2] else 1 - f[2])
                val base = (((i0[2] + db) * size + i0[1] + dg) * size + i0[0] + dr) * 3
                for (k in 0..2) out[k] += wgt * lut[base + k]
            }
            return out
        }
    }
}

/** Oklab (Björn Ottosson, 2020, public formulas) for linear sRGB. */
internal object Oklab {
    fun fromLinear(c: FloatArray): FloatArray {
        val l = cbrt(0.4122214708f * c[0] + 0.5363325363f * c[1] + 0.0514459929f * c[2])
        val m = cbrt(0.2119034982f * c[0] + 0.6806995451f * c[1] + 0.1073969566f * c[2])
        val s = cbrt(0.0883024619f * c[0] + 0.2817188376f * c[1] + 0.6299787005f * c[2])
        return floatArrayOf(
            0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
            1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
            0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
        )
    }

    fun toLinear(lab: FloatArray): FloatArray {
        val l = cube(lab[0] + 0.3963377774f * lab[1] + 0.2158037573f * lab[2])
        val m = cube(lab[0] - 0.1055613458f * lab[1] - 0.0638541728f * lab[2])
        val s = cube(lab[0] - 0.0894841775f * lab[1] - 1.2914855480f * lab[2])
        return floatArrayOf(
            4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s,
            -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s,
            -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s,
        )
    }

    private fun cube(v: Float) = v * v * v
}
