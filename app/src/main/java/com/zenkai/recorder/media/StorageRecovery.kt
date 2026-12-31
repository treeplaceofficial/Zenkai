package com.zenkai.recorder.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import com.zenkai.recorder.App
import com.zenkai.recorder.rec.Phase
import com.zenkai.recorder.rec.Rec
import com.zenkai.recorder.rec.Reports
import com.zenkai.recorder.rec.engine.Mp4Duration
import kotlinx.coroutines.launch
import java.io.File

/**
 * Startup crash-recovery across all storage backends:
 * MediaStore (Android 10+), SAF custom folder (TREE), and direct files (Android 8-9).
 *
 * Safety policy:
 * - Empty (0-byte) stubs are cleaned up.
 * - Playable recordings have their duration patched, are remuxed into classic MP4 when possible, and published.
 * - Non-empty files that cannot be opened/repaired are NEVER silently deleted; they are marked QUARANTINED.
 */
internal object StorageRecovery {
    private enum class RecoverOutcome { RECOVERED, EMPTY_REMOVED, MISSING, QUARANTINED }

    fun recoverAll(ctx: Context, before: Long): Storage.RecoverySummary {
        if (Rec.state.value.busy) return Storage.RecoverySummary()
        Rec.set(ctx) {
            if (it.phase == Phase.IDLE) it.copy(phase = Phase.RECOVERING) else it
        }
        var saved = 0
        var quarantined = 0
        val handled = HashSet<String>()
        val alreadyQuarantined = RecoveryJournal.quarantined(ctx).mapTo(HashSet()) { it.uri }
        try {
            val prefs = runCatching { (ctx.applicationContext as App).settings.now() }.getOrNull()
            // 1. Journaled sessions (works on MediaStore, SAF, and Android 8-9 direct files).
            for (entry in RecoveryJournal.pendingBefore(ctx, before)) {
                handled += entry.uri
                val outcome = when (entry.where) {
                    Item.Where.STORE -> recoverStoreUri(ctx, entry.uri.toUri(), entry.name)
                    Item.Where.TREE -> recoverTreeUri(ctx, prefs?.folder.orEmpty(), entry.uri.toUri(), entry.name)
                    Item.Where.FILE -> recoverDirectFile(ctx, entry.filePath, entry.name)
                }
                when (outcome) {
                    RecoverOutcome.RECOVERED -> {
                        saved++
                        RecoveryJournal.complete(ctx, entry.uri)
                    }
                    RecoverOutcome.EMPTY_REMOVED, RecoverOutcome.MISSING -> RecoveryJournal.complete(ctx, entry.uri)
                    RecoverOutcome.QUARANTINED -> {
                        quarantined++
                        RecoveryJournal.markState(ctx, entry.uri, RecoveryJournal.State.QUARANTINED)
                    }
                }
            }

            // 2. Orphaned MediaStore IS_PENDING=1 rows not present in the journal (Android 10+).
            if (Build.VERSION.SDK_INT >= 29) {
                for (coll in listOf(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                )) {
                    val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DISPLAY_NAME)
                    val sel = "${MediaStore.MediaColumns.IS_PENDING}=1 AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                    val args = arrayOf("%/${Storage.FOLDER}/%")
                    val c = if (Build.VERSION.SDK_INT >= 30) {
                        ctx.contentResolver.query(
                            coll,
                            proj,
                            Bundle().apply {
                                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, sel)
                                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                            },
                            null,
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        ctx.contentResolver.query(MediaStore.setIncludePending(coll), proj, sel, args, null)
                    }
                    c?.use {
                        while (it.moveToNext()) {
                            if (it.getLong(1) >= before) continue
                            val dname = it.getString(2).orEmpty()
                            val uri = ContentUris.withAppendedId(coll, it.getLong(0))
                            val uriStr = uri.toString()
                            if (uriStr in handled || uriStr in alreadyQuarantined) continue
                            if (!coll.toString().contains("video")) {
                                val imgCheck = runCatching {
                                    ctx.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                                        val sz = fd.statSize
                                        if (sz <= 0L) return@use 0
                                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                        BitmapFactory.decodeFileDescriptor(fd.fileDescriptor, null, opts)
                                        if (opts.outWidth > 0 && opts.outHeight > 0) 1 else -1
                                    } ?: 0
                                }.getOrDefault(-1)
                                when (imgCheck) {
                                    0 -> runCatching { ctx.contentResolver.delete(uri, null, null) }
                                    1 -> runCatching {
                                        ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                                    }
                                }
                                continue
                            }
                            when (recoverStoreUri(ctx, uri, dname)) {
                                RecoverOutcome.RECOVERED -> saved++
                                RecoverOutcome.QUARANTINED -> {
                                    quarantined++
                                    RecoveryJournal.track(
                                        ctx,
                                        RecoveryJournal.Entry(
                                            sessionId = "orphan",
                                            uri = uriStr,
                                            name = dname,
                                            where = Item.Where.STORE,
                                            startedAtSec = it.getLong(1),
                                            state = RecoveryJournal.State.QUARANTINED,
                                        ),
                                    )
                                }
                                RecoverOutcome.EMPTY_REMOVED, RecoverOutcome.MISSING -> {}
                            }
                        }
                    }
                }
            }
        } finally {
            Rec.set(ctx) {
                if (it.phase == Phase.RECOVERING) it.copy(phase = Phase.IDLE) else it
            }
        }
        return Storage.RecoverySummary(saved, quarantined)
    }

    private fun noteRecovered(ctx: Context, dname: String) {
        val name = dname.removeSuffix("_zk.mp4").let { n -> if (n.endsWith(".mp4")) n else "$n.mp4" }
        val app = ctx.applicationContext as? App ?: return
        app.scope.launch { app.settings.update { p -> p.copy(recovered = p.recovered + name) } }
    }

    private fun recoverStoreUri(ctx: Context, uri: Uri, dname: String): RecoverOutcome {
        if (Build.VERSION.SDK_INT < 29) return RecoverOutcome.MISSING
        val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return RecoverOutcome.MISSING
        val (size, plays) = pfd.use { fd ->
            val sz = runCatching { fd.statSize }.getOrDefault(0L)
            sz to (sz > 0L && Storage.validateFd(fd.fileDescriptor, sz))
        }
        if (size <= 0L) {
            runCatching { ctx.contentResolver.delete(uri, null, null) }
            return RecoverOutcome.EMPTY_REMOVED
        }
        if (!plays) return RecoverOutcome.QUARANTINED
        runCatching {
            ctx.contentResolver.openFileDescriptor(uri, "rw")?.use { fd ->
                if (Remux.fragmented(fd.fileDescriptor)) {
                    Mp4Duration.patch(fd.fileDescriptor, Mp4Duration.measure(fd.fileDescriptor) + 33_000)
                }
            }
        }
        val coll = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val remuxed = runCatching { Storage.classicStore(ctx, coll, uri) }.getOrNull()
        if (remuxed != null) {
            noteRecovered(ctx, dname)
            return RecoverOutcome.RECOVERED
        }
        val published = runCatching {
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) > 0
        }.getOrDefault(false)
        if (published) {
            noteRecovered(ctx, dname)
            return RecoverOutcome.RECOVERED
        }
        return RecoverOutcome.QUARANTINED
    }

    private fun recoverTreeUri(ctx: Context, treeStr: String, uri: Uri, dname: String): RecoverOutcome {
        val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return RecoverOutcome.MISSING
        val (size, plays) = pfd.use { fd ->
            val sz = runCatching { fd.statSize }.getOrDefault(0L)
            sz to (sz > 0L && Storage.validateFd(fd.fileDescriptor, sz))
        }
        if (size <= 0L) {
            runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, uri) }
            return RecoverOutcome.EMPTY_REMOVED
        }
        if (!plays) return RecoverOutcome.QUARANTINED
        runCatching {
            ctx.contentResolver.openFileDescriptor(uri, "rw")?.use { fd ->
                if (Remux.fragmented(fd.fileDescriptor)) {
                    Mp4Duration.patch(fd.fileDescriptor, Mp4Duration.measure(fd.fileDescriptor) + 33_000)
                }
            }
        }
        runCatching { Storage.classicTree(ctx, treeStr, uri, dname) }
        noteRecovered(ctx, dname)
        return RecoverOutcome.RECOVERED
    }

    private fun recoverDirectFile(ctx: Context, filePath: String, dname: String): RecoverOutcome {
        if (filePath.isBlank()) return RecoverOutcome.MISSING
        val f = File(filePath)
        if (!f.exists()) return RecoverOutcome.MISSING
        val size = f.length()
        if (size <= 0L) {
            runCatching { f.delete() }
            return RecoverOutcome.EMPTY_REMOVED
        }
        val plays = runCatching {
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                Storage.validateFd(fd.fileDescriptor, size)
            }
        }.getOrDefault(false)
        if (!plays) return RecoverOutcome.QUARANTINED
        runCatching {
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_WRITE).use { fd ->
                if (Remux.fragmented(fd.fileDescriptor)) {
                    Mp4Duration.patch(fd.fileDescriptor, Mp4Duration.measure(fd.fileDescriptor) + 33_000)
                }
            }
        }
        val finalFile = runCatching { Storage.classicFile(ctx, f) }.getOrDefault(f)
        Storage.scan(ctx, finalFile, Storage.VIDEO)?.let { Reports.move(ctx, Uri.fromFile(finalFile), it) }
        noteRecovered(ctx, dname.ifBlank { finalFile.name })
        return RecoverOutcome.RECOVERED
    }
}
