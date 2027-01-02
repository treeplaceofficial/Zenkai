package com.zenkai.recorder.rec.engine

import android.os.SystemClock

/**
 * Unified monotonic hardware clock shared across VideoEncoder, AudioCapture, and Mux.
 *
 * Uses `SystemClock.elapsedRealtimeNanos()` (CLOCK_BOOTTIME), which is strictly monotonic,
 * immune to NTP/network wall-clock adjustments, and matches `AudioTimestamp.TIMEBASE_BOOTTIME`
 * as well as SurfaceFlinger / VirtualDisplay timestamps on Android 10–17.
 */
object MediaClock {
    fun nowNs(): Long = SystemClock.elapsedRealtimeNanos()
    fun nowUs(): Long = SystemClock.elapsedRealtimeNanos() / 1_000L
}

/**
 * Two-phase encoder warm-up gate eliminating the cold-start frame-interval spike (e.g. 91.68 ms)
 * while GPU / MediaCodec allocates its initial GraphicBuffer pool.
 *
 * - Phase 1 (`elapsed < warmupUs`): discards initial warm-up buffers and requests a clean sync
 *   frame right before the warm-up window closes.
 * - Phase 2 (`elapsed >= warmupUs`): opens strictly on the first keyframe (`BUFFER_FLAG_KEY_FRAME`),
 *   latching [sessionStartUs] as the authoritative A/V timeline origin.
 * - Safety ceiling (`maxWaitUs`): prevents stalling indefinitely on completely static screens.
 */
internal class WarmupGate(
    private val warmupUs: Long = DEFAULT_WARMUP_US,
    private val maxWaitUs: Long = DEFAULT_MAX_WAIT_US,
) {
    companion object {
        /** Minimal warm-up window strictly sized to clear the measured 91.68 ms cold-start GraphicBuffer spike. */
        const val DEFAULT_WARMUP_US = 120_000L
        const val DEFAULT_MAX_WAIT_US = 500_000L
        private const val SYNC_LEAD_US = 25_000L
    }

    private var firstSeenUs = Long.MIN_VALUE
    private var syncRequested = false
    private var retrySyncRequested = false
    @Volatile var isOpen = warmupUs <= 0L
        private set
    @Volatile var sessionStartUs = -1L
        private set
    @Volatile var discardedWarmupFrames = 0L
        private set

    /**
     * Evaluates an encoded video frame at [rawUs] (monotonic microseconds).
     * Returns `true` when the frame should be written to the muxer, `false` while warming up.
     */
    fun accept(rawUs: Long, isKeyFrame: Boolean, requestSync: () -> Unit): Boolean {
        if (isOpen) {
            if (sessionStartUs < 0L) sessionStartUs = rawUs
            return true
        }
        if (firstSeenUs == Long.MIN_VALUE) {
            firstSeenUs = rawUs
        }
        val elapsed = (rawUs - firstSeenUs).coerceAtLeast(0L)
        if (elapsed < warmupUs) {
            discardedWarmupFrames++
            if (!syncRequested && elapsed >= (warmupUs - SYNC_LEAD_US).coerceAtLeast(0L)) {
                syncRequested = true
                requestSync()
            }
            return false
        }
        if (isKeyFrame) {
            isOpen = true
            sessionStartUs = rawUs
            return true
        }
        if (!syncRequested) {
            syncRequested = true
            requestSync()
        } else if (!retrySyncRequested && elapsed >= warmupUs + 150_000L) {
            retrySyncRequested = true
            requestSync()
        }
        if (elapsed >= maxWaitUs) {
            // Hard safety fallback so a static screen or stubborn OMX driver never stalls recording.
            isOpen = true
            sessionStartUs = rawUs
            return true
        }
        discardedWarmupFrames++
        return false
    }
}

/**
 * Deterministic sample-counter audio PTS generator anchored to monotonic hardware time.
 *
 * Computes `ptsUs = anchorUs + (totalFrames * 1_000_000L) / sampleRate`, removing OS scheduler
 * jitter from `AudioRecord.read()` wake-ups while gently correcting genuine crystal drift only
 * if hardware timestamps diverge past [DRIFT_THRESHOLD_US].
 */
internal class AudioPtsClock(
    private val sampleRate: Int,
) {
    companion object {
        private const val DRIFT_THRESHOLD_US = 25_000L
        private const val DRIFT_CORRECTION_FRACTION = 0.05
    }

    private var anchorUs = Long.MIN_VALUE
    var totalFrames: Long = 0L
        private set

    /**
     * Returns the deterministic PTS (in microseconds) for the next [frameCount] audio frames
     * given a monotonic hardware observation [observedStartUs] (e.g. from `AudioTimestamp` or
     * `MediaClock.nowUs() - blockUs`).
     */
    fun nextPtsUs(frameCount: Int, observedStartUs: Long): Long {
        if (anchorUs == Long.MIN_VALUE) {
            anchorUs = observedStartUs
        }
        val expectedUs = anchorUs + (totalFrames * 1_000_000L) / sampleRate
        val drift = observedStartUs - expectedUs
        if (kotlin.math.abs(drift) > DRIFT_THRESHOLD_US) {
            // Smoothly absorb real hardware clock drift without introducing audible discontinuities.
            anchorUs += (drift * DRIFT_CORRECTION_FRACTION).toLong()
        }
        val pts = anchorUs + (totalFrames * 1_000_000L) / sampleRate
        totalFrames += frameCount.coerceAtLeast(0)
        return pts
    }

    fun reset() {
        anchorUs = Long.MIN_VALUE
        totalFrames = 0L
    }
}
