package com.zenkai.recorder.rec.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatTest {
    @Test
    fun proactiveModerateStepDownCapsAtLevel2() {
        val heat = Heat()
        assertEquals(1.0, heat.share, 1e-6)
        assertFalse(heat.isThrottled)

        // First moderate tick steps to level 1 (0.88)
        assertTrue(heat.look(nowMs = 1_000L, status = 2, room = Float.NaN))
        assertEquals(1, heat.level)
        assertEquals(0.88, heat.share, 1e-6)
        assertEquals(Heat.Severity.WARM, heat.severity)

        // Cooldown prevents immediate second step
        assertFalse(heat.look(nowMs = 15_000L, status = 2, room = Float.NaN))
        assertEquals(1, heat.level)

        // After 20s steps to level 2 (0.76)
        assertTrue(heat.look(nowMs = 22_000L, status = 2, room = Float.NaN))
        assertEquals(2, heat.level)
        assertEquals(0.76, heat.share, 1e-6)

        // Moderate alone does not drop past level 2
        assertFalse(heat.look(nowMs = 60_000L, status = 2, room = 0.90f))
        assertEquals(2, heat.level)
    }

    @Test
    fun severeHeatStepsDownTo40PercentFloor() {
        val heat = Heat()
        var t = 1_000L
        repeat(5) {
            assertTrue("Expected step down at iteration $it", heat.look(nowMs = t, status = 3, room = 0.97f))
            t += 15_000L
        }
        assertEquals(5, heat.level)
        assertEquals(0.40, heat.share, 1e-6)
        assertEquals(Heat.Severity.HOT, heat.severity)

        // Never drops below floor
        assertFalse(heat.look(nowMs = t + 30_000L, status = 3, room = 1.0f))
        assertEquals(5, heat.level)
    }

    @Test
    fun smoothRecoveryRestoresFullBitrateAfterCooldown() {
        val heat = Heat()
        assertTrue(heat.look(nowMs = 1_000L, status = 3, room = 0.96f))
        assertTrue(heat.look(nowMs = 16_000L, status = 3, room = 0.96f))
        assertEquals(2, heat.level)

        // Start cooling at 20s
        assertFalse(heat.look(nowMs = 20_000L, status = 0, room = 0.70f))
        // Still under 45s sustained cool
        assertFalse(heat.look(nowMs = 60_000L, status = 0, room = 0.70f))
        // At 65s (45s sustained cool) -> steps up to level 1
        assertTrue(heat.look(nowMs = 65_000L, status = 0, room = 0.70f))
        assertEquals(1, heat.level)

        // Cooldown between recovery steps (30s)
        assertFalse(heat.look(nowMs = 90_000L, status = 0, room = 0.70f))
        assertTrue(heat.look(nowMs = 95_000L, status = 0, room = 0.70f))
        assertEquals(0, heat.level)
        assertEquals(1.0, heat.share, 1e-6)
        assertFalse(heat.isThrottled)
    }
}
