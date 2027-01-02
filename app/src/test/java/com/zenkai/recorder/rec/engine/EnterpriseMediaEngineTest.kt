package com.zenkai.recorder.rec.engine

import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.media.FrameStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test suite verifying the Universal Enterprise Media Engine RFC (Modules 1–9):
 * - Module 1: Multi-API Audio Engine graceful degradation (API 26–28 vs API 29+)
 * - Module 2: 16-pixel macroblock resolution alignment for foldables, tablets & legacy SoCs
 * - Module 3: Cross-vendor hardware codec matrix (Qualcomm/MTK/Exynos/Tensor/Kirin/Unisoc) & VBR->CBR fallback
 * - Module 4: Two-phase warm-up gate (eliminating cold-start spike) & zero-alloc SampleQueue buffer pool
 * - Module 5: Deterministic sample-counter AudioPtsClock (immune to OS read jitter)
 * - Module 9: Adaptive VFR-aware telemetry (100 ms static screen repeats are not counted as drops)
 */
class EnterpriseMediaEngineTest {

    // ---- Module 1: Multi-API Audio Engine ----

    @Test
    fun api26To28GracefullyDegradesInternalAudioOptions() {
        val innerOnly = Prefs(audio = Prefs.AUDIO_INNER)
        val both = Prefs(audio = Prefs.AUDIO_BOTH, split = true, audioDucking = true)
        val micOnly = Prefs(audio = Prefs.AUDIO_MIC)
        val none = Prefs(audio = Prefs.AUDIO_NONE)

        for (api in listOf(26, 27, 28)) {
            assertEquals("API $api must disable inner-only audio", Prefs.AUDIO_NONE, innerOnly.effectiveAudio(api))
            assertEquals("API $api must degrade BOTH to MIC", Prefs.AUDIO_MIC, both.effectiveAudio(api))
            assertEquals("API $api must preserve MIC", Prefs.AUDIO_MIC, micOnly.effectiveAudio(api))
            assertEquals("API $api must preserve NONE", Prefs.AUDIO_NONE, none.effectiveAudio(api))
            assertFalse("API $api must never need inner capture", both.withEffectiveAudio(api).needsInner)
            assertTrue("API $api degraded BOTH still records mic", both.withEffectiveAudio(api).needsMic)
        }

        for (api in listOf(29, 30, 34, 35, 36, 37)) {
            assertEquals(Prefs.AUDIO_INNER, innerOnly.effectiveAudio(api))
            assertEquals(Prefs.AUDIO_BOTH, both.effectiveAudio(api))
            assertTrue(both.withEffectiveAudio(api).needsInner)
        }
    }

    // ---- Module 2: Dynamic Foldable / Tablet Macroblock Alignment ----

    @Test
    fun alignDimensionFloorsTo16PxMacroblocksForFoldablesAndTablets() {
        // Common foldable, tablet, and smartphone widths/heights
        assertEquals(1072, Geometry.alignDimension(1080, 16))
        assertEquals(2656, Geometry.alignDimension(2670, 16))
        assertEquals(2208, Geometry.alignDimension(2208, 16)) // Galaxy Z Fold inner
        assertEquals(1808, Geometry.alignDimension(1812, 16)) // Galaxy Z Fold inner short side
        assertEquals(1200, Geometry.alignDimension(1200, 16))
        assertEquals(16, Geometry.alignDimension(7, 16)) // minimum clamp
        assertTrue(Geometry.alignDimension(1081, 16) % 16 == 0)
        assertTrue(Geometry.alignDimension(2401, 16) % 16 == 0)
    }

    // ---- Module 3: Cross-Vendor Hardware Codec Matrix & VBR->CBR Fallback ----

    @Test
    fun hardwareCodecClassifierRecognizesAllMajorSoCsAndRejectsSoftware() {
        val hardware = listOf(
            "OMX.qcom.video.encoder.hevc",
            "c2.qti.hevc.encoder",
            "OMX.MTK.VIDEO.ENCODER.AVC",
            "c2.mtk.hevc.encoder",
            "OMX.Exynos.AVC.Encoder",
            "c2.exynos.hevc.encoder",
            "c2.google.hevc.encoder",
            "OMX.hisi.video.encoder.avc",
            "c2.hisi.video.encoder.hevc",
            "OMX.sprd.h264.encoder",
            "c2.unisoc.avc.encoder",
            "OMX.IMG.TOPAZ.VIDEO.Encoder",
            "OMX.Intel.VideoEncoder.AVC",
            "OMX.Nvidia.h264.encoder",
        )
        for (name in hardware) {
            assertTrue("Expected hardware codec: $name", Encoders.isHardwareCodecName(name))
        }

        val software = listOf(
            "OMX.google.h264.encoder",
            "c2.android.avc.encoder",
            "c2.android.hevc.encoder",
            "c2.android.av1.encoder",
            "OMX.ffmpeg.h264.encoder",
            "c2.sec.sw.avc.encoder",
        )
        for (name in software) {
            assertFalse("Expected software codec: $name", Encoders.isHardwareCodecName(name))
        }
    }

