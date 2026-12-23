package dev.rullino.app.acceptance

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.rullino.app.AppSettings
import dev.rullino.app.ComparisonScreen
import dev.rullino.app.RollsContent
import dev.rullino.app.ShotResult
import dev.rullino.app.shotNotes
import dev.rullino.roll.RollEntity
import dev.rullino.roll.RollStatus
import dev.rullino.roll.RollStyle
import dev.rullino.roll.RollWithFrames
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Independent acceptance tests for F-011 step 3, app side (verifier). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class F011Step3AppAcceptanceTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val now = 1_766_000_000_000L

    private fun shot(processing: String?) = ShotResult(
        seen = null,
        photoPreview = Bitmap.createBitmap(30, 40, Bitmap.Config.ARGB_8888),
        photoWidth = 3060, photoHeight = 4080, presetName = "Digitale 2000", filmEffect = true,
        anchor = null, report = null, reportWithoutAnchor = null, developMillis = 1234, savedAt = "privata",
        processing = processing,
    )

    // --- Settings: "Data sulla foto" and "Elaborazione telefono" ---------------------------

    @Test fun newSettingsDefaultOffAndPersist() {
        context.getSharedPreferences("prototype", Context.MODE_PRIVATE).edit().clear().commit()
        val s = AppSettings(context)
        assertFalse("Data sulla foto: default off", s.dateStamp)
        assertFalse("Elaborazione telefono: default normale", s.reducedProcessing)
        s.dateStamp = true
        s.reducedProcessing = true
        val again = AppSettings(context)
        assertTrue(again.dateStamp)
        assertTrue(again.reducedProcessing)
        again.dateStamp = false
        assertFalse(AppSettings(context).dateStamp)
        assertTrue("independent keys", AppSettings(context).reducedProcessing)
    }

    @Test fun newSettingsDoNotDisturbOlderOnes() {
        context.getSharedPreferences("prototype", Context.MODE_PRIVATE).edit().clear().commit()
        val s = AppSettings(context)
        s.style = RollStyle.FREE
        s.testRoll = true
        s.dateStamp = true
        s.reducedProcessing = true
        val again = AppSettings(context)
        assertEquals(RollStyle.FREE, again.style)
        assertEquals(3, again.capacity)
    }

    // --- What the phone applied is reported --------------------------------------------------

    @Test fun frameNotesCarryThePhoneProcessing() {
        val notes = shotNotes(shot("nitidezza OFF · riduzione rumore MINIMAL"))
        assertTrue(notes, notes.contains("Telefono: nitidezza OFF · riduzione rumore MINIMAL"))
        assertFalse(shotNotes(shot(null)).contains("Telefono:"))
    }

    @Test fun comparisonScreenShowsThePhoneProcessing() {
        compose.setContent { ComparisonScreen(shot("nitidezza OFF · riduzione rumore OFF")) {} }
        compose.onNodeWithText("Elaborazione del telefono").assertIsDisplayed()
        compose.onNodeWithText("nitidezza OFF · riduzione rumore OFF").assertIsDisplayed()
    }

    @Test fun comparisonScreenSaysWhenProcessingIsUnknown() {
        compose.setContent { ComparisonScreen(shot(null)) {} }
        compose.onNodeWithText("non riportata").assertIsDisplayed()
    }

    // --- Old rolls keep the name of a removed film --------------------------------------------

    @Test fun oldRollsShowTheirRemovedFilmName() {
        val rolls = listOf(
            RollWithFrames(RollEntity(7, "anni_90", RollStyle.DISPOSABLE, 27, RollStatus.LOADED, loadedAt = now), emptyList()),
            RollWithFrames(RollEntity(8, "digitale", RollStyle.FREE, 27, RollStatus.LOADED, loadedAt = now), emptyList()),
        )
        compose.setContent { RollsContent(rolls, now, onClose = {}, onOpen = { _, _ -> }) }
        compose.onNodeWithText("ANNI '90", substring = true).assertIsDisplayed()
        compose.onNodeWithText("DIGITALE 2000", substring = true).assertIsDisplayed()
    }

    // --- The global date stamp reaches the developed photo -------------------------------------

    @Test fun dateStampComesFromTheGlobalSettingNotThePreset() {
        // takeShot needs a real camera; check the wiring in the source (the only JVM-checkable part).
        val src = listOf(File("src/main/java/dev/rullino/app/Shot.kt"), File("app/src/main/java/dev/rullino/app/Shot.kt")).first { it.exists() }.readText()
        assertTrue("Request.dateStamp must come from the takeShot parameter", src.contains("dateStamp = dateStamp,"))
        assertFalse(src.contains("preset.dateStamp"))
        val screen = listOf(File("src/main/java/dev/rullino/app/CameraScreen.kt"), File("app/src/main/java/dev/rullino/app/CameraScreen.kt")).first { it.exists() }.readText()
        assertTrue("viewfinder overlay follows the same flag", screen.contains("if (dateStamp && effectOn) DateStampPreview()"))
        assertTrue("shutter passes the same flag", screen.contains("preset, effectOn, dateStamp, repository, roll)"))
        assertTrue("toggling processing rebinds the camera", Regex("""camera\.reducedProcessing = settings\.reducedProcessing\s+camera\.bind\(""").containsMatchIn(screen))
    }
}
