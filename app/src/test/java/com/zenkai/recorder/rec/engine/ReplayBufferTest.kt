package com.zenkai.recorder.rec.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the dedicated GOP-aware Instant Replay buffer (Section 10). */
class ReplayBufferTest {
    private fun video(ptsUs: Long, size: Int, key: Boolean) =
        ReplayBuffer.Sample(trackKind = 0, data = ByteArray(size) { (ptsUs and 0xFF).toByte() }, ptsUs = ptsUs, flags = if (key) 1 else 0, isVideo = true, isKeyFrame = key)

    private fun audio(ptsUs: Long, size: Int) =
        ReplayBuffer.Sample(trackKind = 1, data = ByteArray(size), ptsUs = ptsUs, flags = 0, isVideo = false, isKeyFrame = false)

    @Test
    fun estimateMemoryBytesAccountsForRealisticHighBitrateVideo() {
        // 50 Mbps = 6.25 MB/s -> 15 s video alone ≈ 93.75 MB (plus audio + ~8% overhead)
        val mem15 = ReplayBuffer.estimateMemoryBytes(videoBitrateBps = 50_000_000L, durationSec = 15, audioBitrateBps = 0L)
        val mem30 = ReplayBuffer.estimateMemoryBytes(videoBitrateBps = 50_000_000L, durationSec = 30, audioBitrateBps = 0L)
        assertTrue("15s at 50 Mbps must be >= 93.75 MB, got $mem15", mem15 >= 93_750_000L)
        assertTrue("30s at 50 Mbps must be >= 187.5 MB, got $mem30", mem30 >= 187_500_000L)
        assertEquals(mem15 * 2L, mem30)
    }

    @Test
    fun rejectsOrphanNonKeyFramesAndPreKeyframeAudio() {
        val buf = ReplayBuffer(windowUs = 15_000_000L, maxBytes = 10_000_000L)
        assertFalse(buf.push(video(1000L, 100, key = false)))
        assertFalse(buf.push(audio(1000L, 50)))
        assertEquals(0, buf.gopCount)
        assertEquals(0L, buf.sizeBytes)
        assertTrue(buf.snapshot().isEmpty())
    }

    @Test
    fun atomicGopEvictionPreservesPlayableKeyframeStartAndSyncedAudio() {
        val buf = ReplayBuffer(windowUs = 4_000_000L, maxBytes = 1000L)
        // GOP 1: t=1s..2s (300B video + 50B audio)
        assertTrue(buf.push(video(1_000_000L, 200, key = true)))
        assertTrue(buf.push(audio(1_100_000L, 50)))
        assertTrue(buf.push(video(1_500_000L, 100, key = false)))
        // GOP 2: t=3s..4s (300B video + 50B audio)
        assertTrue(buf.push(video(3_000_000L, 200, key = true)))
        assertTrue(buf.push(audio(3_200_000L, 50)))
        assertTrue(buf.push(video(3_500_000L, 100, key = false)))
        // GOP 3: t=5s..6s (400B video + 50B audio) -> pushes total past 1000B -> GOP 1 + its audio evicted atomically!
        assertTrue(buf.push(video(5_000_000L, 300, key = true)))
        assertTrue(buf.push(audio(5_200_000L, 50)))
        assertTrue(buf.push(video(5_500_000L, 100, key = false)))

        assertTrue("Buffer must stay strictly within maxBytes", buf.sizeBytes <= 1000L)
        assertTrue("At least one full GOP must have been evicted", buf.evictedGops >= 1L)

        val snap = buf.snapshot()
        assertTrue(snap.isNotEmpty())
        val firstVideo = snap.first { it.isVideo }
        assertTrue("Snapshot must always begin on a video keyframe", firstVideo.isKeyFrame)
        assertEquals("Snapshot origin must be normalized to 0 us", 0L, firstVideo.ptsUs)
        assertTrue("No orphan audio from evicted GOP may remain", snap.none { !it.isVideo && it.ptsUs < 0L })

        buf.clear()
        assertEquals(0L, buf.sizeBytes)
        assertEquals(0, buf.gopCount)
    }
}
