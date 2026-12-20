package dev.rullino.roll

import android.content.Context
import android.graphics.Bitmap
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Rolls and frames (P4.4a): loading a roll, adding shots, closing it, the lab wait and the
 * publication to the gallery. One instance per process; all writes are serialized.
 */
class RollRepository internal constructor(
    context: Context,
    database: RollDatabase,
    /** Copies a developed photo to the gallery; replaceable in tests. */
    private val publisher: (Context, File, String) -> PhotoStore.Published = PhotoStore::publish,
) {
    private val app = context.applicationContext
    private val dao = database.rolls()
    private val lock = Mutex()

    fun observeRolls(): Flow<List<RollWithFrames>> = dao.observeRolls()
    fun observeLoadedRoll(): Flow<RollEntity?> = dao.observeLoadedRoll()
    fun observeFrameCount(rollId: Long): Flow<Int> = dao.observeFrameCount(rollId)

    /** The loaded roll, loading a new one with [presetId] if there is none. */
    suspend fun ensureLoaded(presetId: String, style: RollStyle, capacity: Int): RollEntity = lock.withLock {
        dao.loadedRoll() ?: RollEntity(presetId = presetId, style = style, capacity = capacity, loadedAt = System.currentTimeMillis())
            .let { it.copy(id = dao.insertRoll(it)) }
    }

    /**
     * Changes the film of the loaded roll. Returns false when the rules forbid it
     * ("Usa e getta" after the first frame).
     */
    suspend fun changePreset(presetId: String, style: RollStyle, capacity: Int): Boolean = lock.withLock {
        val roll = dao.loadedRoll() ?: return@withLock true
        val exposed = dao.frameCount(roll.id)
        if (!RollRules.canChangePreset(roll.style, exposed)) return@withLock false
        // An empty roll also takes the current style and length (settings may have changed).
        dao.updateRoll(if (exposed == 0) roll.copy(presetId = presetId, style = style, capacity = capacity) else roll.copy(presetId = presetId))
        true
    }

    /** Lab duration used when a roll closes by itself (last frame exposed). Set from the settings. */
    @Volatile var defaultLab: LabDuration = LabDuration.ONE_HOUR

    /**
     * [roll]: where the frame went (may differ from the roll passed to [addFrame]);
     * [closed]: the roll was full and has been closed (lab started, or developed for "Libero").
     */
    class Added(val frame: FrameEntity, val roll: RollEntity, val exposed: Int, val closed: RollEntity? = null)

    /**
     * Stores a developed shot. The frame goes to [roll] if it is still loaded and not full,
     * otherwise to the loaded roll (a new one if needed): a shot that ends after the roll was
     * closed is never lost. [presetId] is the film the photo was developed with; on an empty
     * roll it becomes the roll's film. "Libero" publishes at once (a failure is retried when the
     * roll is developed). When the frame fills the roll, the roll is closed with [defaultLab].
     */
    suspend fun addFrame(
        roll: RollEntity,
        photo: Bitmap,
        originalJpeg: ByteArray,
        presetName: String,
        iso: Int,
        appLabel: String,
        flashFired: Boolean,
        notes: String,
        presetId: String = roll.presetId,
    ): Added {
        val added = withContext(Dispatchers.IO) { lock.withLock {
            var target = dao.roll(roll.id)?.takeIf { it.status == RollStatus.LOADED && !RollRules.isFull(dao.frameCount(it.id), it.capacity) }
                ?: dao.loadedRoll()?.takeIf { !RollRules.isFull(dao.frameCount(it.id), it.capacity) }
                ?: RollEntity(presetId = presetId, style = roll.style, capacity = roll.capacity, loadedAt = System.currentTimeMillis())
                    .let { it.copy(id = dao.insertRoll(it)) }
            val exposedBefore = dao.frameCount(target.id)
            if (exposedBefore == 0 && target.presetId != presetId) {
                // The film actually used wins on an empty roll (the strip may have changed mid-shot).
                target = target.copy(presetId = presetId).also { dao.updateRoll(it) }
            }
            val stored = PhotoStore.storePrivate(app, photo, originalJpeg, presetName, iso, appLabel, "rolls/${target.id}")
            val number = exposedBefore + 1
            var frame = FrameEntity(
                rollId = target.id, number = number, takenAt = System.currentTimeMillis(),
                presetId = presetId, presetName = presetName, flashFired = flashFired,
                privatePath = stored.developed.absolutePath, originalPath = stored.original.absolutePath, notes = notes,
            )
            frame = frame.copy(id = dao.insertFrame(frame))
            if (target.style == RollStyle.FREE) frame = runCatching { publishFrame(frame) }.getOrDefault(frame)
            Added(frame, target, number)
        } }
        if (!RollRules.isFull(added.exposed, added.roll.capacity)) return added
        return Added(added.frame, added.roll, added.exposed, close(added.roll.id, defaultLab))
    }

    /**
     * Closes the loaded roll ("roll finished" or "Sviluppa ora"). "Usa e getta" goes to the lab
     * for [duration]; "Libero" is developed at once. Returns the closed roll.
     */
    suspend fun close(rollId: Long, duration: LabDuration): RollEntity? {
        val closed = lock.withLock {
            val roll = dao.roll(rollId) ?: return null
            if (roll.status != RollStatus.LOADED) return roll
            val now = System.currentTimeMillis()
            val readyAt = RollRules.readyAt(roll.style, now, duration)
            roll.copy(status = RollStatus.LAB, closedAt = now, readyAt = readyAt).also { dao.updateRoll(it) }
        }
        val delay = RollRules.remaining(System.currentTimeMillis(), closed.readyAt ?: 0L)
        if (delay == 0L) {
            // Immediate: develop now; if that fails, WorkManager retries shortly.
            if (runCatching { completeLab(rollId) }.isFailure) scheduleLab(rollId, RETRY_DELAY_MS)
        } else {
            scheduleLab(rollId, delay)
        }
        return dao.roll(rollId)
    }

    private fun scheduleLab(rollId: Long, delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<LabWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putLong(LabWorker.KEY_ROLL, rollId).build())
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork("lab-$rollId", ExistingWorkPolicy.KEEP, request)
    }

    /**
     * End of the lab: publishes every frame of the roll and marks it developed. Safe to call
     * twice (frames already published are skipped). Returns the number of photos now in the
     * gallery, or null when the roll was not in the lab.
     */
    suspend fun completeLab(rollId: Long): Int? = withContext(Dispatchers.IO) { lock.withLock {
        val roll = dao.roll(rollId) ?: return@withContext null
        if (roll.status != RollStatus.LAB) return@withContext null
        val frames = dao.frames(rollId).map { if (it.galleryUri == null) publishFrame(it) else it }
        dao.updateRoll(roll.copy(status = RollStatus.DEVELOPED, developedAt = System.currentTimeMillis()))
        // Frames whose private photo is missing are not counted as developed photos.
        frames.count { it.galleryUri != null }
    } }

    /**
     * Safety net when the app opens: a full roll left loaded (process killed before closing) is
     * closed, and rolls whose lab time is over are developed now.
     */
    suspend fun completeOverdue(): List<Pair<Long, Int>> {
        dao.loadedRoll()?.let { if (RollRules.isFull(dao.frameCount(it.id), it.capacity)) close(it.id, defaultLab) }
        val now = System.currentTimeMillis()
        return dao.rollsInLab().filter { (it.readyAt ?: 0L) <= now }
            .mapNotNull { r -> completeLab(r.id)?.let { r.id to it } }
    }

    private suspend fun publishFrame(frame: FrameEntity): FrameEntity {
        val path = frame.privatePath ?: return frame
        val file = File(path)
        if (!file.exists()) return frame
        val published = publisher(app, file, file.nameWithoutExtension)
        val updated = frame.copy(privatePath = null, galleryUri = published.uri, galleryLocation = published.location)
        dao.updateFrame(updated)
        file.delete()
        return updated
    }

    companion object {
        /** Retry of a failed immediate development. */
        const val RETRY_DELAY_MS = 60_000L

        // Holds the application context only.
        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile private var instance: RollRepository? = null

        fun get(context: Context): RollRepository = instance ?: synchronized(this) {
            instance ?: RollRepository(context, RollDatabase.get(context)).also { instance = it }
        }

        /** Tests: makes [get] (also used by [LabWorker]) return [repository]. */
        internal fun replaceInstanceForTest(repository: RollRepository?) {
            instance = repository
        }
    }
}
