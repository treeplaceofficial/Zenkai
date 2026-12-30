package com.zenkai.recorder

import com.zenkai.recorder.rec.engine.Heat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatTest {
    private fun run(h: Heat, from: Int, to: Int, status: Int, room: Float) {
        for (s in from until to) h.look(s * 1000L, status, room)
    }

    @Test fun aCoolPhoneKeepsTheWholeBitrate() {
        val h = Heat()
        run(h, 0, 600, 0, 0.6f)
        assertEquals(1.0, h.share, 0.0)
    }

    @Test fun aForecastOfHeatLowersSmoothlyInSteps() {
        val h = Heat()
        assertTrue(h.look(0, 1, 0.97f)); assertEquals(0.88, h.share, 1e-9)
        assertTrue(!h.look(5_000, 1, 0.97f))
        assertTrue(h.look(20_000, 1, 0.97f)); assertEquals(0.76, h.share, 1e-9)
    }

    @Test fun itNeverGoesBelowFloor() {
        val h = Heat()
        run(h, 0, 3600, 3, 1.5f)
        assertEquals(0.40, h.share, 1e-9)
    }

    @Test fun whenThePhoneCoolsTheBitrateComesBackStepByStep() {
        val h = Heat()
        run(h, 0, 40, 3, 1f)
        val low = h.share
        run(h, 40, 80, 0, 0.7f); assertEquals(low, h.share, 1e-9)
        run(h, 80, 600, 0, 0.7f); assertEquals(1.0, h.share, 1e-9)
    }

    @Test fun aPhoneWithoutAForecastIsJudgedByItsStatus() {
        val h = Heat()
        run(h, 0, 5, 3, Float.NaN); assertEquals(0.88, h.share, 1e-9)
        run(h, 5, 200, 0, Float.NaN); assertEquals(1.0, h.share, 1e-9)
    }

    @Test fun aRestlessForecastDoesNotOscillateTheBitrate() {
        val h = Heat()
        var changes = 0
        for (s in 0 until 300) if (h.look(s * 1000L, 1, if (s % 10 < 5) 0.93f else 0.86f)) changes++
        // Proactively steps down at most to level 2 and stays steady without oscillating
        assertTrue(changes <= 2)
        assertEquals(2, h.level)
    }
}
