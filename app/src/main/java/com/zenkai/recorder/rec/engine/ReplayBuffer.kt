package com.zenkai.recorder.rec.engine

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Dedicated GOP-aware circular buffer for Instant Replay (strictly separate from [SampleQueue]).
 *
 * Guarantees:
 * - Every retained video sequence begins strictly on a keyframe (`BUFFER_FLAG_KEY_FRAME`);
 *   eviction always drops an entire oldest GOP atomically so no orphan P/B frames ever remain.
 * - Audio samples are synchronized against the earliest retained video keyframe timestamp.
 * - Enforces both a rolling time window ([windowUs]) and a hard memory budget ([maxBytes])
 *   computed from actual video + audio bitrates (e.g., 50 Mbps × 15 s ≈ 94 MB video alone).
 */
class ReplayBuffer(
    private val windowUs: Long,
    private val maxBytes: Long,
) {
    companion object {
        private const val CONTAINER_OVERHEAD_FACTOR = 1.08

        /**
         * Estimates realistic RAM needed for an Instant Replay buffer at [videoBitrateBps]
         * and [audioBitrateBps] over [durationSec] seconds (including ~8% mux/frame overhead).
         */
        fun estimateMemoryBytes(
            videoBitrateBps: Long,
            durationSec: Int,
            audioBitrateBps: Long = 320_000L,
        ): Long {
            val safeDuration = durationSec.coerceAtLeast(1).toLong()
            val safeVideo = videoBitrateBps.coerceAtLeast(0L)
            val safeAudio = audioBitrateBps.coerceAtLeast(0L)
            val rawBytes = ((safeVideo + safeAudio) / 8L) * safeDuration
            return (rawBytes * CONTAINER_OVERHEAD_FACTOR).toLong()
        }
    }

    class Sample(
        val trackKind: Int,
        val data: ByteArray,
        val ptsUs: Long,
        val flags: Int,
        val isVideo: Boolean,
        val isKeyFrame: Boolean,
    )

    private class Gop(val startPtsUs: Long) {
        val videoSamples = ArrayList<Sample>()
        var bytes: Long = 0L
    }

    private val lock = ReentrantLock()
    private val gops = ArrayDeque<Gop>()
    private val audioSamples = ArrayDeque<Sample>()
    private var currentBytes = 0L
    private var latestVideoPtsUs = Long.MIN_VALUE

    @Volatile var evictedGops = 0L
        private set

    val sizeBytes: Long get() = lock.withLock { currentBytes }
    val gopCount: Int get() = lock.withLock { gops.size }

    /** Appends an encoded video or audio sample while preserving GOP boundaries and memory caps. */
    fun push(sample: Sample): Boolean = lock.withLock {
        val sampleSize = sample.data.size.toLong()
        if (sampleSize <= 0L || sampleSize > maxBytes) return@withLock false
        val copy = Sample(
            trackKind = sample.trackKind,
            data = sample.data.copyOf(),
            ptsUs = sample.ptsUs,
            flags = sample.flags,
            isVideo = sample.isVideo,
            isKeyFrame = sample.isKeyFrame,
        )
        if (copy.isVideo) {
            if (copy.isKeyFrame) {
                val gop = Gop(copy.ptsUs)
                gop.videoSamples.add(copy)
                gop.bytes += sampleSize
                gops.addLast(gop)
                currentBytes += sampleSize
            } else {
                // Never accept dependent P/B frames before an anchor keyframe exists.
                val current = gops.lastOrNull() ?: return@withLock false
                current.videoSamples.add(copy)
                current.bytes += sampleSize
                currentBytes += sampleSize
            }
            if (copy.ptsUs > latestVideoPtsUs) latestVideoPtsUs = copy.ptsUs
        } else {
            // Drop pre-keyframe audio that cannot be played against any retained video GOP.
            val firstVideoPts = gops.firstOrNull()?.startPtsUs ?: return@withLock false
            if (copy.ptsUs < firstVideoPts) return@withLock false
            audioSamples.addLast(copy)
            currentBytes += sampleSize
        }
        trimLocked()
        true
    }

    /**
     * Produces a self-contained, playable timeline snapshot starting strictly at the earliest
     * retained video keyframe, with timestamps normalized to `0 µs` and interleaved in PTS order.
     */
    fun snapshot(): List<Sample> = lock.withLock {
        val firstGop = gops.firstOrNull() ?: return@withLock emptyList()
        val originUs = firstGop.startPtsUs
        val out = ArrayList<Sample>(audioSamples.size + gops.sumOf { it.videoSamples.size })
        for (gop in gops) {
            for (v in gop.videoSamples) {
                out.add(
                    Sample(
                        trackKind = v.trackKind,
                        data = v.data.copyOf(),
                        ptsUs = (v.ptsUs - originUs).coerceAtLeast(0L),
                        flags = v.flags,
                        isVideo = true,
                        isKeyFrame = v.isKeyFrame,
                    ),
                )
            }
        }
        for (a in audioSamples) {
            if (a.ptsUs < originUs) continue
            out.add(
                Sample(
                    trackKind = a.trackKind,
                    data = a.data.copyOf(),
                    ptsUs = a.ptsUs - originUs,
                    flags = a.flags,
                    isVideo = false,
                    isKeyFrame = false,
                ),
            )
        }
        out.sortWith(compareBy<Sample> { it.ptsUs }.thenBy { if (it.isVideo) 0 else 1 })
        out
    }

    /** Releases all retained video GOPs and audio buffers. */
    fun clear() = lock.withLock {
        gops.clear()
        audioSamples.clear()
        currentBytes = 0L
        latestVideoPtsUs = Long.MIN_VALUE
    }

    private fun trimLocked() {
        // 1. Evict whole oldest GOPs once the second GOP is still within/older than the time window.
        while (gops.size > 1 && latestVideoPtsUs != Long.MIN_VALUE) {
            val nextStart = gops[1].startPtsUs
            if (latestVideoPtsUs - nextStart >= windowUs) {
                dropOldestGopLocked()
            } else {
                break
            }
        }
        // 2. Enforce hard RAM ceiling by dropping whole oldest GOPs atomically.
        while (currentBytes > maxBytes && gops.size > 1) {
            dropOldestGopLocked()
        }
        // 3. Drop audio older than the first retained video keyframe.
        pruneOrphanAudioLocked()
        // 4. Safety net if a single huge GOP + audio still exceeds maxBytes.
        while (currentBytes > maxBytes && audioSamples.isNotEmpty()) {
            val removed = audioSamples.removeFirst()
            currentBytes -= removed.data.size.toLong()
        }
    }

    private fun dropOldestGopLocked() {
        val oldest = gops.removeFirst()
        currentBytes -= oldest.bytes
        evictedGops++
        pruneOrphanAudioLocked()
    }

    private fun pruneOrphanAudioLocked() {
        val floorPts = gops.firstOrNull()?.startPtsUs ?: Long.MAX_VALUE
        while (audioSamples.isNotEmpty() && audioSamples.first().ptsUs < floorPts) {
            val removed = audioSamples.removeFirst()
            currentBytes -= removed.data.size.toLong()
        }
    }
}
