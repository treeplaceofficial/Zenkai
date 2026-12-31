package com.zenkai.recorder.rec

import android.content.Context
import android.net.Uri
import android.util.Log
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.media.RecoveryJournal
import com.zenkai.recorder.media.Remux
import com.zenkai.recorder.media.Storage
import com.zenkai.recorder.rec.engine.Mp4Duration

/**
 * Manages crash-safe tracking and safe finalization (duration patch, classic MP4 remux,
 * quarantine on corruption, discard only on empty 0-byte files) for [CaptureService] outputs.
 */
internal object CaptureOutputManager {
    private const val TAG = "CaptureOutput"

    fun track(ctx: Context, sessionId: String, o: Storage.Out, partIndex: Int) {
        RecoveryJournal.track(
            ctx,
            RecoveryJournal.Entry(
                sessionId = sessionId,
                uri = o.uri.toString(),
                name = o.name,
                where = o.where,
                filePath = o.filePath,
                startedAtSec = System.currentTimeMillis() / 1000,
                state = RecoveryJournal.State.RECORDING,
                partIndex = partIndex,
            ),
        )
    }

    /**
     * Finalizes a recording output without ever silently deleting non-empty user data:
     * - If playable (even if encoder stop timed out), patches duration if needed, remuxes to classic MP4, and commits.
     * - If non-empty and unplayable, leaves the file intact on disk and marks it QUARANTINED in RecoveryJournal.
     * - Only truly empty (0-byte) files are discarded.
     */
    fun finalize(
        ctx: Context,
        p: Prefs,
        o: Storage.Out,
        ok: Boolean,
        writerAlive: Boolean = false,
        progress: (Float) -> Unit = {},
    ): Uri? {
        val origUri = o.uri.toString()
        if (writerAlive) {
            // mux-writer or encoder stop timed out and may still hold/write o.pfd:
            // NEVER run MediaExtractor, Mp4Duration.patch, Storage.classic, commit, or discard concurrently.
            Log.e(TAG, "skipping finalizeOutput while writer thread is still alive; leaving file quarantined for next-start recovery")
            RecoveryJournal.markState(ctx, origUri, RecoveryJournal.State.QUARANTINED)
            return null
        }
        RecoveryJournal.markState(ctx, origUri, RecoveryJournal.State.FINALIZING)
        val playable = o.playable()
        if (playable) {
            if (!ok && Remux.fragmented(o.pfd.fileDescriptor)) {
                runCatching {
                    val dur = Mp4Duration.measure(o.pfd.fileDescriptor) + 33_000
                    Mp4Duration.patch(o.pfd.fileDescriptor, dur)
                }
            }
            val finalOut = Storage.classic(ctx, p, o, progress)
            val committed = runCatching { finalOut.commit() }.getOrNull()
            if (committed != null) {
                RecoveryJournal.complete(ctx, origUri)
                RecoveryJournal.complete(ctx, finalOut.uri.toString())
                return committed
            }
            // commit() failed: preserve file intact for recovery (abandonForRecovery works because done stays false on commit failure).
            finalOut.abandonForRecovery()
            RecoveryJournal.markState(ctx, finalOut.uri.toString(), RecoveryJournal.State.QUARANTINED)
            return null
        }
        if (o.hasData()) {
            Log.w(TAG, "unfinished recording has data (${o.statSize()} B) but is not playable: quarantined for recovery")
            o.abandonForRecovery()
            RecoveryJournal.markState(ctx, origUri, RecoveryJournal.State.QUARANTINED)
            return null
        }
        o.discard()
        RecoveryJournal.complete(ctx, origUri)
        return null
    }
}
