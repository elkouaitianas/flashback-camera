package dev.rullino.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.rullino.roll.FrameEntity
import dev.rullino.roll.RollEntity
import dev.rullino.roll.RollStatus
import dev.rullino.roll.RollStyle
import dev.rullino.roll.RollWithFrames
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of the rolls screen (P4.4a). `recordRoborazziDebug` writes the reference images to
 * app/src/test/screenshots; `verifyRoborazziDebug` fails when the screen changes.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class RollsScreenScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val now = 1_766_000_000_000L // fixed time: stable text in the images

    init {
        // Fixed time zone too, so the clock times in the images are the same on every machine.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Rome"))
    }

    private fun frames(rollId: Long, n: Int, preset: String) = (1..n).map {
        FrameEntity(
            id = rollId * 100 + it, rollId = rollId, number = it, takenAt = now - it * 60_000L,
            presetId = preset, presetName = preset, flashFired = false,
            privatePath = "/missing.jpg", originalPath = "/missing.jpg",
        )
    }

    private val rolls = listOf(
        RollWithFrames(
            RollEntity(3, "usa_e_getta", RollStyle.DISPOSABLE, 27, RollStatus.LOADED, loadedAt = now - 3_600_000L),
            frames(3, 5, "usa_e_getta"),
        ),
        RollWithFrames(
            RollEntity(2, "dorato", RollStyle.DISPOSABLE, 27, RollStatus.LAB, loadedAt = now - 90_000_000L,
                closedAt = now - 1_200_000L, readyAt = now + 2_400_000L),
            frames(2, 27, "dorato"),
        ),
        RollWithFrames(
            RollEntity(1, "verde", RollStyle.DISPOSABLE, 27, RollStatus.DEVELOPED, loadedAt = now - 200_000_000L,
                closedAt = now - 100_000_000L, readyAt = now - 96_400_000L, developedAt = now - 96_400_000L),
            frames(1, 8, "verde").map { it.copy(privatePath = null, galleryUri = "/missing.jpg") },
        ),
    )

    @Test fun rollsInEveryState() {
        compose.setContent { RollsContent(rolls, now, onClose = {}, onOpen = { _, _ -> }) }
        compose.onRoot().captureRoboImage()
    }

    @Test fun noRolls() {
        compose.setContent { RollsContent(emptyList(), now, onClose = {}, onOpen = { _, _ -> }) }
        compose.onRoot().captureRoboImage()
    }
}
