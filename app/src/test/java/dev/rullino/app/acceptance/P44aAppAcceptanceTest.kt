package dev.rullino.app.acceptance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.rullino.app.AppSettings
import dev.rullino.app.RollsContent
import dev.rullino.app.RollsScreen
import dev.rullino.roll.FrameEntity
import dev.rullino.roll.LabDuration
import dev.rullino.roll.RollDatabase
import dev.rullino.roll.RollEntity
import dev.rullino.roll.RollRepository
import dev.rullino.roll.RollStatus
import dev.rullino.roll.RollStyle
import dev.rullino.roll.RollWithFrames
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Independent acceptance tests for P4.4a, app side (verifier). */
@RunWith(AndroidJUnit4::class)
// LEGACY graphics: NATIVE aborts the JVM when bitmaps are decoded off the main thread (Thumb uses
// Dispatchers.IO). These tests check semantics, not pixels.
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class P44aAppAcceptanceTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val now = 1_766_000_000_000L

    init {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Rome"))
    }

    private fun jpegFile(name: String, color: Int): File {
        val f = File(context.filesDir, "acc/$name.jpg").apply { parentFile!!.mkdirs() }
        val b = Bitmap.createBitmap(30, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return f
    }

    private fun frames(rollId: Long, n: Int, published: Boolean) = (1..n).map {
        val dev = jpegFile("dev_${rollId}_$it", Color.RED).absolutePath
        FrameEntity(
            id = rollId * 100 + it, rollId = rollId, number = it, takenAt = now - it * 60_000L,
            presetId = "usa_e_getta", presetName = "Usa e getta", flashFired = false,
            privatePath = if (published) null else dev,
            originalPath = jpegFile("orig_${rollId}_$it", Color.BLUE).absolutePath,
            galleryUri = if (published) dev else null,
        )
    }

    // --- Provisional settings (P4.4a) ----------------------------------------------------

    @Test fun settingsDefaultsAreDisposableOneHour27() {
        context.getSharedPreferences("prototype", Context.MODE_PRIVATE).edit().clear().commit()
        val s = AppSettings(context)
        assertEquals(RollStyle.DISPOSABLE, s.style)
        assertEquals("F-005: lab default 1 hour", LabDuration.ONE_HOUR, s.labDuration)
        assertEquals("F-006: 27 exposures", 27, s.capacity)
        s.testRoll = true
        s.labDuration = LabDuration.ONE_DAY
        s.style = RollStyle.FREE
        val again = AppSettings(context)
        assertEquals("test roll: 3 exposures", 3, again.capacity)
        assertEquals(LabDuration.ONE_DAY, again.labDuration)
        assertEquals(RollStyle.FREE, again.style)
        assertEquals(3, LabDuration.entries.size) // immediato / 1 h / 24 h only
    }

    // --- Photos hidden until development --------------------------------------------------

    @Test fun disposablePhotosAreNotShownBeforeDevelopment() {
        val rolls = listOf(
            RollWithFrames(RollEntity(3, "usa_e_getta", RollStyle.DISPOSABLE, 27, RollStatus.LOADED, loadedAt = now), frames(3, 4, false)),
            RollWithFrames(
                RollEntity(2, "usa_e_getta", RollStyle.DISPOSABLE, 3, RollStatus.LAB, loadedAt = now - 9_000_000, closedAt = now - 1_200_000L, readyAt = now + 2_400_000L),
                frames(2, 3, false),
            ),
        )
        var opened = 0
        compose.setContent { RollsContent(rolls, now, onClose = {}, onOpen = { _, _ -> opened++ }) }
        compose.waitForIdle()
        Thread.sleep(300); compose.waitForIdle() // give any image loading a chance
        assertEquals(0, compose.onAllNodesWithContentDescription("Fotogramma", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("IN LABORATORIO", substring = true).assertIsDisplayed()
        compose.onNodeWithText("tra 40 min", substring = true).assertIsDisplayed()
        compose.onNodeWithText("4/27 scatti", substring = true).assertIsDisplayed()
        // Tapping a numbered frame of a hidden roll opens nothing.
        compose.onAllNodesWithText("1")[0].performClick()
        assertEquals(0, opened)
    }

    @Test fun freeRollShowsPhotosWhileLoaded() {
        val rolls = listOf(RollWithFrames(RollEntity(5, "vivido", RollStyle.FREE, 27, RollStatus.LOADED, loadedAt = now), frames(5, 2, true)))
        compose.setContent { RollsContent(rolls, now, onClose = {}, onOpen = { _, _ -> }) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Fotogramma", substring = true).fetchSemanticsNodes().size == 2
        }
    }

    // --- Rolls screen end to end: developed roll → frame detail with original vs developed ---

    @Test fun developedFrameOpensDevelopedVsOriginal() {
        val db = RollDatabase.get(context)
        runBlocking {
            val dao = db.rolls()
            val id = dao.insertRoll(
                RollEntity(presetId = "usa_e_getta", style = RollStyle.DISPOSABLE, capacity = 3, status = RollStatus.DEVELOPED,
                    loadedAt = now - 10_000_000, closedAt = now - 5_000_000, readyAt = now - 1_400_000, developedAt = now - 1_400_000),
            )
            for (f in frames(id, 2, true)) dao.insertFrame(f.copy(id = 0, rollId = id))
        }
        compose.setContent { RollsScreen(RollRepository.get(context)) {} }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Fotogramma 1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("2 foto in galleria", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Fotogramma 1").performClick()
        compose.onNodeWithText("FOTOGRAMMA 1").assertIsDisplayed()
        compose.onNodeWithText("Sviluppata").assertIsDisplayed()
        compose.onNodeWithText("Originale (prima dell'effetto)").assertIsDisplayed()
        compose.onNodeWithText("Preset: Usa e getta", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Scattata:", substring = true).assertIsDisplayed()
        compose.onNodeWithText("INDIETRO").performClick()
        assertTrue(compose.onAllNodesWithText("FOTOGRAMMA 1").fetchSemanticsNodes().isEmpty())
        assertFalse(compose.onAllNodesWithText("RULLINI").fetchSemanticsNodes().isEmpty())
    }
}
