package dev.rullino.filmengine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Burned-in date stamp (an option for every film, M-F011.3). Sizes are fractions of the image, so the viewfinder overlay
 * and the photo look the same.
 */
object DateStamp {
    const val TEXT_SIZE = 0.034f       // of image height
    const val MARGIN_RIGHT = 0.065f    // of image width, to the end of the text
    const val MARGIN_BOTTOM = 0.045f   // of image height, to the baseline
    const val COLOR = 0xFFFF9A3C.toInt()
    const val GLOW = 0xFFFF6A00.toInt()
    const val GLOW_RADIUS = 0.30f      // of text size

    private val format = DateTimeFormatter.ofPattern("''yy  M  d")

    fun text(date: LocalDate = LocalDate.now()): String = date.format(format)

    fun draw(bitmap: Bitmap, date: LocalDate = LocalDate.now()) {
        val h = bitmap.height.toFloat()
        val size = TEXT_SIZE * h
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = size
            color = COLOR
            textAlign = Paint.Align.RIGHT
            setShadowLayer(GLOW_RADIUS * size, 0f, 0f, GLOW)
        }
        Canvas(bitmap).drawText(text(date), bitmap.width * (1 - MARGIN_RIGHT), h * (1 - MARGIN_BOTTOM), paint)
    }
}