    @Test
    fun ladderFallsBackFromUnsupportedVbrToCbrSafely() {
        val cbrOnlyCoder = object : Ladder.Coder {
            override val name = "OMX.MTK.VIDEO.ENCODER.AVC"
            override val mime = "video/avc"
            override val hardware = true
            override val align = 16 to 16
            override val bitrates = 1_000_000..50_000_000
            override val modes = setOf(Ladder.CBR)
            override val profile = 8
            override fun size(w: Int, h: Int) = w % 16 == 0 && h % 16 == 0
            override fun topRate(w: Int, h: Int) = 60
            override fun decodes(w: Int, h: Int) = true
        }
        val rungs = Ladder.rungs(
            Ladder.Want("video/avc", 1080, 2400, 60, 20_000_000, mode = 0 /* VBR */, keySec = 4),
            listOf(cbrOnlyCoder),
        )
        assertTrue(rungs.isNotEmpty())
        assertEquals("Unsupported VBR must fall back to CBR", Ladder.CBR, rungs.first().mode)
        assertEquals(0, rungs.first().w % 16)
        assertEquals(0, rungs.first().h % 16)
    }

    // ---- Module 4: Two-Phase Warm-up Gate & Zero-Allocation SampleQueue Pool ----

    @Test
    fun warmupGateEliminatesColdStartSpikeAndOpensOnCleanPostWarmupKeyframe() {
        val gate = WarmupGate(warmupUs = 180_000L, maxWaitUs = 650_000L)
        var syncRequests = 0

        // Simulate cold-start 91.68 ms spike at frame 0->1, followed by steady 8.33 ms (120 FPS) frames
        val frames = listOf(
            0L to true,          // cold-start keyframe -> discarded
            91_680L to false,    // 91.68 ms GPU GraphicBuffer allocation spike -> discarded
            100_013L to false,
            150_000L to false,   // triggers sync request at warmupUs - 30 ms
            175_000L to false,   // still inside 180 ms warmup
            183_333L to false,   // past 180 ms, waiting for clean keyframe
            191_666L to true,    // clean post-warmup keyframe -> gate opens!
            200_000L to false,   // normal 8.33 ms frame -> accepted
        )

        val accepted = mutableListOf<Long>()
        for ((pts, key) in frames) {
            if (gate.accept(pts, key) { syncRequests++ }) {
                accepted += pts
            }
        }

        assertTrue("Gate must open on clean keyframe", gate.isOpen)
        assertEquals(191_666L, gate.sessionStartUs)
        assertEquals(listOf(191_666L, 200_000L), accepted)
        assertTrue("Sync frame must be requested right before warm-up ends", syncRequests >= 1)
        assertEquals(6L, gate.discardedWarmupFrames)
        // Verify accepted frame interval has zero cold-start spike (8.334 ms <= 16.7 ms)
        assertTrue((accepted[1] - accepted[0]) <= 16_700L)
    }

    @Test
    fun warmupGateSafetyCeilingPreventsStallWithoutKeyframe() {
        val gate = WarmupGate(warmupUs = 180_000L, maxWaitUs = 650_000L)
        var syncs = 0
        assertFalse(gate.accept(0L, false) { syncs++ })
        assertFalse(gate.accept(200_000L, false) { syncs++ })
        assertFalse(gate.accept(400_000L, false) { syncs++ })
        assertTrue("Must open at safety ceiling", gate.accept(660_000L, false) { syncs++ })
        assertTrue(syncs >= 2)
    }

    @Test
    fun sampleQueuePoolReusesBorrowedBuffersWithZeroSteadyStateAllocations() {
        val q = SampleQueue(maxBytes = 1024 * 1024, maxItems = 64)
        val b1 = q.borrow(12_000)
        assertTrue(b1.size >= 12_000)
        val item1 = SampleQueue.Item(0, b1, ptsUs = 1000L, flags = 1, isVideo = true, isKeyFrame = true, length = 12_000, pooled = true)
        assertTrue(q.offer(item1))
        assertEquals(12_000L, q.sizeBytes)

        val taken = q.take()!!
        q.recycle(taken)

        // Second borrow of similar size should hit the pool and return the exact same array instance.
        val b2 = q.borrow(11_500)
        assertTrue("Expected pooled buffer reuse", b1 === b2)
        assertEquals(1L, q.poolHits)
        q.close()
    }

