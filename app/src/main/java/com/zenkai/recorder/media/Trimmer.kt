package com.zenkai.recorder.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.zenkai.recorder.core.Prefs
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/**
 * Video trimmer supporting two explicit modes:
 * - [Mode.REMUX]: fast lossless cut via `MediaExtractor + MediaMuxer` (boundaries snap to GOP keyframes).
 * - [Mode.TRANSCODE]: frame-accurate re-encoding via `Media3 Transformer` with MP4 edit-list trimming
 *   explicitly disabled (`experimentalSetMp4EditListTrimEnabled(false)`) and mandatory post-export
 *   verification confirming physical removal of trimmed samples.
 */
object Trimmer {
    enum class Mode { REMUX, TRANSCODE }

    class NoSpace : Exception("not enough storage space")
    class Cancelled : Exception("cancelled")
    class VerificationFailed(message: String) : Exception(message)

    private const val SPACE_MARGIN_BYTES = 100L * 1024 * 1024 // 100 MiB

    /** Result of inspecting an exported container to verify physical sample bounds. */
    data class PhysicalCheck(
        val videoSamples: Int,
        val audioSamples: Int,
        val spanMs: Long,
        val hasEditList: Boolean,
        val passed: Boolean,
        val reason: String? = null,
    )

    /** Selects all tracks to keep: at most one video track, and EVERY audio track (preserves split-track recordings). */
    internal fun selectTrackIndices(mimes: List<String>): List<Int> {
        val out = ArrayList<Int>()
        var hasVideo = false
        mimes.forEachIndexed { idx, mime ->
            when {
                mime.startsWith("video/") -> if (!hasVideo) { hasVideo = true; out += idx }
                mime.startsWith("audio/") -> out += idx
            }
        }
        return out
    }

    /** Pure validation predicate for post-export physical trim verification. */
    internal fun evaluatePhysicalTrim(
        videoSamples: Int,
        spanMs: Long,
        expectedDurationMs: Long,
        hasEditList: Boolean,
        strictTranscode: Boolean,
    ): Pair<Boolean, String?> {
        if (videoSamples <= 0) return false to "no video samples in trimmed output"
        if (expectedDurationMs <= 0L) return false to "invalid expected duration"
        if (strictTranscode && hasEditList) {
            return false to "MP4 edit list (elst) detected; physical removal not confirmed"
        }
        val toleranceMs = if (strictTranscode) 1_500L else 4_500L
        if (spanMs > expectedDurationMs + toleranceMs) {
            return false to "output sample span (${spanMs}ms) exceeds target (${expectedDurationMs}ms)"
        }
        return true to null
    }

    fun cut(
        ctx: Context,
        p: Prefs,
        src: Item,
        fromMs: Long,
        toMs: Long,
        mode: Mode = Mode.REMUX,
        cancelled: () -> Boolean = { false },
        progress: (Float) -> Unit,
    ): Uri {
        val free = Storage.free()
        if (free > 0 && src.size > 0 && free < src.size + SPACE_MARGIN_BYTES) throw NoSpace()
        return when (mode) {
            Mode.REMUX -> cutRemux(ctx, p, src, fromMs, toMs, cancelled, progress)
            Mode.TRANSCODE -> cutTranscode(ctx, p, src, fromMs, toMs, cancelled, progress)
        }
    }

