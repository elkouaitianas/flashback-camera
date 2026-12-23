package dev.rullino.app

import android.content.Context
import android.graphics.Bitmap
import dev.rullino.camera.FilmCamera
import dev.rullino.camera.FilmViewfinderView
import dev.rullino.filmengine.ColorAnchor
import dev.rullino.filmengine.ConsistencyMetrics
import dev.rullino.filmengine.FilmPreset
import dev.rullino.filmengine.PhotoProcessor
import dev.rullino.roll.RollEntity
import dev.rullino.roll.RollRepository
import dev.rullino.roll.RollStyle
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the comparison screen shows for the last shot (small images only). */
data class ShotResult(
    val seen: Bitmap?,
    val photoPreview: Bitmap,
    val photoWidth: Int,
    val photoHeight: Int,
    val presetName: String,
    val filmEffect: Boolean,
    val anchor: ColorAnchor.Result?,
    val report: ConsistencyMetrics.Report?,
    val reportWithoutAnchor: ConsistencyMetrics.Report?,
    val developMillis: Long,
    /** Gallery place, or a note that the photo stays private until the roll is developed. */
    val savedAt: String,
    /** The disposable flash layer was applied. */
    val flashFired: Boolean = false,
    /** How we know: EXIF of the photo, or the flash map (EXIF missing). */
    val flashFromExif: Boolean = false,
    /** Flash map (white = flash light), small, for display. */
    val flashMap: Bitmap? = null,
    /** Share of the photo's light that came from the flash. */
    val flashFraction: Float = 0f,
    /** How the flash shot was exposed (F-008b), null without flash. */
    val flashExposure: FilmCamera.FlashExposure? = null,
    /** Sharpening / noise reduction the phone reports for the photo (M-F011.3), when known. */
    val processing: String? = null,
    /** Frames exposed on the roll after this shot. */
    val exposed: Int = 0,
    /** Style of the roll the frame went to: only "Libero" may show the photo at once. */
    val rollStyle: RollStyle = RollStyle.DISPOSABLE,
    /** The roll closed because this frame filled it (lab started), or null. */
    val closedRoll: RollEntity? = null,
)

private suspend fun FilmViewfinderView.awaitSnapshot(): FilmViewfinderView.Snapshot? =
    suspendCancellableCoroutine { cont -> snapshot { cont.resume(it) } }

/**
 * One shot: viewfinder snapshot → capture (AE/AWB locked unless the flash fires) → develop with
 * the film shader (anchored to the snapshot; with flash, flash map instead) → stored on [roll],
 * private until the roll is developed ("Libero": in the gallery at once).
 */
suspend fun takeShot(
    context: Context,
    camera: FilmCamera,
    viewfinder: FilmViewfinderView,
    processor: PhotoProcessor,
    preset: FilmPreset,
    filmEffect: Boolean,
    dateStamp: Boolean,
    repository: RollRepository,
    roll: RollEntity,
): ShotResult {
    // The GL thread does not run while paused: never wait more than a second for the snapshot.
    val snapshot = withTimeoutOrNull(1000) { viewfinder.awaitSnapshot() }
    val still = camera.capture()
    val developed = withContext(Dispatchers.Default) {
        processor.develop(
            PhotoProcessor.Request(
                jpeg = still.jpeg,
                cropRect = still.cropRect,
                rotationDegrees = still.rotationDegrees,
                look = preset.look,
                dateStamp = dateStamp,
                viewfinderReference = snapshot?.reference,
                seed = Random.nextInt(1, Int.MAX_VALUE),
                filmEffect = filmEffect,
                flashFired = still.flashFired,
                flashReference = snapshot?.flashReference,
                flashFixedExposure = still.flashExposure?.fixed == true,
            ),
        )
    }
    val photo = developed.photo
    return withContext(Dispatchers.IO) {
        val previewW = 384
        // Display only: a filtered scale is enough (and avoids reading 12 MP into the heap).
        val preview = Bitmap.createScaledBitmap(photo, previewW, (previewW * photo.height.toFloat() / photo.width).roundToInt(), true)
        var result = ShotResult(
            seen = snapshot?.seen,
            photoPreview = preview,
            photoWidth = photo.width,
            photoHeight = photo.height,
            presetName = preset.displayName,
            filmEffect = filmEffect,
            anchor = developed.anchor,
            report = developed.report,
            reportWithoutAnchor = developed.reportWithoutAnchor,
            developMillis = developed.developMillis,
            savedAt = "",
            flashFired = developed.flashFired,
            flashFromExif = still.flashFired != null && still.flashExposure?.fixed != true,
            flashMap = developed.flashMap?.let { Bitmap.createBitmap(it.toArgb(), it.width, it.height, Bitmap.Config.ARGB_8888) },
            flashFraction = developed.flashMap?.flashFraction ?: 0f,
            flashExposure = still.flashExposure,
            processing = still.processing,
        )
        val added = try {
            repository.addFrame(
                roll, photo, still.jpeg, preset.displayName, preset.iso,
                appLabel = "Rullino (provvisorio) ${BuildConfigInfo.versionName(context)}",
                flashFired = developed.flashFired,
                notes = shotNotes(result),
                presetId = preset.id,
            )
        } finally {
            photo.recycle()
        }
        result = result.copy(
            savedAt = added.frame.galleryLocation
                ?: if (added.roll.style == RollStyle.DISPOSABLE) "privata fino allo sviluppo del rullino" else "privata",
            exposed = added.exposed,
            rollStyle = added.roll.style,
            closedRoll = added.closed,
        )
        result
    }
}

object BuildConfigInfo {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
}
