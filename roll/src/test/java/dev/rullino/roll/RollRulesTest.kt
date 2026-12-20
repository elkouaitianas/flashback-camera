package dev.rullino.roll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollRulesTest {
    @Test fun rollHas27Exposures() = assertEquals(27, RollRules.CAPACITY)

    @Test fun disposableLocksFilmAfterFirstFrame() {
        assertTrue(RollRules.canChangePreset(RollStyle.DISPOSABLE, 0))
        assertFalse(RollRules.canChangePreset(RollStyle.DISPOSABLE, 1))
        assertFalse(RollRules.canChangePreset(RollStyle.DISPOSABLE, 26))
    }

    @Test fun freeStyleAlwaysChangesFilm() {
        assertTrue(RollRules.canChangePreset(RollStyle.FREE, 0))
        assertTrue(RollRules.canChangePreset(RollStyle.FREE, 12))
    }

    @Test fun rollIsFullAtCapacity() {
        assertFalse(RollRules.isFull(26, 27))
        assertTrue(RollRules.isFull(27, 27))
        assertTrue(RollRules.isFull(3, RollRules.TEST_CAPACITY))
    }

    @Test fun labDurations() {
        val closed = 1_000_000L
        assertEquals(closed, RollRules.readyAt(RollStyle.DISPOSABLE, closed, LabDuration.IMMEDIATE))
        assertEquals(closed + 3_600_000L, RollRules.readyAt(RollStyle.DISPOSABLE, closed, LabDuration.ONE_HOUR))
        assertEquals(closed + 86_400_000L, RollRules.readyAt(RollStyle.DISPOSABLE, closed, LabDuration.ONE_DAY))
    }

    @Test fun freeStyleSkipsTheLab() =
        assertEquals(5L, RollRules.readyAt(RollStyle.FREE, 5L, LabDuration.ONE_DAY))

    @Test fun remainingNeverNegative() {
        assertEquals(400L, RollRules.remaining(600L, 1000L))
        assertEquals(0L, RollRules.remaining(2000L, 1000L))
    }

    @Test fun disposableFramesHiddenUntilDeveloped() {
        assertTrue(RollRules.isHidden(RollStyle.DISPOSABLE, RollStatus.LOADED))
        assertTrue(RollRules.isHidden(RollStyle.DISPOSABLE, RollStatus.LAB))
        assertFalse(RollRules.isHidden(RollStyle.DISPOSABLE, RollStatus.DEVELOPED))
        assertFalse(RollRules.isHidden(RollStyle.FREE, RollStatus.LOADED))
    }
}
