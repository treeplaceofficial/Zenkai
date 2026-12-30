package com.zenkai.recorder.media

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Durable journal of recordings currently being written or finalized across all storage backends
 * (MediaStore, SAF tree, and Android 8-9 direct files).
 *
 * Uses a plain percent-escaped line format with strict full-file validation, atomic temp-file
 * replacement for both `.bak` and primary files, explicit `fd.sync()` durability tracking,
 * and parent-directory fsync where supported.
 */
object RecoveryJournal {
    enum class State { RECORDING, FINALIZING, QUARANTINED }

    data class Entry(
        val sessionId: String,
        val uri: String,
        val name: String,
        val where: Item.Where,
        val filePath: String = "",
        val startedAtSec: Long,
        val state: State = State.RECORDING,
        val partIndex: Int = 1,
    )

    /** Structured parse result distinguishing clean files from partially corrupted ones. */
    data class ParseResult(
        val entries: List<Entry>,
        val corruptedLines: Int,
        val hasHeader: Boolean,
    ) {
        val isFullyValid: Boolean
            get() = corruptedLines == 0 && (hasHeader || entries.isNotEmpty())
    }

    private const val TAG = "RecoveryJournal"
    private const val FILE_NAME = "recovery_journal.txt"
    private const val HEADER = "#ZENKAI_JOURNAL_V1"

    private fun store(ctx: Context) = Store(File(ctx.filesDir, FILE_NAME))

    @Synchronized
    fun track(ctx: Context, entry: Entry) = store(ctx).upsert(entry)

    @Synchronized
    fun markState(ctx: Context, uri: String, state: State): Boolean = store(ctx).markState(uri, state)

    @Synchronized
    fun complete(ctx: Context, uri: String): Boolean = store(ctx).remove(uri)

    @Synchronized
    fun pendingBefore(ctx: Context, beforeSec: Long): List<Entry> = store(ctx).pendingBefore(beforeSec)

    @Synchronized
    fun quarantined(ctx: Context): List<Entry> = store(ctx).list().filter { it.state == State.QUARANTINED }

    @Synchronized
    fun all(ctx: Context): List<Entry> = store(ctx).list()

