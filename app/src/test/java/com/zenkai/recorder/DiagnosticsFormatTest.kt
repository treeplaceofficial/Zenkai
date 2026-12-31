package com.zenkai.recorder

import com.zenkai.recorder.ui.ZenkaiMotion
import com.zenkai.recorder.ui.support.Diagnostics
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Verifies practical Diagnostics codec limit capping (no raw 312/960 FPS HAL ceilings in human summary)
 * and opaque Push/Pop motion constants.
 */
class DiagnosticsFormatTest {
    @Test
    fun hardwareFpsCappedToDisplayRefreshRate() {
        assertEquals(120, Diagnostics.practicalHardwareFps(reportedFps = 312, displayMaxHz = 120))
        assertEquals(120, Diagnostics.practicalHardwareFps(reportedFps = 960, displayMaxHz = 120))
        assertEquals(60, Diagnostics.practicalHardwareFps(reportedFps = 60, displayMaxHz = 120))
        assertEquals(144, Diagnostics.practicalHardwareFps(reportedFps = 240, displayMaxHz = 144))
        assertEquals(60, Diagnostics.practicalHardwareFps(reportedFps = 0, displayMaxHz = 120))
    }

    @Test
    fun resolutionTiersMatchPracticalHardwareAndSoftwareLimits() {
        assertEquals("4K", Diagnostics.practicalHardwareTier(4096, 2160))
        assertEquals("4K", Diagnostics.practicalHardwareTier(7680, 4320))
        assertEquals("1440p", Diagnostics.practicalHardwareTier(2560, 1440))
        assertEquals("1080p", Diagnostics.practicalHardwareTier(1920, 1080))
        assertEquals("720p", Diagnostics.practicalHardwareTier(1280, 720))

        assertEquals("720p", Diagnostics.practicalSoftwareTier(3840, 2160))
        assertEquals("720p", Diagnostics.practicalSoftwareTier(1920, 1080))
        assertEquals("720p", Diagnostics.practicalSoftwareTier(1280, 720))
        assertEquals("480p", Diagnostics.practicalSoftwareTier(640, 480))
    }

    @Test
    fun pushPopMotionConstantsMatchOpaqueNavigationSpec() {
        assertEquals(360, ZenkaiMotion.PAGE_ENTER_MS)
        assertEquals(320, ZenkaiMotion.PAGE_EXIT_MS)
        assertEquals(0.25f, ZenkaiMotion.PARALLAX_FACTOR, 0.0001f)
        assertEquals(0.35f, ZenkaiMotion.PAGE_SCRIM_ALPHA, 0.0001f)
    }
}
