package dev.rullino.filmengine

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Writes a synthetic flash/no-flash pair and the flash map estimated by [FlashMap] to
 * `build/flash/`, for `tools/shader_preview/flash_sheet.py` (renders the real flash layer).
 */
class FlashExportTest {
    @Test fun exportFlashCase() {
        val dir = File("build/flash").apply { mkdirs() }
        val big = FlashScene(600, 800)
        ppm(big.viewfinder(1.6f), 600, 800, File(dir, "viewfinder.ppm"))
        ppm(big.photo(1.0f), 600, 800, File(dir, "photo.ppm"))
        val w = PhotoProcessor.FLASH_MAP_WIDTH
        val h = w * 4 / 3
        val small = FlashScene(w, h)
        val map = FlashMap.estimate(small.photo(1.0f), small.viewfinder(1.6f), w, h)
        ppm(map.toArgb(), w, h, File(dir, "map.ppm"))
        File(dir, "style.json").writeText(
            """{"ambientDropStops": ${FlashStyle.AMBIENT_DROP_STOPS}, "subjectGainStops": ${FlashStyle.SUBJECT_GAIN_STOPS}, """ +
                """"hotspot": ${FlashStyle.HOTSPOT}, "ambientTint": [${FlashStyle.AMBIENT_TINT.r}, ${FlashStyle.AMBIENT_TINT.g}, ${FlashStyle.AMBIENT_TINT.b}], """ +
                """"previewBoostStops": ${FlashStyle.PREVIEW_SUBJECT_BOOST_STOPS}, "previewStrength": ${FlashStyle.PREVIEW_STRENGTH}, "previewSpread": ${FlashStyle.PREVIEW_SPREAD}, "flashFraction": ${map.flashFraction}}""",
        )
        assertTrue(map.detected)
    }

    /** Binary PPM (no image libraries on the Android unit-test classpath). */
    private fun ppm(px: IntArray, w: Int, h: Int, f: File) {
        val header = "P6\n$w $h\n255\n".toByteArray()
        val body = ByteArray(w * h * 3)
        for (i in px.indices) {
            body[i * 3] = (px[i] shr 16).toByte(); body[i * 3 + 1] = (px[i] shr 8).toByte(); body[i * 3 + 2] = px[i].toByte()
        }
        f.writeBytes(header + body)
    }
}