    private fun cutRemux(
        ctx: Context,
        p: Prefs,
        src: Item,
        fromMs: Long,
        toMs: Long,
        cancelled: () -> Boolean,
        progress: (Float) -> Unit,
    ): Uri {
        val readers = ArrayList<MediaExtractor>()
        val out = Storage.newCopy(ctx, p, src.name)
        var muxer: MediaMuxer? = null
        var started = false
        try {
            val probe = MediaExtractor().also { readers += it; it.setDataSource(ctx, src.uri, null) }
            val m = MediaMuxer(out.pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            class T(val ex: MediaExtractor, val id: Int, val video: Boolean) { var last = -1L; var done = false }
            val tracks = ArrayList<T>()
            var maxSize = 1 shl 20
            val mimes = (0 until probe.trackCount).map { probe.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() }
            for (i in selectTrackIndices(mimes)) {
                val f = probe.getTrackFormat(i)
                val video = mimes[i].startsWith("video/")
                val ex = if (tracks.isEmpty()) probe else MediaExtractor().also { readers += it; it.setDataSource(ctx, src.uri, null) }
                ex.selectTrack(i)
                tracks += T(ex, m.addTrack(f), video)
                if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxSize = maxOf(maxSize, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }
            if (tracks.isEmpty()) error("no tracks")
            rotation(ctx, src.uri)?.let { m.setOrientationHint(it) }
            val fromUs = fromMs * 1000L
            val toUs = toMs * 1000L
            val v = tracks.firstOrNull { it.video }
            var zero = fromUs
            if (v != null) {
                v.ex.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                zero = v.ex.sampleTime.takeIf { it >= 0 } ?: fromUs
            }
            for (t in tracks) if (!t.video) {
                t.ex.seekTo(zero, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (t.ex.sampleTime in 0 until zero) t.ex.advance()
            }
            var buf = ByteBuffer.allocateDirect(maxOf(maxSize, 4 shl 20))
            val info = MediaCodec.BufferInfo()
            m.start()
            started = true
            var written = 0
            while (true) {
                if (cancelled()) throw Cancelled()
                val t = tracks.filter { !it.done }.minByOrNull { it.ex.sampleTime.let { s -> if (s < 0) Long.MAX_VALUE else s } } ?: break
                val time = t.ex.sampleTime
                if (time < 0 || time > toUs) { t.done = true; continue }
                val need = if (android.os.Build.VERSION.SDK_INT >= 28) t.ex.sampleSize else -1L
                if (need > buf.capacity()) buf = ByteBuffer.allocateDirect((need + (1 shl 20)).toInt())
                buf.clear()
                val size = t.ex.readSampleData(buf, 0)
                if (size < 0) { t.done = true; continue }
                var pts = time - zero
                if (pts < 0) { t.ex.advance(); continue }
                if (pts <= t.last) pts = t.last + 1
                t.last = pts
                val flags = if (t.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, pts, flags)
                m.writeSampleData(t.id, buf, info)
                written++
                if (toUs > zero) progress(((time - zero).toFloat() / (toUs - zero)).coerceIn(0f, 1f))
                t.ex.advance()
            }
            if (written == 0) error("nothing in this piece")
            m.stop()
            started = false
            m.release()
            muxer = null
            if (!out.playable()) error("output video is invalid")
            return out.commit()
        } catch (e: Exception) {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            out.discard()
            throw e
        } finally {
            readers.forEach { runCatching { it.release() } }
        }
    }

    @OptIn(UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class)
    private fun cutTranscode(
        ctx: Context,
        p: Prefs,
        src: Item,
        fromMs: Long,
        toMs: Long,
        cancelled: () -> Boolean,
        progress: (Float) -> Unit,
    ): Uri {
        val tempDir = File(ctx.cacheDir, "trim_tmp").apply { mkdirs() }
        val tempFile = File(tempDir, "trim_${System.nanoTime()}.mp4")
        val mainHandler = Handler(Looper.getMainLooper())
        val doneLatch = CountDownLatch(1)
        val failureRef = AtomicReference<Throwable?>(null)
        val transformerRef = AtomicReference<Transformer?>(null)

        try {
            val clippedItem = MediaItem.Builder()
                .setUri(src.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(fromMs.coerceAtLeast(0L))
                        .setEndPositionMs(toMs.coerceAtLeast(fromMs + 100L))
                        .build(),
                )
                .build()
            val edited = EditedMediaItem.Builder(clippedItem).build()
            val sequence = androidx.media3.transformer.EditedMediaItemSequence.Builder(edited).build()
            val composition = Composition.Builder(sequence)
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build()

            mainHandler.post {
                try {
                    val t = Transformer.Builder(ctx.applicationContext)
                        // Mandatory TZ requirement: disable MP4 edit-list trimming so trimmed segments are physically removed.
                        .experimentalSetMp4EditListTrimEnabled(false)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                doneLatch.countDown()
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException,
                            ) {
                                failureRef.set(exportException)
                                doneLatch.countDown()
                            }
                        })
                        .build()
                    transformerRef.set(t)
                    t.start(composition, tempFile.absolutePath)
                } catch (e: Throwable) {
                    failureRef.set(e)
                    doneLatch.countDown()
                }
            }

            val holder = ProgressHolder()
            while (doneLatch.count > 0) {
                if (cancelled()) {
                    mainHandler.post { runCatching { transformerRef.get()?.cancel() } }
                    throw Cancelled()
                }
                mainHandler.post {
                    val t = transformerRef.get() ?: return@post
                    if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        progress((holder.progress / 100f).coerceIn(0f, 0.96f))
                    }
                }
                Thread.sleep(120L)
            }

            failureRef.get()?.let { throw it }
            if (!tempFile.isFile || tempFile.length() <= 0L) {
                throw VerificationFailed("empty transcoded output")
            }

            // Post-export verification: confirm physical removal of trimmed samples and absence of elst edit-list.
            val check = verifyPhysicalTrimFile(tempFile, expectedDurationMs = (toMs - fromMs).coerceAtLeast(1L), strictTranscode = true)
            if (!check.passed) {
                throw VerificationFailed(check.reason ?: "physical trim verification failed")
            }

            // Safe copy to destination (SAF / MediaStore / File); original is never touched.
            val out = Storage.newCopy(ctx, p, src.name)
            try {
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(out.pfd.fileDescriptor).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (cancelled()) throw Cancelled()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                        }
                        output.fd.sync()
                    }
                }
                if (!out.playable()) throw VerificationFailed("copied output is not playable")
                progress(1f)
                return out.commit()
            } catch (e: Throwable) {
                out.discard()
                throw e
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /** Inspects an exported MP4 file via MediaExtractor and box scan to confirm physical sample boundaries. */
    private fun verifyPhysicalTrimFile(file: File, expectedDurationMs: Long, strictTranscode: Boolean): PhysicalCheck {
        val hasElst = containsMp4Box(file, "elst")
        val ex = MediaExtractor()
        var videoSamples = 0
        var audioSamples = 0
        var minPtsUs = Long.MAX_VALUE
        var maxPtsUs = Long.MIN_VALUE
        try {
            ex.setDataSource(file.absolutePath)
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                val isVideo = mime.startsWith("video/")
                val isAudio = mime.startsWith("audio/")
                if (!isVideo && !isAudio) continue
                ex.selectTrack(i)
                ex.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                while (true) {
                    val t = ex.sampleTime
                    if (t < 0L) break
                    if (isVideo) {
                        videoSamples++
                        if (t < minPtsUs) minPtsUs = t
                        if (t > maxPtsUs) maxPtsUs = t
                    } else {
                        audioSamples++
                    }
                    if (!ex.advance()) break
                }
                ex.unselectTrack(i)
            }
        } catch (e: Throwable) {
            return PhysicalCheck(0, 0, 0L, hasElst, false, e.message)
        } finally {
            runCatching { ex.release() }
        }
        val spanMs = if (maxPtsUs >= minPtsUs) (maxPtsUs - minPtsUs) / 1000L else 0L
        val (ok, reason) = evaluatePhysicalTrim(videoSamples, spanMs, expectedDurationMs, hasElst, strictTranscode)
        return PhysicalCheck(videoSamples, audioSamples, spanMs, hasElst, ok, reason)
    }

    /** Scans the MP4 header/trailer regions for a 4-char box tag (e.g., "elst"). */
    private fun containsMp4Box(file: File, fourCc: String): Boolean = runCatching {
        val len = file.length()
        val window = minOf(len, 512L * 1024L).toInt()
        if (window <= 0) return@runCatching false
        val head = ByteArray(window)
        FileInputStream(file).use { it.read(head) }
        if (String(head, Charsets.ISO_8859_1).contains(fourCc)) return@runCatching true
        if (len > window) {
            val tail = ByteArray(window)
            java.io.RandomAccessFile(file, "r").use { raf ->
                raf.seek(len - window)
                raf.readFully(tail)
            }
            if (String(tail, Charsets.ISO_8859_1).contains(fourCc)) return@runCatching true
        }
        false
    }.getOrDefault(false)

    private fun rotation(ctx: Context, uri: Uri): Int? = runCatching {
        MediaMetadataRetriever().run {
            try { setDataSource(ctx, uri); extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() } finally { release() }
        }
    }.getOrNull()?.takeIf { it != 0 }
}