    /**
     * File-backed journal store. Separated from [Context] for deterministic unit testing.
     */
    internal class Store(
        private val file: File,
        private val syncFd: (FileDescriptor) -> Unit = { it.sync() },
    ) {
        private val backupFile: File get() = File(file.parentFile, "${file.name}.bak")
        private val corruptCopyFile: File get() = File(file.parentFile, "${file.name}.corrupt")

        /** False if the most recent `fd.sync()` failed (durability could not be confirmed). */
        @Volatile
        var lastSyncDurable: Boolean = true
            private set

        fun list(): List<Entry> {
            val primary = readDetailed(file)
            if (primary != null && primary.isFullyValid) return primary.entries

            val backup = readDetailed(backupFile)
            if (backup != null && backup.isFullyValid) {
                if (primary != null && primary.corruptedLines > 0) {
                    runCatching { file.copyTo(corruptCopyFile, overwrite = true) }
                }
                return backup.entries
            }
            return primary?.entries ?: backup?.entries ?: emptyList()
        }

        private fun readDetailed(target: File): ParseResult? {
            if (!target.exists() || target.length() == 0L) return null
            val text = runCatching { target.readText(Charsets.UTF_8) }.getOrNull() ?: return null
            return parseDetailed(text)
        }

        fun upsert(entry: Entry) {
            val entries = list().filterNot { it.uri == entry.uri }.toMutableList()
            entries.add(entry)
            save(entries)
        }

        fun markState(uri: String, state: State): Boolean {
            val entries = list()
            var changed = false
            val updated = entries.map {
                if (it.uri == uri) {
                    changed = true
                    it.copy(state = state)
                } else it
            }
            if (changed) save(updated)
            return changed
        }

        fun remove(uri: String): Boolean {
            val entries = list()
            val remaining = entries.filterNot { it.uri == uri }
            if (remaining.size == entries.size) return false
            save(remaining)
            return true
        }

        /** Entries from earlier processes (started strictly before [beforeSec]) that still need recovery. */
        fun pendingBefore(beforeSec: Long): List<Entry> =
            list().filter { it.startedAtSec < beforeSec && it.state != State.QUARANTINED }

        /** Writes [bytes] to [target], flushes, and explicitly tracks `fd.sync()` durability. */
        private fun writeSynced(target: File, bytes: ByteArray): Boolean {
            var synced = true
            FileOutputStream(target).use { fos ->
                fos.write(bytes)
                fos.flush()
                try {
                    syncFd(fos.fd)
                } catch (t: Throwable) {
                    synced = false
                    lastSyncDurable = false
                    runCatching { Log.e(TAG, "fd.sync failed for ${target.name}", t) }
                }
            }
            return synced
        }

        private fun atomicReplace(tmp: File, dest: File, fallbackBytes: ByteArray): Boolean {
            val moved = runCatching {
                Files.move(
                    tmp.toPath(),
                    dest.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
                true
            }.getOrElse {
                tmp.renameTo(dest) || runCatching {
                    Files.move(
                        tmp.toPath(),
                        dest.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                    true
                }.getOrDefault(false)
            }
            if (!moved) {
                writeSynced(dest, fallbackBytes)
                runCatching { tmp.delete() }
            }
            fsyncParentDir(dest.parentFile)
            return moved
        }

        private fun fsyncParentDir(dir: File?) {
            if (dir == null || !dir.isDirectory) return
            runCatching {
                FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { ch ->
                    ch.force(true)
                }
            }
        }

        private fun save(entries: List<Entry>) {
            file.parentFile?.mkdirs()
            lastSyncDurable = true
            val bodyBytes = format(entries).toByteArray(Charsets.UTF_8)

            // 1. Preserve last KNOWN-GOOD primary in .bak via temp+atomic replace.
            //    NEVER overwrite .bak if primary is corrupted or partially truncated.
            if (entries.isNotEmpty() && file.exists() && file.length() > 0L) {
                val primaryState = readDetailed(file)
                if (primaryState != null && primaryState.isFullyValid) {
                    val primaryBytes = runCatching { file.readBytes() }.getOrNull()
                    if (primaryBytes != null && primaryBytes.isNotEmpty()) {
                        val bakTmp = File(file.parentFile, "${backupFile.name}.tmp")
                        writeSynced(bakTmp, primaryBytes)
                        atomicReplace(bakTmp, backupFile, primaryBytes)
                    }
                }
            }

            // 2. Write and fsync primary temp file, then atomically replace primary.
            val tmp = File(file.parentFile, "${file.name}.tmp")
            writeSynced(tmp, bodyBytes)
            atomicReplace(tmp, file, bodyBytes)

            // 3. When journal is genuinely empty, remove stale .bak so completed entries can never resurrect.
            if (entries.isEmpty() && backupFile.exists()) {
                runCatching { backupFile.delete() }
                fsyncParentDir(file.parentFile)
            }
        }
    }

    internal fun format(entries: List<Entry>): String = buildString {
        append(HEADER).append('\n')
        for (e in entries) {
            append(esc(e.sessionId)).append('|')
            append(esc(e.uri)).append('|')
            append(esc(e.name)).append('|')
            append(e.where.name).append('|')
            append(esc(e.filePath)).append('|')
            append(e.startedAtSec).append('|')
            append(e.state.name).append('|')
            append(e.partIndex).append('\n')
        }
    }

    internal fun parseDetailed(text: String): ParseResult {
        val out = ArrayList<Entry>()
        var corrupted = 0
        var hasHeader = false
        var firstNonBlankSeen = false
        for (raw in text.lineSequence()) {
            if (raw.isBlank()) continue
            if (!firstNonBlankSeen) {
                firstNonBlankSeen = true
                if (raw.trim() == HEADER) {
                    hasHeader = true
                    continue
                }
            }
            if (raw.startsWith('#')) {
                // Unexpected comment line after header -> treat as corrupted line.
                corrupted++
                continue
            }
            val parts = raw.split('|')
            if (parts.size != 8) {
                corrupted++
                continue
            }
            val where = runCatching { Item.Where.valueOf(parts[3]) }.getOrNull()
            val started = parts[5].toLongOrNull()
            val state = runCatching { State.valueOf(parts[6]) }.getOrNull()
            val partIdx = parts[7].toIntOrNull()
            val uri = unesc(parts[1])
            if (where == null || started == null || state == null || partIdx == null || uri.isEmpty()) {
                corrupted++
                continue
            }
            out += Entry(
                sessionId = unesc(parts[0]),
                uri = uri,
                name = unesc(parts[2]),
                where = where,
                filePath = unesc(parts[4]),
                startedAtSec = started,
                state = state,
                partIndex = partIdx,
            )
        }
        return ParseResult(entries = out, corruptedLines = corrupted, hasHeader = hasHeader)
    }

    internal fun parse(text: String): List<Entry> = parseDetailed(text).entries

    private fun esc(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                '%' -> append("%25")
                '|' -> append("%7C")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(c)
            }
        }
    }

    private fun unesc(s: String): String {
        if ('%' !in s) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length) {
                val hex = s.substring(i + 1, i + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    out.append(code.toChar())
                    i += 3
                    continue
                }
            }
            out.append(s[i])
            i++
        }
        return out.toString()
    }
}
