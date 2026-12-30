package com.zenkai.recorder.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock

/**
 * VFR-aware frame timestamp indexer for exact frame-by-frame stepping (`-1f` / `+1f`)
 * without relying solely on nominal `Format.frameRate`.
 */
object VfrFrameStepper {
    private const val MAX_INDEXED_FRAMES = 24_000
    private const val SCAN_BUDGET_MS = 1_200L

    /**
     * Reads actual presentation timestamps (in ms, sorted ascending) of the video track.
     * Caps memory and CPU time so very long recordings stay bounded.
     */
    fun indexVideoFramesMs(ctx: Context, uri: Uri): LongArray {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(ctx, uri, null)
            val videoTrack = (0 until ex.trackCount).firstOrNull { i ->
                ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return LongArray(0)
            ex.selectTrack(videoTrack)
            ex.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val started = SystemClock.elapsedRealtime()
            var arr = LongArray(1024)
            var count = 0
            while (count < MAX_INDEXED_FRAMES) {
                val tUs = ex.sampleTime
                if (tUs < 0L) break
                if (count == arr.size) arr = arr.copyOf(arr.size * 2)
                arr[count++] = tUs / 1000L
                if (!ex.advance()) break
                if ((count and 255) == 0 && SystemClock.elapsedRealtime() - started > SCAN_BUDGET_MS) break
            }
            val result = arr.copyOf(count)
            result.sort()
            deduplicateSorted(result)
        } catch (_: Throwable) {
            LongArray(0)
        } finally {
            runCatching { ex.release() }
        }
    }

    internal fun deduplicateSorted(sorted: LongArray): LongArray {
        if (sorted.size <= 1) return sorted
        var write = 1
        for (read in 1 until sorted.size) {
            if (sorted[read] != sorted[write - 1]) {
                sorted[write++] = sorted[read]
            }
        }
        return if (write == sorted.size) sorted else sorted.copyOf(write)
    }

    /**
     * Computes the exact next or previous frame timestamp from real VFR [timestampsMs].
     * Falls back to [fallbackStepMs] when the index is empty or [currentMs] is beyond the indexed window.
     */
    fun stepTimestampMs(
        timestampsMs: LongArray,
        currentMs: Long,
        direction: Int,
        fallbackStepMs: Long,
        durationMs: Long,
    ): Long {
        val dir = if (direction >= 0) 1 else -1
        val maxMs = durationMs.coerceAtLeast(0L)
        if (timestampsMs.isNotEmpty() && currentMs <= timestampsMs.last() + fallbackStepMs) {
            val idx = timestampsMs.binarySearch(currentMs)
            val targetIdx = if (idx >= 0) {
                (idx + dir).coerceIn(0, timestampsMs.lastIndex)
            } else {
                val insertionPoint = -idx - 1
                if (dir > 0) {
                    insertionPoint.coerceIn(0, timestampsMs.lastIndex)
                } else {
                    (insertionPoint - 1).coerceIn(0, timestampsMs.lastIndex)
                }
            }
            return timestampsMs[targetIdx].coerceIn(0L, maxMs)
        }
        return (currentMs + dir * fallbackStepMs.coerceAtLeast(8L)).coerceIn(0L, maxMs)
    }
}
