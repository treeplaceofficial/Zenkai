package com.zenkai.recorder.media

import com.zenkai.recorder.ui.library.RenameError
import com.zenkai.recorder.ui.library.validateFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage4MediaLogicTest {
    @Test
    fun vfrStepperUsesActualTimestampsInsteadOfNominalFps() {
        val vfr = longArrayOf(0L, 16L, 50L, 120L, 136L)
        assertEquals(50L, VfrFrameStepper.stepTimestampMs(vfr, 16L, +1, 33L, 200L))
        assertEquals(120L, VfrFrameStepper.stepTimestampMs(vfr, 50L, +1, 33L, 200L))
        assertEquals(50L, VfrFrameStepper.stepTimestampMs(vfr, 120L, -1, 33L, 200L))
        // Between frames: stepping forward picks next real frame, stepping back picks previous real frame
        assertEquals(120L, VfrFrameStepper.stepTimestampMs(vfr, 70L, +1, 33L, 200L))
        assertEquals(50L, VfrFrameStepper.stepTimestampMs(vfr, 70L, -1, 33L, 200L))
        // Empty index falls back gracefully
        assertEquals(133L, VfrFrameStepper.stepTimestampMs(LongArray(0), 100L, +1, 33L, 500L))
    }

    @Test
    fun physicalTrimRejectsEditListAndOversizedSpan() {
        val elstFail = Trimmer.evaluatePhysicalTrim(
            videoSamples = 120,
            spanMs = 4_000L,
            expectedDurationMs = 4_000L,
            hasEditList = true,
            strictTranscode = true,
        )
        assertFalse(elstFail.first)

        val spanFail = Trimmer.evaluatePhysicalTrim(
            videoSamples = 600,
            spanMs = 12_000L,
            expectedDurationMs = 4_000L,
            hasEditList = false,
            strictTranscode = true,
        )
        assertFalse(spanFail.first)

        val emptyFail = Trimmer.evaluatePhysicalTrim(
            videoSamples = 0,
            spanMs = 0L,
            expectedDurationMs = 4_000L,
            hasEditList = false,
            strictTranscode = true,
        )
        assertFalse(emptyFail.first)

        val ok = Trimmer.evaluatePhysicalTrim(
            videoSamples = 240,
            spanMs = 4_050L,
            expectedDurationMs = 4_000L,
            hasEditList = false,
            strictTranscode = true,
        )
        assertTrue(ok.first)
    }

    @Test
    fun renameValidationCatchesEmptyCharsAndCollision() {
        val existing = setOf("Clip_1", "Demo")
        assertEquals(RenameError.EMPTY, validateFileName("   ", "Clip_1", existing))
        assertEquals(RenameError.INVALID_CHARS, validateFileName("bad/name", "Clip_1", existing))
        assertEquals(RenameError.INVALID_CHARS, validateFileName("bad:name", "Clip_1", existing))
        assertEquals(RenameError.COLLISION, validateFileName("demo", "Clip_1", existing))
        assertNull(validateFileName("Clip_1", "Clip_1", existing))
        assertNull(validateFileName("New_Clip", "Clip_1", existing))
    }
}
