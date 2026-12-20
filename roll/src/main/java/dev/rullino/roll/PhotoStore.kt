package dev.rullino.roll

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Photo files (F-005, F-007): each shot is stored privately (developed photo with EXIF +
 * unprocessed camera JPEG); the developed photo is published to the gallery (album "Rullino")
 * when its roll is developed, or at once in the "Libero" style.
 */
object PhotoStore {
    const val ALBUM = "Rullino"

    /** Shot data copied from the camera JPEG to the developed photo. */
    private val COPIED_TAGS = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_FLASH,
    )

    /** A developed photo kept in app storage, with its original. */
    class Stored(val developed: File, val original: File, val name: String)

    /** Where a published photo ended up. */
    class Published(val uri: String, val location: String)

    /**
     * Stores a shot privately (F-005, F-007): the developed photo with EXIF and the original
     * camera JPEG, both in app storage. Nothing reaches the gallery yet.
     */
    fun storePrivate(
        context: Context,
        photo: Bitmap,
        originalJpeg: ByteArray,
        presetName: String,
        iso: Int,
        appLabel: String,
        folder: String,
    ): Stored {
        val now = Date()
        val name = "RULLINO_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(now)

        val originals = File(context.filesDir, "originals").apply { mkdirs() }
        val original = File(originals, "$name.jpg").apply { writeBytes(originalJpeg) }

        val dir = File(context.filesDir, folder).apply { mkdirs() }
        val developed = File(dir, "$name.jpg")
        developed.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val source = ExifInterface(ByteArrayInputStream(originalJpeg))
        ExifInterface(developed).apply {
            for (tag in COPIED_TAGS) source.getAttribute(tag)?.let { setAttribute(tag, it) }
            if (getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(now))
            }
            setAttribute(ExifInterface.TAG_DATETIME, SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(now))
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            setAttribute(ExifInterface.TAG_SOFTWARE, appLabel)
            setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "Preset: $presetName (ISO $iso)")
            saveAttributes()
        }
        return Stored(developed, original, name)
    }

    /** Copies a privately stored developed photo to the gallery, album [ALBUM]. */
    fun publish(context: Context, developed: File, name: String): Published {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)) {
                "MediaStore insert failed"
            }
            try {
                resolver.openOutputStream(uri).use { out -> developed.inputStream().use { it.copyTo(checkNotNull(out)) } }
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Published(uri.toString(), "Galleria › Pictures/$ALBUM/$name.jpg")
        } else {
            // Android 8–9: no gallery write without storage permission; keep it in app pictures.
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            val file = File(dir, "$name.jpg")
            developed.copyTo(file, overwrite = true)
            Published(file.absolutePath, file.absolutePath)
        }
    }
}
