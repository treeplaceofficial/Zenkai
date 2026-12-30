package com.zenkai.recorder

import com.zenkai.recorder.rec.Reports
import com.zenkai.recorder.rec.engine.PhoneTest
import com.zenkai.recorder.rec.engine.Rates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage5DiagnosticsTest {
    @Test
    fun fabricatedFpsPresetsAreAbsent() {
        assertFalse(160 in Rates.USUAL)
        assertFalse(180 in Rates.USUAL)
        assertTrue(120 in Rates.USUAL)
        assertTrue(144 in Rates.USUAL)
        assertTrue(165 in Rates.USUAL)
    }

    @Test
    fun phoneTestProgressIsMonotonicAndCapsBelowOneUntilDone() {
        var p = 0f
        p = PhoneTest.monotonicProgress(p, 0, 0.5f, 4)
        assertEquals(0.125f, p, 0.001f)
        // Lower raw input must never move progress backwards
        val kept = PhoneTest.monotonicProgress(p, 0, 0.1f, 4)
        assertEquals(0.125f, kept, 0.001f)
        // Final step caps at 0.99f until explicit 1.0f after all mandatory tests
        val nearEnd = PhoneTest.monotonicProgress(p, 3, 1.0f, 4)
        assertEquals(0.99f, nearEnd, 0.001f)
    }

    @Test
    fun applicationExitInfoRespectsApiLevelsAndFallbacks() {
        // API < 30 always returns localized fallback
        assertEquals(R.string.exit_unknown, Reports.exitReasonRes(3, sdkInt = 29))
        // API 30 maps standard reasons
        assertEquals(R.string.exit_low_memory, Reports.exitReasonRes(3, sdkInt = 30))
        assertEquals(R.string.exit_other, Reports.exitReasonRes(13, sdkInt = 30))
        // API 33+ freezer
        assertEquals(R.string.exit_unknown, Reports.exitReasonRes(14, sdkInt = 32))
        assertEquals(R.string.exit_freezer, Reports.exitReasonRes(14, sdkInt = 33))
        // API 34+ package state / updated
        assertEquals(R.string.exit_unknown, Reports.exitReasonRes(16, sdkInt = 33))
        assertEquals(R.string.exit_pkg_updated, Reports.exitReasonRes(16, sdkInt = 34))
        // Unknown codes fall back safely
        assertEquals(R.string.exit_unknown, Reports.exitReasonRes(999, sdkInt = 36))
    }
}
