package dev.rullino.filmengine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.opengl.GLES30
import android.os.SystemClock
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Develops a captured photo with the same film shader as the viewfinder (D-001, path B):
 * full resolution, offscreen, on a dedicated thread with its own GL context.
 *
 * Steps: decode the sensor crop → flash map (flash shots) → small grain-free copy → chromatic
 * anchoring against the viewfinder frame (not with flash) → glow (if any) → full-resolution film
 * render → date stamp → consistency metrics (not with flash).
 */
class PhotoProcessor {
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "photo-gl") }
    private var gl: OffscreenGl? = null
    private var renderer: FilmRenderer? = null

    data class Request(
        val jpeg: ByteArray,
        /** Crop chosen by the ViewPort, in the coordinates of the decoded JPEG. */
        val cropRect: Rect,
        /** Clockwise turn that makes the decoded JPEG upright. */
        val rotationDegrees: Int,
        val look: FilmLook,
        val dateStamp: Boolean,
        /** Grain-free, effect-free viewfinder frame at the shutter (small, upright), or null. */
        val viewfinderReference: Bitmap?,
        val seed: Int,
        /** false when the user shoots with the effect switched off (ORIGINALE). */
        val filmEffect: Boolean = true,
        /** Flash fired, from the photo's EXIF; null = unknown (decided from the flash map). */
        val flashFired: Boolean? = false,
        /** Effect-free viewfinder frame at the shutter, [FLASH_MAP_WIDTH] wide, for the flash map. */
        val flashReference: Bitmap? = null,
        /** Flash shot taken with a fixed short exposure (F-008b): ambient already darkened. */
        val flashFixedExposure: Boolean = false,
    )

    data class Result(
        val photo: Bitmap,
        val anchor: ColorAnchor.Result?,
        /** Viewfinder vs photo, both grain-free renders of the film look, with anchoring. */
        val report: ConsistencyMetrics.Report?,
        /** Same comparison without anchoring (shows what anchoring changes). */
        val reportWithoutAnchor: ConsistencyMetrics.Report?,
        val developMillis: Long,
        /** The disposable flash layer was applied. */
        val flashFired: Boolean = false,
        /** Flash map used (null without flash, or when no viewfinder frame was available). */
        val flashMap: FlashMap.Result? = null,
    )

    /** Blocking: call from a background thread. */
    fun develop(request: Request): Result = thread.submit<Result> { developOnGlThread(request) }.get()

    fun release() {
        thread.execute {
            renderer?.release()
            gl?.release()
            renderer = null
            gl = null
        }
        thread.shutdown()
    }

    private fun developOnGlThread(req: Request): Result {
        val start = SystemClock.elapsedRealtime()
        val context = gl ?: OffscreenGl().also { gl = it }
        val film = renderer ?: FilmRenderer(externalInput = false).also { renderer = it }

        // 1. Decode only the ViewPort crop of the JPEG (no extra full-size copy).
        @Suppress("DEPRECATION")
        val decoder = BitmapRegionDecoder.newInstance(req.jpeg, 0, req.jpeg.size, false)
            ?: error("JPEG decoder unavailable")
        val full = Rect(0, 0, decoder.width, decoder.height)
        val crop = if (full.contains(req.cropRect) && !req.cropRect.isEmpty) req.cropRect else full
        val still = decoder.decodeRegion(crop, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        decoder.recycle()
        val bw = still.width
        val bh = still.height
        val swap = req.rotationDegrees % 180 != 0
        val outW = if (swap) bh else bw
        val outH = if (swap) bw else bh
        check(maxOf(outW, outH) <= context.maxTextureSize) { "photo ${outW}x$outH exceeds GPU texture limit" }

        val stillTex = uploadBitmapTexture(still, mipmaps = true)
        still.recycle()
        fun geometry(w: Int, h: Int) = FrameGeometry(bw, bh, req.rotationDegrees, w, h, req.rotationDegrees, flipViewY = true)
        val stMatrix = FrameGeometry.BITMAP_TEXTURE_MATRIX

        // 2. Flash (F-008a): flash map from the viewfinder frame (no flash) and the photo.
        var flashMap: FlashMap.Result? = null
        val flashRef = req.flashReference
        if (req.filmEffect && req.flashFired != false && flashRef != null) {
            val fw = flashRef.width
            val fh = flashRef.height
            if (fh == (fw * outH.toFloat() / outW).roundToInt()) {
                val small = renderToBitmap(fw, fh) {
                    film.draw(stillTex, stMatrix, geometry(fw, fh), req.look, false, req.seed)
                }
                flashMap = FlashMap.estimate(Bitmaps.pixels(small), Bitmaps.pixels(flashRef), fw, fh)
                small.recycle()
            }
        }
        val flashFired = req.filmEffect && (req.flashFired ?: (flashMap?.detected == true))
        if (!flashFired) flashMap = null
        var flashTexture = 0
        val flashLayer: FlashLayer = when {
            !flashFired -> FlashLayer.None
            flashMap != null -> {
                flashTexture = FilmRenderer.createFlashMapTexture(flashMap.width, flashMap.height, flashMap.toTextureBytes())
                // Fixed short exposure (F-008b): the camera already darkened the ambient light.
                FlashLayer.Map(flashTexture, if (req.flashFixedExposure) 0f else FlashStyle.AMBIENT_DROP_STOPS)
            }
            // Flash fired but no viewfinder frame: fall back to the generic map.
            else -> FlashLayer.Preview
        }

        // 3. Small effect-free copy of the photo, same size as the viewfinder reference.
        //    With flash the two differ on purpose: no anchoring, no metrics.
        val ref = req.viewfinderReference
        val smallW = SMALL_WIDTH
        val smallH = (SMALL_WIDTH * outH.toFloat() / outW).roundToInt()
        val comparable = !flashFired && ref != null && ref.width == smallW && ref.height == smallH
        var stillSmall: Bitmap? = null
        if (comparable) {
            stillSmall = renderToBitmap(smallW, smallH) {
                film.draw(stillTex, stMatrix, geometry(smallW, smallH), req.look, false, req.seed)
            }
        }

        // 4. Chromatic anchoring (disabled automatically when not comparable). A badly matched
        //    pair (camera moved between viewfinder frame and photo) would fit wrong colours, so
        //    anchoring is skipped when the framing overlap is too low.
        val anchorFraming = if (comparable) {
            val (dx, dy) = ConsistencyMetrics.bestShift(Bitmaps.pixels(ref!!), Bitmaps.pixels(stillSmall!!), smallW, smallH, smallW / 12)
            (1.0 - abs(dx).toDouble() / smallW) * (1.0 - abs(dy).toDouble() / smallH)
        } else {
            1.0
        }
        val anchor = if (comparable && anchorFraming < ANCHOR_MIN_FRAMING) {
            ColorAnchor.Result(ColorAnchor.IDENTITY.copyOf(), ColorAnchor.Method.MISFRAMED, 0)
        } else if (comparable) {
            val w2 = smallW / 2
            val h2 = smallH / 2
            ColorAnchor.estimate(
                Bitmaps.pixels(Bitmaps.boxDownscale(stillSmall!!, w2, h2)),
                Bitmaps.pixels(Bitmaps.boxDownscale(ref!!, w2, h2)),
            )
        } else {
            null
        }
        val matrix = anchor?.matrix ?: ColorAnchor.IDENTITY

        // 5. Full-resolution film render (glow computed once, at its fixed relative size).
        val target = RenderTarget(outW, outH)
        val fullGeometry = geometry(outW, outH)
        if (req.filmEffect && req.look.hasGlow) film.prepareGlow(stillTex, stMatrix, fullGeometry, req.look, matrix, flashLayer)
        target.render(stripeRows = STRIPE_ROWS) {
            film.draw(stillTex, stMatrix, fullGeometry, req.look, req.filmEffect, req.seed, matrix, prepareGlow = false, flash = flashLayer)
        }
        val photo = target.readBitmap()
        target.release()
        GLES30.glDeleteTextures(2, intArrayOf(stillTex, flashTexture), 0)

        // 6. Date stamp (same relative proportions as the viewfinder overlay).
        if (req.dateStamp && req.filmEffect) DateStamp.draw(photo)

        // 7. Consistency metrics on grain-free renders of the film look.
        var report: ConsistencyMetrics.Report? = null
        var reportRaw: ConsistencyMetrics.Report? = null
        if (comparable) {
            val noGrain = req.look.copy(grainAmount = 0f)
            fun filmSmall(src: Bitmap, m: FloatArray): IntArray {
                val tex = uploadBitmapTexture(src, mipmaps = false)
                val g = FrameGeometry(smallW, smallH, 0, smallW, smallH, 0, flipViewY = true)
                val out = renderToBitmap(smallW, smallH) { film.draw(tex, stMatrix, g, noGrain, req.filmEffect, req.seed, m) }
                GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
                return Bitmaps.pixels(out)
            }
            val seen = filmSmall(ref!!, ColorAnchor.IDENTITY)
            report = ConsistencyMetrics.compare(seen, filmSmall(stillSmall!!, matrix), smallW, smallH)
            reportRaw = ConsistencyMetrics.compare(seen, filmSmall(stillSmall, ColorAnchor.IDENTITY), smallW, smallH)
        }
        return Result(photo, anchor, report, reportRaw, SystemClock.elapsedRealtime() - start, flashFired, flashMap)
    }

    private fun renderToBitmap(w: Int, h: Int, draw: () -> Unit): Bitmap {
        val t = RenderTarget(w, h)
        t.render(draw = draw)
        return t.readBitmap().also { t.release() }
    }

    companion object {
        /** Width of the small images used for anchoring and metrics (height follows the aspect). */
        const val SMALL_WIDTH = 96
        /** Below this framing overlap the viewfinder frame and the photo are not the same picture. */
        const val ANCHOR_MIN_FRAMING = 0.95
        /** Width of the image pair used for the flash map (finer than the metrics images). */
        const val FLASH_MAP_WIDTH = 192
        private const val STRIPE_ROWS = 256
    }
}
