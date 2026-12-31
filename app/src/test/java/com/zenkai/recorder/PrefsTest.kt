package com.zenkai.recorder

import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.core.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {
    @Test fun savingSpaceIsSmallAndSlow() {
        val p = Settings.profile(Prefs(bitrate = 90_000), 4)
        assertEquals(4, p.profile); assertEquals(720, p.resolution); assertEquals(30, p.fps); assertEquals(0, p.bitrate); assertTrue(p.codecAuto)
    }

    /** 1.4.1 lowered the bitrate by itself; 1.2 wrote "off" for everybody. The switch starts as 1.4.1 worked, then the person's word counts. */
    @Test fun heatSwitchStartsOnThenStaysAsChosen() {
        assertTrue(Settings.migrated(Prefs(version = 3, heatSave = false), light = false).heatSave)
        assertTrue(Settings.migrated(Prefs(version = 4, heatSave = false), light = false).heatSave)
        assertFalse(Settings.migrated(Prefs(version = 5, heatSave = false), light = false).heatSave)
    }

    @Test fun updateKeepsWhatWasChosen() {
        val p = Settings.migrated(Prefs(version = 3, fps = 90, micDevice = "15:bottom", favs = setOf("a.mp4"), libSort = 2), light = true)
        assertEquals(90, p.fps); assertEquals("15:bottom", p.micDevice); assertEquals(setOf("a.mp4"), p.favs); assertEquals(2, p.libSort)
    }

    @Test fun aSmallPhoneStartsLighter() {
        val p = Settings.migrated(Prefs(), light = true)
        assertEquals(720, p.resolution); assertEquals(30, p.fps)
    }

    @Test fun ownProfileSurvivesSwitchingThroughPresets() {
        val customized = Settings.own(Prefs()) {
            it.copy(resolution = 1440, fps = 90, bitrate = 28_000, codecAuto = false, hevc = true, av1 = false, engine = 0, bitrateMode = 1)
        }
        assertEquals(0, customized.profile)
        val afterSpaceSaving = Settings.profile(customized, 4)
        assertEquals(4, afterSpaceSaving.profile)
        assertEquals(720, afterSpaceSaving.resolution)
        assertEquals(30, afterSpaceSaving.fps)
        val afterMax = Settings.profile(afterSpaceSaving, 3)
        assertEquals(3, afterMax.profile)
        assertEquals(0, afterMax.resolution)
        val afterStability = Settings.profile(afterMax, 1)
        assertEquals(1, afterStability.profile)
        assertEquals(1080, afterStability.resolution)

        val restored = Settings.profile(afterStability, 0)
        assertEquals(0, restored.profile)
        assertEquals(1440, restored.resolution)
        assertEquals(90, restored.fps)
        assertEquals(28_000, restored.bitrate)
        assertFalse(restored.codecAuto)
        assertTrue(restored.hevc)
        assertFalse(restored.av1)
        assertEquals(0, restored.engine)
        assertEquals(1, restored.bitrateMode)
    }

    @Test fun legacyOwnProfileIsSnapshottedBeforePresetSwitch() {
        val legacy = Prefs(profile = 0, resolution = 1080, fps = 120, bitrate = 45_000, codecAuto = false, hevc = true, ownProfile = "")
        val switched = Settings.profile(legacy, 2)
        assertEquals(60, switched.fps)
        val back = Settings.profile(switched, 0)
        assertEquals(1080, back.resolution)
        assertEquals(120, back.fps)
        assertEquals(45_000, back.bitrate)
        assertFalse(back.codecAuto)
        assertTrue(back.hevc)
    }
}
