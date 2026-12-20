package dev.rullino.roll

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Roll lifecycle on a real (in-memory) Room database and a test WorkManager (P4.4a):
 * loading, film lock, private frames, lab wait, publication, idempotence.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RollRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: RollDatabase
    private lateinit var repo: RollRepository
    private val published = mutableListOf<String>()
    private lateinit var galleryDir: File

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        db = Room.inMemoryDatabaseBuilder(context, RollDatabase::class.java).allowMainThreadQueries().build()
        galleryDir = File(context.cacheDir, "gallery").apply { mkdirs() }
        repo = RollRepository(context, db) { _, file, name ->
            val copy = File(galleryDir, "$name.jpg")
            file.copyTo(copy, overwrite = true)
            published += name
            PhotoStore.Published(copy.absolutePath, "test/$name.jpg")
        }
        RollRepository.replaceInstanceForTest(repo)
    }

    @After fun tearDown() {
        RollRepository.replaceInstanceForTest(null)
        db.close()
    }

    private fun jpeg(): ByteArray {
        val b = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private suspend fun shoot(roll: RollEntity): RollRepository.Added {
        val photo = Bitmap.createBitmap(12, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        return repo.addFrame(roll, photo, jpeg(), "Usa e getta", 800, "test", flashFired = false, notes = "ΔE 1,00")
    }

    @Test fun loadsOneRollAndKeepsIt() = runBlocking {
        val a = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        val b = repo.ensureLoaded("dorato", RollStyle.DISPOSABLE, 27)
        assertEquals(a.id, b.id)
        assertEquals("usa_e_getta", b.presetId)
    }

    @Test fun disposableFramesStayPrivateAndLockTheFilm() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        assertTrue("empty roll: film can change", repo.changePreset("dorato", RollStyle.DISPOSABLE, 27))
        val loaded = repo.ensureLoaded("x", RollStyle.DISPOSABLE, 27)
        val added = shoot(loaded)
        assertEquals(1, added.exposed)
        assertEquals("dorato", added.frame.presetId)
        assertNull("not in the gallery before development", added.frame.galleryUri)
        assertTrue(File(added.frame.privatePath!!).exists())
        assertTrue(File(added.frame.originalPath).exists())
        assertTrue(published.isEmpty())
        assertFalse("film locked after the first frame", repo.changePreset("verde", RollStyle.DISPOSABLE, 27))
        assertEquals(roll.id, loaded.id)
    }

    @Test fun labWaitThenPublishesAndDevelops() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 3)
        repeat(3) { shoot(roll) }
        val before = System.currentTimeMillis()
        val closed = repo.close(roll.id, LabDuration.ONE_HOUR)!!
        assertEquals(RollStatus.LAB, closed.status)
        assertTrue(closed.readyAt!! - before in 3_599_000L..3_601_000L)
        assertTrue("nothing published during the lab", published.isEmpty())
        assertNull("no loaded roll while in the lab", db.rolls().loadedRoll())

        // The lab time passes: the worker runs.
        val wm = WorkManager.getInstance(context)
        val work = wm.getWorkInfosForUniqueWork("lab-${roll.id}").get().single()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setInitialDelayMet(work.id)
        // LabWorker is a CoroutineWorker: it finishes off the test executor, so wait for it.
        val deadline = System.currentTimeMillis() + 10_000
        while (!wm.getWorkInfoById(work.id).get()!!.state.isFinished && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        assertEquals(WorkInfo.State.SUCCEEDED, wm.getWorkInfoById(work.id).get()!!.state)

        val developed = db.rolls().roll(roll.id)!!
        assertEquals(RollStatus.DEVELOPED, developed.status)
        assertNotNull(developed.developedAt)
        val frames = db.rolls().frames(roll.id)
        assertEquals(listOf(1, 2, 3), frames.map { it.number })
        assertEquals(3, published.size)
        for (f in frames) {
            assertNotNull(f.galleryUri)
            assertNull("private copy removed after publication", f.privatePath)
            assertTrue("original kept (F-007)", File(f.originalPath).exists())
        }
    }

    @Test fun immediateLabDevelopsAtOnceAndOnlyOnce() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll); shoot(roll)
        val closed = repo.close(roll.id, LabDuration.IMMEDIATE)!!
        assertEquals(RollStatus.DEVELOPED, closed.status)
        assertEquals(2, published.size)
        assertNull("second completion does nothing", repo.completeLab(roll.id))
        assertEquals(2, published.size)
    }

    @Test fun freeStylePublishesAtOnceAndAllowsFilmChange() = runBlocking {
        val roll = repo.ensureLoaded("vivido", RollStyle.FREE, 27)
        val added = shoot(roll)
        assertNotNull(added.frame.galleryUri)
        assertEquals(1, published.size)
        assertTrue(repo.changePreset("verde", RollStyle.FREE, 27))
        val closed = repo.close(roll.id, LabDuration.ONE_DAY)!!
        assertEquals("free style skips the lab", RollStatus.DEVELOPED, closed.status)
    }

    @Test fun overdueRollsAreDevelopedOnOpen() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll)
        repo.close(roll.id, LabDuration.ONE_HOUR)
        // Simulate the hour passing while the app was dead and the job never ran.
        db.rolls().updateRoll(db.rolls().roll(roll.id)!!.copy(readyAt = System.currentTimeMillis() - 1))
        assertEquals(listOf(roll.id to 1), repo.completeOverdue())
        assertEquals(RollStatus.DEVELOPED, db.rolls().roll(roll.id)!!.status)
    }

    @Test fun newRollAfterClosing() = runBlocking {
        val first = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(first)
        repo.close(first.id, LabDuration.ONE_HOUR)
        val second = repo.ensureLoaded("dorato", RollStyle.DISPOSABLE, 27)
        assertTrue(second.id != first.id)
        assertEquals("dorato", second.presetId)
        assertEquals(1, shoot(second).exposed)
    }
}
