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

    class Added(val frame: FrameEntity, val roll: RollEntity, val exposed: Int)

    /** Stores a developed shot on the loaded roll; in "Libero" it is published at once. */
    suspend fun addFrame(
        roll: RollEntity,
        photo: Bitmap,
        originalJpeg: ByteArray,
        presetName: String,
        iso: Int,
        appLabel: String,
        flashFired: Boolean,
        notes: String,
    ): Added = withContext(Dispatchers.IO) { lock.withLock {
        val stored = PhotoStore.storePrivate(app, photo, originalJpeg, presetName, iso, appLabel, "rolls/${roll.id}")
        val number = dao.frameCount(roll.id) + 1
        var frame = FrameEntity(
            rollId = roll.id, number = number, takenAt = System.currentTimeMillis(),
            presetId = roll.presetId, presetName = presetName, flashFired = flashFired,
            privatePath = stored.developed.absolutePath, originalPath = stored.original.absolutePath, notes = notes,
        )
        frame = frame.copy(id = dao.insertFrame(frame))
        if (roll.style == RollStyle.FREE) frame = publishFrame(frame)
        Added(frame, roll, number)
    } }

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
            completeLab(rollId)
        } else {
            val request = OneTimeWorkRequestBuilder<LabWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(Data.Builder().putLong(LabWorker.KEY_ROLL, rollId).build())
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork("lab-$rollId", ExistingWorkPolicy.KEEP, request)
        }
        return dao.roll(rollId)
    }

    /**
     * End of the lab: publishes every frame of the roll and marks it developed. Safe to call
     * twice (frames already published are skipped). Returns the number of photos, or null when
     * the roll was not in the lab.
     */
    suspend fun completeLab(rollId: Long): Int? = withContext(Dispatchers.IO) { lock.withLock {
        val roll = dao.roll(rollId) ?: return@withContext null
        if (roll.status != RollStatus.LAB) return@withContext null
        val frames = dao.frames(rollId)
        for (f in frames) if (f.galleryUri == null) publishFrame(f)
        dao.updateRoll(roll.copy(status = RollStatus.DEVELOPED, developedAt = System.currentTimeMillis()))
        frames.size
    } }

    /** Safety net when the app opens: rolls whose lab time is over are developed now. */
    suspend fun completeOverdue(): List<Pair<Long, Int>> {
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
