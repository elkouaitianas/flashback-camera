package dev.rullino.roll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollStateTest {
    @Test fun newRollHas27Exposures() {
        val r = RollState()
        assertEquals(27, r.remaining)
        assertFalse(r.isFinished)
    }

    @Test fun rollFinishesAfterLastExposure() {
        var r = RollState(capacity = 3)
        repeat(3) { r = r.expose() }
        assertTrue(r.isFinished)
        assertEquals(0, r.remaining)
    }

    @Test(expected = IllegalStateException::class)
    fun cannotExposeFinishedRoll() {
        RollState(capacity = 1, exposed = 1).expose()
    }
}
