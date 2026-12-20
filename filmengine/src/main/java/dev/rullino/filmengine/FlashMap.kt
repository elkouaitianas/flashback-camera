package dev.rullino.filmengine

import kotlin.math.max

/**
 * Flash map (F-008a, option A): how much of each point's light comes from the flash, estimated
 * from a pair of small, upright, effect-free images of the same framing:
 * - the viewfinder frame at the shutter (no flash);
 * - the photo (with flash).
 *
 * Where the flash does not reach, photo / viewfinder is the same everywhere: the exposure
 * difference between the two frames (the base ratio, estimated robustly on the low ratios).
 * The flash share of a point is how far it rises above that: 1 − base · viewfinder / photo.
 *
 * Limit: luminance ratios cannot tell "the flash lit everything a little" from "the photo is a
 * little brighter", so the share is relative to the least flash-lit areas. That is what the
 * disposable look needs (subject vs background); when everything in frame is close to the flash,
 * the map underestimates it and the layer is milder.
 */
object FlashMap {
    /** Percentile of the per-pixel ratios taken as the base ratio (unlit background). */
    const val BASE_PERCENTILE = 0.15
    /** Below this linear luminance a pixel is too dark (noise) to estimate a ratio. */
    const val DARK = 0.004f
    /** Above this linear luminance the photo may be clipped: not used for the base ratio. */
    const val CLIP = 0.9f
    /** Share of the photo's light from the flash above which we say the flash fired. */
    const val DETECTED = 0.08f
    /** Smoothing: two box blurs of this radius (pixels of the small images). */
    const val BLUR_RADIUS = 2

    class Result(
        /** Flash share 0…1 per pixel, rows top-first (bitmap order). */
        val share: FloatArray,
        val width: Int,
        val height: Int,
        /** Photo / viewfinder luminance ratio where only ambient light falls. */
        val baseRatio: Float,
        /** Share of the photo's total light that comes from the flash. */
        val flashFraction: Float,
    ) {
        val detected: Boolean get() = flashFraction > DETECTED

        /** Rows bottom-first, 0…255: ready for a GL_R8 texture sampled in image coordinates. */
        fun toTextureBytes(): ByteArray {
            val out = ByteArray(width * height)
            for (y in 0 until height) for (x in 0 until width) {
                out[(height - 1 - y) * width + x] = Math.round(share[y * width + x] * 255f).toByte()
            }
            return out
        }

        /** Grey ARGB pixels (white = flash light), rows top-first: for display. */
        fun toArgb(): IntArray = IntArray(share.size) {
            val v = Math.round(share[it] * 255f)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    /** [withFlash] = photo, [withoutFlash] = viewfinder; ARGB sRGB pixels, same [w] × [h]. */
    fun estimate(withFlash: IntArray, withoutFlash: IntArray, w: Int, h: Int): Result {
        require(withFlash.size == w * h && withoutFlash.size == w * h)
        val ys = FloatArray(w * h) { luma(withFlash[it]) }
        val yr = FloatArray(w * h) { luma(withoutFlash[it]) }

        val ratios = ArrayList<Float>(w * h)
        for (i in ys.indices) {
            if (ys[i] in DARK..CLIP && yr[i] > DARK) ratios += ys[i] / yr[i]
        }
        val base = if (ratios.isEmpty()) 1f else ratios.sorted()[((ratios.size - 1) * BASE_PERCENTILE).toInt()]

        var share = FloatArray(w * h) { i ->
            if (ys[i] < DARK) 0f else (1f - base * yr[i] / ys[i]).coerceIn(0f, 1f)
        }
        repeat(2) { share = boxBlur(share, w, h, BLUR_RADIUS) }

        var lit = 0.0
        var total = 0.0
        for (i in ys.indices) {
            lit += share[i] * ys[i]
            total += ys[i]
        }
        val fraction = if (total > 0) (lit / total).toFloat() else 0f
        return Result(share, w, h, base, fraction)
    }

    private fun luma(c: Int): Float {
        val r = ToneCurve.srgbToLinear((c shr 16 and 255) / 255f)
        val g = ToneCurve.srgbToLinear((c shr 8 and 255) / 255f)
        val b = ToneCurve.srgbToLinear((c and 255) / 255f)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun boxBlur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (k in max(0, x - r)..minOf(w - 1, x + r)) { s += src[y * w + k]; n++ }
            tmp[y * w + x] = s / n
        }
        val out = FloatArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (k in max(0, y - r)..minOf(h - 1, y + r)) { s += tmp[k * w + x]; n++ }
            out[y * w + x] = s / n
        }
        return out
    }
}

/**
 * "Disposable flash" layer (F-008), applied on the film plane before the film:
 * light from the flash gets brighter and gains a centre hotspot, ambient light drops and keeps
 * a warm cast. Same parameters for every preset (tuned by eye).
 */
object FlashStyle {
    /** Ambient light (background) is darkened by this many stops. */
    const val AMBIENT_DROP_STOPS = 1.5f
    /** Flash light (subject) is brightened by this many stops. */
    const val SUBJECT_GAIN_STOPS = 0.3f
    /** Extra gain at the frame centre on flash light (direct flash hotspot). */
    const val HOTSPOT = 0.25f
    /** Cast of the ambient part (warm tungsten against the neutral flash). */
    val AMBIENT_TINT = Rgb(1.06f, 1.0f, 0.88f)
    /** Viewfinder approximation: generic map = strength · exp(−r² / spread), r in half-heights. */
    const val PREVIEW_STRENGTH = 0.8f
    const val PREVIEW_SPREAD = 0.5f
    /**
     * Viewfinder only: extra stops on the "flash" part, because there the subject has not been
     * lit yet (in the photo the real flash already brightened it).
     */
    const val PREVIEW_SUBJECT_BOOST_STOPS = 1.0f
}

/** Which flash layer a draw uses. */
sealed interface FlashLayer {
    data object None : FlashLayer
    /** Viewfinder: generic centre-weighted map (the flash has not fired yet). */
    data object Preview : FlashLayer
    /**
     * Photo: real flash map from [FlashMap], as a GL_R8 texture in image coordinates.
     * [ambientDropStops]: how much the layer still darkens ambient light; 0 when the camera already
     * did it with a fixed short exposure (F-008b), so the background is not darkened twice.
     */
    class Map(val texture: Int, val ambientDropStops: Float = FlashStyle.AMBIENT_DROP_STOPS) : FlashLayer
}
