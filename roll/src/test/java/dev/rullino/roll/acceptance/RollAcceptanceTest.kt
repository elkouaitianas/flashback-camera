package dev.rullino.roll.acceptance

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.rullino.roll.FrameEntity
import dev.rullino.roll.LabDuration
import dev.rullino.roll.PhotoStore
import dev.rullino.roll.RollDatabase
import dev.rullino.roll.RollEntity
import dev.rullino.roll.RollRepository
import dev.rullino.roll.RollRules
import dev.rullino.roll.RollStatus
import dev.rullino.roll.RollStyle
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Independent acceptance tests for P4.4a (verifier). Requirements: F-001, F-005, F-006, F-007,
 * docs/PROTOTYPE_PLAN.md "P4.4a — Rullino e laboratorio".
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RollAcceptanceTest {
    private lateinit var context: Context
    private lateinit var db: RollDatabase
    private lateinit var repo: RollRepository
    private val publishedFiles = mutableListOf<File>()
    private var failPublishAt: Int = -1
    private var publishCalls = 0
    private lateinit var galleryDir: File

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        db = Room.inMemoryDatabaseBuilder(context, RollDatabase::class.java).allowMainThreadQueries().build()
        galleryDir = File(context.cacheDir, "gallery").apply { mkdirs() }
        repo = newRepo(db)
        RollRepository.replaceInstanceForTest(repo)
    }

    private fun newRepo(database: RollDatabase) = RollRepository(context, database) { _, file, name ->
        publishCalls++
        if (publishCalls == failPublishAt) error("simulated MediaStore failure")
        val copy = File(galleryDir, "$name.jpg")
        file.copyTo(copy, overwrite = true)
        publishedFiles += file
        PhotoStore.Published(copy.absolutePath, "test/$name.jpg")
    }

    @After fun tearDown() {
        RollRepository.replaceInstanceForTest(null)
        if (db.isOpen) db.close()
    }

    private fun jpeg(): ByteArray {
        val b = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private suspend fun shoot(roll: RollEntity, r: RollRepository = repo): RollRepository.Added {
        val photo = Bitmap.createBitmap(12, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        return r.addFrame(roll, photo, jpeg(), "Anni '90", 400, "Rullino test", flashFired = true, notes = "")
    }

    private fun runLabWork(rollId: Long): WorkInfo.State {
        val wm = WorkManager.getInstance(context)
        val work = wm.getWorkInfosForUniqueWork("lab-$rollId").get().single()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setInitialDelayMet(work.id)
        val deadline = System.currentTimeMillis() + 10_000
        while (!wm.getWorkInfoById(work.id).get()!!.state.isFinished && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        return wm.getWorkInfoById(work.id).get()!!.state
    }

    // --- Persisted roll -------------------------------------------------------------------

    @Test fun rollAndFramesSurviveAnAppRestart() = runBlocking {
        val name = "acceptance-rolls.db"
        context.deleteDatabase(name)
        val first = Room.databaseBuilder(context, RollDatabase::class.java, name).allowMainThreadQueries().build()
        val r1 = newRepo(first)
        val roll = r1.ensureLoaded("anni_90", RollStyle.DISPOSABLE, 27)
        shoot(roll, r1); shoot(roll, r1)
        first.close()

        // "Process restart": a new database object and repository on the same file.
        val second = Room.databaseBuilder(context, RollDatabase::class.java, name).allowMainThreadQueries().build()
        val r2 = newRepo(second)
        val again = r2.ensureLoaded("dorato", RollStyle.FREE, 3)
        assertEquals(roll.id, again.id)
        assertEquals("anni_90", again.presetId)
        assertEquals(RollStyle.DISPOSABLE, again.style)
        assertEquals(27, again.capacity)
        val frames = second.rolls().frames(roll.id)
        assertEquals(listOf(1, 2), frames.map { it.number })
        assertTrue(frames.all { it.flashFired && it.presetName == "Anni '90" && it.takenAt > 0 })
        assertFalse("film still locked after restart", r2.changePreset("verde", RollStyle.DISPOSABLE, 27))
        second.close()
    }

    // --- 27 / 3 exposures ------------------------------------------------------------------

    @Test fun testRollOfThreeIsFullAfterThreeShots() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, RollRules.TEST_CAPACITY)
        val last = (1..3).map { shoot(roll) }.last()
        assertEquals(3, last.exposed)
        assertTrue(RollRules.isFull(last.exposed, roll.capacity))
    }

    @Test fun fullRollDoesNotAcceptA28thFrame() = runBlocking {
        // Regression test (verifier finding, now fixed): RollRepository.addFrame (RollRepository.kt:57-77) never checks capacity. Closing a
        // full roll is done only by the UI after takeShot returns (CameraScreen.kt:156); if that close
        // is skipped (process killed, or addFrame throwing after the insert in "Libero"), the next
        // shot goes on as frame 4 of 3 (28 of 27) and the counter goes negative.
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 3)
        repeat(3) { shoot(roll) }
        val loaded = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 3)
        val extra = runCatching { shoot(loaded) }
        val count = db.rolls().frameCount(roll.id)
        assertTrue("a full roll must not get more frames than its capacity (has $count)", count <= 3)
        if (extra.isSuccess) assertTrue(extra.getOrThrow().exposed <= 3)
    }

    @Test fun freeStylePublishFailureDoesNotLoseTheFrame() = runBlocking {
        // Fixed after verification: a "Libero" publish failure no longer fails the shot; the frame
        // is kept and published when the roll is developed (here: the roll fills and closes).
        val roll = repo.ensureLoaded("vivido", RollStyle.FREE, 1)
        failPublishAt = 1
        val added = shoot(roll)
        assertEquals(1, db.rolls().frameCount(roll.id))
        assertEquals("full roll closed by itself", RollStatus.DEVELOPED, added.closed!!.status)
        assertTrue(db.rolls().frames(roll.id).all { it.galleryUri != null })
    }

    // --- Film lock and settings changed mid-roll ------------------------------------------

    @Test fun settingsChangedMidRollDoNotAlterTheLoadedRoll() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll)
        // Style switched to Libero and test roll turned on, then the settings dialog closes
        // (CameraScreen.kt:330 calls changePreset with the new style/capacity).
        assertFalse(repo.changePreset("usa_e_getta", RollStyle.FREE, 3))
        val after = db.rolls().roll(roll.id)!!
        assertEquals(RollStyle.DISPOSABLE, after.style)
        assertEquals(27, after.capacity)
        assertEquals("usa_e_getta", after.presetId)
    }

    @Test fun freeRollMidRollKeepsCapacityButChangesFilm() = runBlocking {
        val roll = repo.ensureLoaded("vivido", RollStyle.FREE, 27)
        shoot(roll)
        assertTrue(repo.changePreset("verde", RollStyle.DISPOSABLE, 3))
        val after = db.rolls().roll(roll.id)!!
        assertEquals("verde", after.presetId)
        assertEquals(RollStyle.FREE, after.style)
        assertEquals(27, after.capacity)
        assertEquals("verde", shoot(after).frame.presetId)
    }

    // --- Races ----------------------------------------------------------------------------

    @Test fun shotFinishingAfterTheRollWasClosedIsNotLost() = runBlocking {
        // Regression test (verifier finding, now fixed): "Sviluppa ora" (CameraScreen.kt:319) and the shutter are not mutually exclusive:
        // the confirm button launches closeRoll while busy=false, so a shot can start on the stale
        // RollEntity. addFrame (RollRepository.kt:57) does not check the roll's status and inserts
        // the frame into a roll that is already DEVELOPED: it is never published and stays private.
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll)
        repo.close(roll.id, LabDuration.IMMEDIATE) // "Sviluppa ora" with lab = immediate
        val late = runCatching { shoot(roll) } // the shot started before the close finishes
        val frames = db.rolls().frames(roll.id)
        val orphan = frames.filter { it.galleryUri == null }
        if (late.isSuccess) {
            val target = db.rolls().roll(late.getOrThrow().frame.rollId)!!
            assertTrue(
                "late frame went to a ${target.status} roll and is never published (${orphan.size} unpublished)",
                target.status == RollStatus.LOADED || orphan.isEmpty(),
            )
        }
    }

    @Test fun filmChangedDuringTheFirstShotDoesNotMixFilmsOnTheRoll() = runBlocking {
        // Regression test (verifier finding, now fixed): the preset strip is not disabled while a shot is in progress (CameraScreen.kt:253-262).
        // On an empty "Usa e getta" roll, a film change during the first shot is allowed (0 frames yet),
        // then addFrame stores the frame with the stale RollEntity's presetId (RollRepository.kt:71).
        // Result: roll film = B, frame 1 shot and developed with A, and the film is now locked on B.
        val stale = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27) // shot starts
        assertTrue(repo.changePreset("dorato", RollStyle.DISPOSABLE, 27))      // user taps another film
        val added = shoot(stale)                                                // shot completes
        val roll = db.rolls().roll(stale.id)!!
        assertEquals("every frame of a disposable roll is on the roll's film", roll.presetId, added.frame.presetId)
    }

    @Test fun concurrentCompletionsPublishEachFrameOnce() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        repeat(5) { shoot(roll) }
        repo.close(roll.id, LabDuration.ONE_HOUR)
        db.rolls().updateRoll(db.rolls().roll(roll.id)!!.copy(readyAt = System.currentTimeMillis() - 1))
        // Worker and "app opened" safety net at the same time.
        val results = (1..4).map { i ->
            async(Dispatchers.Default) { if (i % 2 == 0) repo.completeLab(roll.id) else repo.completeOverdue().firstOrNull()?.second }
        }.awaitAll()
        assertEquals(1, results.count { it != null })
        assertEquals(5, publishedFiles.size)
        assertEquals(RollStatus.DEVELOPED, db.rolls().roll(roll.id)!!.status)
    }

    @Test fun closingTwiceSchedulesOneLab() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll)
        val a = repo.close(roll.id, LabDuration.ONE_HOUR)!!
        val b = repo.close(roll.id, LabDuration.IMMEDIATE)!!
        assertEquals(a.readyAt, b.readyAt)
        assertEquals(RollStatus.LAB, b.status)
        assertEquals(1, WorkManager.getInstance(context).getWorkInfosForUniqueWork("lab-${roll.id}").get().size)
    }

    // --- Lab durations --------------------------------------------------------------------

    @Test fun labDurationsScheduleTheRightDelay() = runBlocking {
        for ((d, expected) in listOf(LabDuration.ONE_HOUR to 3_600_000L, LabDuration.ONE_DAY to 86_400_000L)) {
            val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
            shoot(roll)
            val closed = repo.close(roll.id, d)!!
            assertEquals(expected, closed.readyAt!! - closed.closedAt!!)
            val info = WorkManager.getInstance(context).getWorkInfosForUniqueWork("lab-${roll.id}").get().single()
            assertEquals(WorkInfo.State.ENQUEUED, info.state)
            assertTrue("delay ${info.initialDelayMillis}", info.initialDelayMillis in (expected - 5_000)..expected)
        }
    }

    // --- Failure during the lab -----------------------------------------------------------

    @Test fun publishFailureInLabIsRetriedWithoutDuplicates() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        repeat(3) { shoot(roll) }
        repo.close(roll.id, LabDuration.ONE_HOUR)
        failPublishAt = 2
        assertEquals(WorkInfo.State.ENQUEUED, runLabWork(roll.id)) // Result.retry() → enqueued again
        assertEquals(RollStatus.LAB, db.rolls().roll(roll.id)!!.status)
        assertEquals(1, publishedFiles.size)
        assertEquals(3, repo.completeLab(roll.id))
        assertEquals(3, publishedFiles.size)
        assertEquals(3, publishedFiles.toSet().size)
        assertTrue(db.rolls().frames(roll.id).all { it.galleryUri != null })
    }

    @Test fun immediateLabFailureIsRescheduled() = runBlocking {
        // Regression test (verifier finding, now fixed): with lab = immediate, close() calls completeLab inline (RollRepository.kt:92-93)
        // and schedules no work. If publishing fails, the exception reaches the UI, the roll stays
        // in LAB with readyAt in the past and nothing retries it until CameraScreen is composed
        // again (completeOverdue, CameraScreen.kt:104), i.e. the next app launch.
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll)
        failPublishAt = 1
        runCatching { repo.close(roll.id, LabDuration.IMMEDIATE) }
        assertEquals(RollStatus.LAB, db.rolls().roll(roll.id)!!.status)
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork("lab-${roll.id}").get()
        assertTrue("a failed immediate lab must be retried by WorkManager", work.any { !it.state.isFinished })
    }

    @Test fun missingPrivatePhotoIsNotReportedAsDeveloped() = runBlocking {
        // Regression test (verifier finding, now fixed): publishFrame (RollRepository.kt:126-128) silently skips a frame whose private
        // file is missing, then completeLab marks the roll DEVELOPED and counts the frame in
        // "N foto in galleria". The frame stays with galleryUri = null and no photo anywhere.
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        val a = shoot(roll); shoot(roll)
        File(a.frame.privatePath!!).delete()
        repo.close(roll.id, LabDuration.ONE_HOUR)
        val count = repo.completeLab(roll.id)
        val unpublished = db.rolls().frames(roll.id).count { it.galleryUri == null }
        assertEquals("notification count must match photos actually published", 2 - unpublished, count)
    }

    // --- Notification at lab end ----------------------------------------------------------

    @Test fun labEndPostsNotificationWhenAllowed() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        repeat(3) { shoot(roll) }
        repo.close(roll.id, LabDuration.ONE_HOUR)
        assertEquals(WorkInfo.State.SUCCEEDED, runLabWork(roll.id))
        val nm = context.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications
        assertEquals(1, posted.size)
        val extras = posted.single().extras
        assertEquals("Il rullino è sviluppato", extras.getCharSequence("android.title").toString())
        assertEquals("3 foto in galleria", extras.getCharSequence("android.text").toString())
        // The tap action (contentIntent) needs the app's launcher activity, absent in this
        // library module's test manifest: checked on the phone only.
    }

    @Test fun labEndWithoutPermissionStillDevelops() = runBlocking {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        shoot(roll)
        repo.close(roll.id, LabDuration.ONE_HOUR)
        assertEquals(WorkInfo.State.SUCCEEDED, runLabWork(roll.id))
        assertEquals(RollStatus.DEVELOPED, db.rolls().roll(roll.id)!!.status)
        assertTrue(shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
    }

    // --- F-007: originals private, EXIF -------------------------------------------------

    @Test fun originalsArePrivateAndNeverPublished() = runBlocking {
        val roll = repo.ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        val added = shoot(roll)
        val private = context.filesDir.canonicalPath
        assertTrue(File(added.frame.originalPath).canonicalPath.startsWith(private))
        assertTrue(File(added.frame.privatePath!!).canonicalPath.startsWith(private))
        repo.close(roll.id, LabDuration.IMMEDIATE)
        val f = db.rolls().frames(roll.id).single()
        assertTrue(File(f.originalPath).exists())
        assertFalse("original must not be published", publishedFiles.any { it.canonicalPath == File(f.originalPath).canonicalPath })
    }

    @Test fun developedPhotoCarriesPresetAppAndDateInExif() = runBlocking {
        val roll = repo.ensureLoaded("anni_90", RollStyle.DISPOSABLE, 27)
        val added = shoot(roll)
        val exif = ExifInterface(File(added.frame.privatePath!!))
        assertTrue(exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION)!!.contains("Anni '90"))
        assertEquals("Rullino test", exif.getAttribute(ExifInterface.TAG_SOFTWARE))
        assertNotNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
    }

    @Test fun realPublishGoesToTheAppAlbum() = runBlocking {
        // Uses the production PhotoStore.publish against Robolectric's MediaStore.
        val roll = RollRepository(context, db).ensureLoaded("usa_e_getta", RollStyle.DISPOSABLE, 27)
        val real = RollRepository(context, db)
        shoot(roll, real)
        real.close(roll.id, LabDuration.IMMEDIATE)
        val f: FrameEntity = db.rolls().frames(roll.id).single()
        assertNotNull(f.galleryUri)
        assertTrue(f.galleryUri!!.startsWith("content://media/"))
        assertTrue(f.galleryLocation!!.contains("Pictures/${PhotoStore.ALBUM}/"))
        assertNull(f.privatePath)
    }

    @Test fun freeStyleFramesAreVisibleAtOnceDisposableOnlyAfterDevelopment() {
        assertFalse(RollRules.isHidden(RollStyle.FREE, RollStatus.LOADED))
        assertTrue(RollRules.isHidden(RollStyle.DISPOSABLE, RollStatus.LAB))
        if (RollRules.CAPACITY != 27) fail("F-006: 27 exposures")
    }
}
