package dev.rullino.roll

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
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
 * Saves a shot (F-007): the developed photo goes to the gallery (album "Rullino") with EXIF;
 * the unprocessed camera JPEG stays private in app storage.
 *
 * P4.3 (provisional, approved): photos are saved at once. The lab wait (F-005) arrives in P4.4.
 */
object PhotoStore {
    const val ALBUM = "Rullino"

    class Saved(val galleryUri: Uri?, val location: String, val original: File)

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

    fun save(
        context: Context,
        photo: Bitmap,
        originalJpeg: ByteArray,
        presetName: String,
        iso: Int,
        appLabel: String,
    ): Saved {
        val now = Date()
        val name = "RULLINO_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(now)

        // Original, private (F-007).
        val originals = File(context.filesDir, "originals").apply { mkdirs() }
        val original = File(originals, "$name.jpg").apply { writeBytes(originalJpeg) }

        // Developed photo with EXIF, written to a temp file first.
        val temp = File(context.cacheDir, "$name.jpg")
        temp.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val source = ExifInterface(ByteArrayInputStream(originalJpeg))
        ExifInterface(temp).apply {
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

        try {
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
                resolver.openOutputStream(uri).use { out -> temp.inputStream().use { it.copyTo(checkNotNull(out)) } }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Saved(uri, "Galleria › Pictures/$ALBUM/$name.jpg", original)
            } else {
                // Android 8–9: no gallery write without storage permission; keep it in app pictures.
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                val file = File(dir, "$name.jpg")
                temp.copyTo(file, overwrite = true)
                Saved(null, file.absolutePath, original)
            }
        } finally {
            temp.delete()
        }
    }
}