    // ---- Module 5: Deterministic Sample-Counter Audio PTS Clock ----

    @Test
    fun audioPtsClockIsImmuneToOsReadJitterAndPreservesExactSampleSpacing() {
        val clock = AudioPtsClock(sampleRate = 48_000)
        val block = 1024 // 21_333.333... us per block
        val startUs = 10_000_000L

        // Feed 10 blocks with +/- 12 ms OS scheduler jitter on observed timestamps
        val jitterOffsets = longArrayOf(0, +11_000, -9_500, +14_000, -12_000, +5_000, -8_000, +10_000, -6_000, +3_000)
        val ptsList = mutableListOf<Long>()
        for (i in jitterOffsets.indices) {
            val ideal = startUs + (i.toLong() * block * 1_000_000L) / 48_000L
            ptsList += clock.nextPtsUs(block, ideal + jitterOffsets[i])
        }

        // Every consecutive block must be spaced by exact sample duration (21_333 or 21_334 us), zero jitter!
        for (i in 1 until ptsList.size) {
            val delta = ptsList[i] - ptsList[i - 1]
            assertTrue("Expected exact 21333..21334 us spacing, got $delta", delta in 21_333L..21_334L)
        }
        assertEquals(10L * block, clock.totalFrames)
    }

    // ---- Module 9: Adaptive VFR Telemetry Accuracy ----

    @Test
    fun frameStatsClassifies100msAdaptiveVfrStaticRepeatsSeparatelyFromDrops() {
        // 240 active 120 FPS frames (8.333 ms each), then 5 static-screen adaptive VFR repeats (100 ms each),
        // then 240 active 120 FPS frames again.
        val pts = ArrayList<Long>(500)
        var t = 0L
        for (i in 0 until 240) { pts += t; t += 8_333L }
        for (i in 0 until 5) { pts += t; t += 100_000L } // KEY_REPEAT_PREVIOUS_FRAME_AFTER = 100 ms
        for (i in 0 until 240) { pts += t; t += 8_333L }

        val r = FrameStats.of(pts.toLongArray())!!
        assertTrue("Must detect adaptive VFR static intervals", r.isAdaptiveVfr)
        assertEquals(5, r.vfrStaticGaps)
        assertEquals("Static VFR repeats must never inflate droppedEstimate", 0, r.droppedEstimate)
        assertEquals("Active motion must be 100% steady (<0.5% deviations)", 0.0, r.activeOffShare, 0.001)
        assertTrue("Active motion must report steady", r.activeSteady)
        assertTrue("Active p95 must stay within 8.33-8.40 ms", r.activeP95Ms <= 8.40)
        assertTrue("Active p99 must stay <= 9.50 ms", r.activeP99Ms <= 9.50)
        assertEquals(120.0, r.activeAvgFps, 0.5)
    }

    // ---- Section 4 & 11: 7-State Capability Model & 2-State Auto-rotate ----

    @Test
    fun capabilityStatusCoversAllSevenRequiredHardwareStates() {
        assertEquals(7, DeviceCapabilitiesRepository.CapabilityStatus.entries.size)
        val names = DeviceCapabilitiesRepository.CapabilityStatus.entries.map { it.name }.toSet()
        assertTrue("SUPPORTED" in names)
        assertTrue("UNSUPPORTED" in names)
        assertTrue("RESTRICTED_BY_OS" in names)
        assertTrue("RESTRICTED_BY_OEM" in names)
        assertTrue("REQUIRES_PERMISSION" in names)
        assertTrue("TEMPORARILY_UNAVAILABLE" in names)
        assertTrue("UNKNOWN_NOT_TESTED" in names)
    }

    @Test
    fun uiAutoRotateHasStrictlyTwoStatesWithLegacyMigration() {
        assertTrue(Prefs(uiRotation = Prefs.UI_ROTATION_AUTO).uiAutoRotate)
        assertTrue(Prefs(uiRotation = Prefs.UI_ROTATION_SYSTEM).uiAutoRotate)
        assertFalse(Prefs(uiRotation = Prefs.UI_ROTATION_LOCKED).uiAutoRotate)
        assertFalse(Prefs(uiRotation = Prefs.UI_ROTATION_PORTRAIT).uiAutoRotate)
    }
}
