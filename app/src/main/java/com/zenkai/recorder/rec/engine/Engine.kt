package com.zenkai.recorder.rec.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.util.Log
import android.view.Surface
import java.io.FileDescriptor
import java.nio.ByteBuffer

/** A way to turn the screen into a file. */
interface Engine {
    /** The surface the virtual display draws into; ready after [prepare]. */
    val surface: Surface
    val hasAudio: Boolean
    var onError: ((Throwable) -> Unit)?
    fun prepare()
    fun start()
    fun pause()
    fun resume()
    /** Finishes the file; false when nothing playable was written. */
    fun stop(): Boolean
    fun release()
    /** Asks for a whole picture next (after the screen was swapped away for a moment). */
    fun key() {}
}

/** The encoder chosen for this phone and the size and rate it really takes. */
data class Pick(
    val codec: String, val mime: String, val w: Int, val h: Int, val fps: Int, val bitrate: Int,
    /** MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_*; only modes the encoder takes. */
    val mode: Int = MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
    /** 8-bit profile: H.264 High (Main as fallback), HEVC Main or AV1 Main8 when the encoder offers it; 0 = encoder default. */
    val profile: Int = 0,
    val keySec: Int = 1,
)

/** What the best encoder of one type can do at one size: for honest choices in the settings. */
data class Caps(val name: String, val hardware: Boolean, val maxBitrate: Int, val maxFps: Int, val vbr: Boolean, val cbr: Boolean, val cq: Boolean)

object Encoders {
    private const val TAG = "Encoders"

    private val HW_VENDOR_PREFIXES = listOf(
        "OMX.qcom.", "OMX.MTK.", "OMX.Exynos.", "OMX.IMG.", "OMX.hisi.", "OMX.sprd.", "OMX.unisoc.",
        "OMX.Intel.", "OMX.Nvidia.", "c2.qti.", "c2.mtk.", "c2.exynos.", "c2.google.", "c2.unisoc.",
        "c2.hisi.", "c2.arm.",
    )
    private val SW_PREFIXES = listOf("OMX.google.", "c2.android.", "OMX.ffmpeg.")

    /** Pure cross-vendor codec name classifier used on API 26–28 (and testable without Android). */
    internal fun isHardwareCodecName(name: String): Boolean {
        if (SW_PREFIXES.any { name.startsWith(it, ignoreCase = true) } || name.contains(".sw.", ignoreCase = true) || name.contains("sw", ignoreCase = true) && !HW_VENDOR_PREFIXES.any { name.startsWith(it, ignoreCase = true) }) {
            return false
        }
        if (HW_VENDOR_PREFIXES.any { name.startsWith(it, ignoreCase = true) }) return true
        return !(name.startsWith("OMX.google.", ignoreCase = true) || name.startsWith("c2.android.", ignoreCase = true) || name.contains("sw", ignoreCase = true))
    }

    private fun hardware(i: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) i.isHardwareAccelerated && !i.isSoftwareOnly
        else isHardwareCodecName(i.name)

    fun has(mime: String): Boolean = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { i ->
        i.isEncoder && i.supportedTypes.any { it.equals(mime, true) }
    }

    /** This phone's encoders, as they describe themselves. */
    private fun coders(): List<Ladder.Coder> {
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        return listOf(AV1, MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC).flatMap { mime ->
            // What the phone plays: a file it cannot open is no use to anyone.
            val players = all.filter { i -> !i.isEncoder && i.supportedTypes.any { it.equals(mime, true) } }
                .mapNotNull { runCatching { it.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() }
            all.filter { i ->
                i.isEncoder &&
                    (Build.VERSION.SDK_INT < 29 || !i.isAlias) &&
                    i.supportedTypes.any { it.equals(mime, true) }
            }.mapNotNull { info ->
                val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: return@mapNotNull null
                if (caps.colorFormats.none { it == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface }) return@mapNotNull null
                val vc = caps.videoCapabilities ?: return@mapNotNull null
                val listed = caps.profileLevels.map { it.profile }.toSet()
                val better = profile8Bit(mime, listed)
                // Enforce 16px macroblock alignment for hardware encoders (prevents CodecException on MediaTek/Exynos/Unisoc/API 26-29).
                val alignW = maxOf(16, vc.widthAlignment)
                val alignH = maxOf(16, vc.heightAlignment)
                object : Ladder.Coder {
                    override val name = info.name
                    override val mime = mime
                    override val hardware = hardware(info)
                    override val align = alignW to alignH
                    override val bitrates = vc.bitrateRange.lower..vc.bitrateRange.upper
                    override val modes = (0..2).filter { m -> runCatching { caps.encoderCapabilities?.isBitrateModeSupported(m) == true }.getOrDefault(false) }.toSet()
                    override val profile = better
                    override fun size(w: Int, h: Int) = runCatching { vc.isSizeSupported(w, h) }.getOrDefault(false)
                    override fun topRate(w: Int, h: Int) = runCatching { vc.getSupportedFrameRatesFor(w, h).upper.toInt() }.getOrDefault(30)
                    override fun decodes(w: Int, h: Int) = players.isEmpty() || players.any { v -> runCatching { v.isSizeSupported(w, h) }.getOrDefault(true) }
                }
            }
        }
    }

    /**
     * What to try to record with, best first (see [Ladder]). [fps] 0 means [maxFps]; [bitrate] 0 is the optimal amount
     * for the size, -1 the most the encoder takes. [mode] 0 VBR, 1 CBR, 2 CQ (each falls back to VBR/CBR when the encoder lacks it).
     */
    fun ladder(mime: String, w: Int, h: Int, fps: Int, bitrate: Int, mode: Int = 0, keySec: Int = 1, maxFps: Int = 60): List<Pick> =
        Ladder.rungs(Ladder.Want(mime, w, h, if (fps <= 0) maxFps else fps, bitrate, mode, keySec), coders())

    fun pick(mime: String, w: Int, h: Int, fps: Int, bitrate: Int, mode: Int = 0, keySec: Int = 1, maxFps: Int = 60): Pick? =
        ladder(mime, w, h, fps, bitrate, mode, keySec, maxFps).firstOrNull()

    /**
     * The 8-bit profile to ask for among those the encoder [listed]: H.264 High (else Main), HEVC Main, AV1 Main8.
     * 0 = none of them is listed, the encoder picks its own default.
     */
    fun profile8Bit(mime: String, listed: Set<Int>): Int {
        val wanted = when {
            mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) -> listOf(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain)
            mime.equals(AV1, true) -> listOf(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain8)
            else -> listOf(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh, MediaCodecInfo.CodecProfileLevel.AVCProfileMain)
        }
        return wanted.firstOrNull { it in listed } ?: 0
    }

    /** One line for each encoder of the phone, for the report. */
    fun describe(): List<String> = coders().map { c ->
        val sizes = listOf(2160, 1440, 1080, 720).filter { c.size(it, it * 16 / 9 / c.align.second * c.align.second) }.joinToString("/")
        "${c.name} · ${c.mime.substringAfter('/')} · ${if (c.hardware) "hw" else "sw"} · $sizes · 1080p ${c.topRate(1080, 1920)} FPS · ${c.bitrates.last / 1_000_000} Mbit/s · ${c.align.first}×${c.align.second}"
    }

    /** The best encoder of a type (hardware first) and what it can do at this size. */
    fun caps(hevc: Boolean, w: Int, h: Int): Caps? = caps(if (hevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC, w, h)

    fun caps(mime: String, w: Int, h: Int): Caps? {
        val info = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { i -> i.isEncoder && (Build.VERSION.SDK_INT < 29 || !i.isAlias) && i.supportedTypes.any { it.equals(mime, true) } && (mime != AV1 || hardware(i)) }
            .sortedByDescending { hardware(it) }.firstOrNull() ?: return null
        val c = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: return null
        val vc = c.videoCapabilities ?: return null
        val aw = Geometry.alignDimension(w, maxOf(16, vc.widthAlignment))
        val ah = Geometry.alignDimension(h, maxOf(16, vc.heightAlignment))
        val top = runCatching { vc.getSupportedFrameRatesFor(aw, ah).upper.toInt() }.getOrDefault(vc.supportedFrameRates.upper)
        val ec = c.encoderCapabilities
        fun has(m: Int) = runCatching { ec?.isBitrateModeSupported(m) == true }.getOrDefault(false)
        return Caps(info.name, hardware(info), vc.bitrateRange.upper, top,
            has(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR), has(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR),
            has(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) && runCatching { vc.isSizeSupported(aw, ah) }.getOrDefault(false) && cqFits(c, aw, ah))
    }

    /** Some phones offer CQ only for tiny pictures (a separate encoder); it must take the whole size. */
    private fun cqFits(c: MediaCodecInfo.CodecCapabilities, w: Int, h: Int): Boolean =
        Build.VERSION.SDK_INT >= 28 && runCatching { (c.encoderCapabilities?.qualityRange?.upper ?: 0) > 0 && c.videoCapabilities?.isSizeSupported(w, h) == true }.getOrDefault(false)

    const val AV1 = "video/av01"

    /**
     * AV1 can be chosen when the phone has a hardware AV1 encoder and Android writes AV1 into MP4 (12 and later).
     * A software one would drop frames.
     */
    fun av1(): Boolean = Build.VERSION.SDK_INT >= 31 && hardware(AV1)

    /** H.265 when the phone encodes it in hardware at this size, otherwise H.264. */
    fun bestHevc(w: Int, h: Int): Boolean = caps(true, w, h)?.let { it.hardware } ?: false

    /** A hardware encoder exists for this type (software ones only as a fallback). */
    fun hardware(mime: String): Boolean = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { i ->
        i.isEncoder && i.supportedTypes.any { it.equals(mime, true) } && hardware(i)
    }

    /**
     * For each frame rate: 2 when the encoder holds it at this size, 1 when it lists it only as possible,
     * 0 when it cannot. The list of rates in the settings comes from this.
     */
    fun rates(hevc: Boolean, w: Int, h: Int, rates: List<Int>): Map<Int, Int> {
        val mime = if (hevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { i -> i.isEncoder && i.supportedTypes.any { it.equals(mime, true) } }.sortedByDescending { hardware(it) }
        val vc = infos.firstNotNullOfOrNull { runCatching { it.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() } ?: return rates.associateWith { 1 }
        val aw = Geometry.alignDimension(w, maxOf(16, vc.widthAlignment))
        val ah = Geometry.alignDimension(h, maxOf(16, vc.heightAlignment))
        return rates.associateWith { r ->
            when {
                !vc.isSizeSupported(aw, ah) -> 1
                runCatching { vc.areSizeAndRateSupported(aw, ah, r.toDouble()) }.getOrDefault(false) -> 2
                runCatching { vc.getSupportedFrameRatesFor(aw, ah).upper >= r }.getOrDefault(false) -> 1
                else -> 0
            }
        }
    }

    /** The same format without the profile: for encoders that refuse one they list. */
    fun plainFormat(p: Pick): MediaFormat = videoFormat(p.copy(profile = 0))

    fun videoFormat(p: Pick): MediaFormat = MediaFormat.createVideoFormat(p.mime, p.w, p.h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, p.bitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, p.fps)
        runCatching { setInteger(MediaFormat.KEY_CAPTURE_RATE, p.fps) }
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, p.keySec)
        setInteger(MediaFormat.KEY_BITRATE_MODE, p.mode)
        if (p.mode == MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) setInteger(MediaFormat.KEY_QUALITY, 100)
        if (p.profile != 0) setInteger(MediaFormat.KEY_PROFILE, p.profile)
        // Adaptive VFR: a still screen gives no new frames, so repeat after 100 ms to save space without stalls.
        runCatching { setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L) }
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, p.fps.toFloat()) }
            runCatching { setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0) }
        }
        // The screen is 8-bit SDR BT.709, as SurfaceFlinger composes it: say so to the encoder and the players.
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        // Real-time priority and low-latency pipeline (isolated try/catch for legacy OMX drivers on API 26-28).
        runCatching { setInteger(MediaFormat.KEY_PRIORITY, 0) }
        runCatching { setInteger(MediaFormat.KEY_OPERATING_RATE, p.fps) }
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching { setInteger(MediaFormat.KEY_LOW_LATENCY, 1) }
        }
    }
}

/** The muxer that is written now; a new file (size limit) swaps it while recording goes on. */
class MuxRef {
    @Volatile lateinit var m: Mux
}

/**
 * MediaMuxer that waits until every track has its format, keeps samples that came early,
 * starts its file at the first whole picture, and never writes a time that goes back.
 */
/**
 * Where the samples go. The fragmented MP4 keeps everything written up to the last ~2 seconds
 * readable even when the phone switches off or the app is killed; the classic MP4 only on a clean stop.
 */
private interface Sink {
    fun add(format: MediaFormat): Int
    fun start()
    fun write(id: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo)
    fun stop()
    fun release()
}

private class ClassicSink(fd: FileDescriptor) : Sink {
    private val m = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    override fun add(format: MediaFormat) = m.addTrack(format)
    override fun start() = m.start()
    override fun write(id: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo) = m.writeSampleData(id, buf, info)
    override fun stop() = m.stop()
    override fun release() = m.release()
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class FragmentedSink(private val fd: FileDescriptor) : Sink {
    private val file = java.io.FileOutputStream(fd)
    // The true length of each piece's last frame is written back once the next piece shows when it ended.
    private val out = TfdtStream(java.io.BufferedOutputStream(file, 1 shl 20)) { pos, b -> android.system.Os.pwrite(fd, b, 0, b.size, pos) }
    @Suppress("DEPRECATION")
    private val m = androidx.media3.muxer.FragmentedMp4Muxer.Builder(out).setFragmentDurationMs(2000).setSampleCopyingEnabled(true).build()
    private var tracks = 0
    private val audio = HashSet<Int>()
    private var lastFlush = 0L
    private var lastSync = 0L

    override fun add(format: MediaFormat): Int {
        var f = androidx.media3.common.util.MediaFormatUtil.createFormatFromMediaFormat(format)
        if (f.codecs == null && f.sampleMimeType == androidx.media3.common.MimeTypes.AUDIO_AAC) {
            val he = runCatching { format.getInteger(MediaFormat.KEY_AAC_PROFILE) }.getOrDefault(2) == android.media.MediaCodecInfo.CodecProfileLevel.AACObjectHE
            f = f.buildUpon().setCodecs(if (he) "mp4a.40.5" else "mp4a.40.2").build()
        }
        tracks++
        val id = m.addTrack(f)
        if (f.sampleMimeType?.startsWith("audio/") == true) { audio += id; out.audioTracks += id } else out.videoTracks += id
        return id
    }

    override fun start() {}

    /** Runs exclusively on the dedicated mux-writer thread, never on MediaCodec's callback thread. */
    override fun write(id: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo) {
        var flags = 0
        // Every sound sample stands on its own.
        if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0 || id in audio) flags = flags or androidx.media3.common.C.BUFFER_FLAG_KEY_FRAME
        out.sample(id, info.presentationTimeUs)
        m.writeSampleData(id, buf, androidx.media3.muxer.BufferInfo(info.presentationTimeUs, info.size, flags))
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastFlush >= 250) { lastFlush = now; out.flush() }
        // What is written reaches the storage itself, not only the system's cache.
        if (now - lastSync >= 2500) { lastSync = now; out.flush(); runCatching { fd.sync() } }
    }

    override fun stop() { m.close(); runCatching { out.flush(); fd.sync() } }
    override fun release() {}
}

class Mux(private val fd: FileDescriptor, tracks: Int, private val fragmented: Boolean = true) {
    companion object {
        const val VIDEO = 0
        const val AUDIO = 1
        const val AUDIO2 = 2
        private const val EARLY_MAX = 48L shl 20
        private const val WRITER_JOIN_MS = 15_000L
    }

    private val stateLock = Any()
    private var muxer: Sink = if (fragmented) runCatching<Sink> { FragmentedSink(fd) }.getOrElse { ClassicSink(fd) } else ClassicSink(fd)
    /** True only when FragmentedSink (fMP4 crash recovery) is actually active after fallback checks. */
    val isFragmentedActive: Boolean get() = muxer is FragmentedSink
    private var expected = tracks
    private val ids = IntArray(3) { -1 }
    private val formats = arrayOfNulls<MediaFormat>(3)
    private val ptsTracks = Array(3) { PtsTrack() }
    private var started = false
    private var stopped = false
    private var zero = -1L
    private val early = ArrayList<SampleQueue.Item>()
    private var earlyVideo = 0
    /** Bytes waiting for the file to open; more than this never stays in memory. */
    private var earlyBytes = 0L
    /** Writes that failed in a row, and when the last one went well. */
    private var failures = 0
    private var goodAt = 0L
    /** Told once when the file cannot be written any more (no room, the card is gone). */
    @Volatile var onBroken: ((Throwable) -> Unit)? = null
    /** Told when the bounded write queue overflowed (rate-limited). */
    @Volatile var onOverflow: (() -> Unit)? = null
    @Volatile var videoSamples = 0
        private set
    @Volatile var bytes = 0L
        private set

    private val sampleQueue = SampleQueue(onOverflow = { onOverflow?.invoke() })
    private val reusableInfo = MediaCodec.BufferInfo()
    private var writerThread: Thread? = null
    private val released = java.util.concurrent.atomic.AtomicBoolean(false)

    val droppedVideoSamples: Long get() = sampleQueue.droppedVideoSamples
    val droppedAudioSamples: Long get() = sampleQueue.droppedAudioSamples
    val nonMonotonicPts: Long get() = ptsTracks[0].nonMonotonicCount + ptsTracks[1].nonMonotonicCount + ptsTracks[2].nonMonotonicCount

    fun add(kind: Int, format: MediaFormat) {
        synchronized(stateLock) {
            if (stopped || ids[kind] >= 0) return
            formats[kind] = format
            ids[kind] = try {
                muxer.add(format)
            } catch (e: Exception) {
                // Nothing is written before the first sample: the classic file can still take over.
                if (muxer !is ClassicSink) {
                    Log.w("Mux", "fragmented MP4 refused ${format.getString(MediaFormat.KEY_MIME)}, using the classic file", e)
                    muxer = ClassicSink(fd)
                    for (k in 0..2) if (k != kind && ids[k] >= 0) ids[k] = muxer.add(formats[k]!!)
                    muxer.add(format)
                } else throw e
            }
            maybeStartLocked()
        }
    }

    /** A track that will not come (the sound failed before it began). */
    fun abandon(kind: Int) {
        synchronized(stateLock) {
            if (stopped || started || ids[kind] >= 0) return
            expected--
            maybeStartLocked()
        }
    }

    /** The next file of the same recording, already knowing every format. */
    fun successor(fd: FileDescriptor): Mux = synchronized(stateLock) {
        val n = Mux(fd, ids.count { it >= 0 }, fragmented)
        n.onBroken = onBroken; n.onOverflow = onOverflow
        for (k in 0..2) formats[k]?.let { if (ids[k] >= 0) n.add(k, it) }
        n
    }

    /** The next file when its picture comes from another encoder: only the sound's formats are known. */
    fun soundSuccessor(fd: FileDescriptor, fragmented: Boolean): Mux = synchronized(stateLock) {
        val n = Mux(fd, 1 + (1..2).count { ids[it] >= 0 }, fragmented)
        n.onBroken = onBroken; n.onOverflow = onOverflow
        for (k in 1..2) formats[k]?.let { if (ids[k] >= 0) n.add(k, it) }
        n
    }

    private fun maybeStartLocked() {
        if (started || ids.count { it >= 0 } < expected || expected <= 0) return
        muxer.start()
        started = true
        for (item in early) sampleQueue.offer(item)
        early.clear(); earlyBytes = 0
        writerThread = Thread(::drainLoop, "ZenkaiMuxWriterThread").apply { start() }
    }

    /**
     * Non-blocking sample enqueue for MediaCodec / AudioCapture callbacks.
     * Copies encoded bytes into a pooled buffer (zero steady-state GC allocations) and hands it to the writer thread.
     */
    fun write(kind: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo) {
        val size = info.size
        if (size <= 0) return
        val data = sampleQueue.borrow(size)
        buf.position(info.offset)
        buf.limit(info.offset + size)
        buf.get(data, 0, size)
        val item = SampleQueue.Item(
            kind = kind,
            data = data,
            ptsUs = info.presentationTimeUs,
            flags = info.flags,
            isVideo = kind == VIDEO,
            isKeyFrame = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0,
            length = size,
            pooled = true,
        )
        var enqueueNow = false
        var earlyOverflow = false
        var dropped = false
        synchronized(stateLock) {
            if (stopped) {
                dropped = true
                return@synchronized
            }
            if (!started) {
                // The sound never gave its format (a silent or blocked source): go on with the picture alone.
                if (kind == VIDEO && ++earlyVideo > 150 && expected > 1) {
                    for (k in 1..2) if (ids[k] < 0) abandon(k)
                    if (started) { enqueueNow = true; return@synchronized }
                }
                earlyBytes += size
                if (earlyBytes > EARLY_MAX) {
                    while (earlyBytes > EARLY_MAX / 2 && early.isNotEmpty()) {
                        val removed = early.removeAt(0)
                        earlyBytes -= removed.length
                        sampleQueue.recycle(removed)
                    }
                    earlyOverflow = true
                }
                early += item
                return@synchronized
            }
            enqueueNow = true
        }
        if (dropped) { sampleQueue.recycle(item); return }
        if (earlyOverflow) onOverflow?.invoke()
        if (enqueueNow) sampleQueue.offer(item)
    }

    private fun drainLoop() {
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO) }
        while (true) {
            val item = sampleQueue.take() ?: break
            putOnWriter(item)
        }
    }

    private fun putOnWriter(item: SampleQueue.Item) {
        try {
            val kind = item.kind
            val id = synchronized(stateLock) { ids[kind] }
            if (id < 0) return
            if (zero < 0) {
                // The file begins with a whole picture; sound before it belongs to the file before.
                if (kind != VIDEO || !item.isKeyFrame) return
                zero = item.ptsUs
            }
            val t = item.ptsUs - zero
            if (t < 0) return
            val pts = ptsTracks[kind].normalize(t)
            reusableInfo.set(0, item.length, pts, item.flags)
            val bb = ByteBuffer.wrap(item.data, 0, item.length)
            try {
                muxer.write(id, bb, reusableInfo)
            } catch (e: Exception) {
                if (failures++ == 0) Log.e("Mux", "write", e)
                val now = MediaClock.nowNs()
                if (goodAt == 0L) goodAt = now
                // One bad sample is nothing; ten in a row or a second without a good one means the file is not being written.
                if (failures >= 10 || now - goodAt > 1_000_000_000L) onBroken?.also { onBroken = null }?.invoke(e)
                return
            }
            failures = 0
            goodAt = MediaClock.nowNs()
            bytes += item.length
            if (kind == VIDEO) videoSamples++
        } finally {
            sampleQueue.recycle(item)
        }
    }

    @Volatile var writerTimedOut = false
        private set

    private fun releaseOnce() {
        if (released.compareAndSet(false, true)) {
            runCatching { muxer.release() }
        }
    }

    /** Drains all queued samples on the writer thread and finalizes the container. True when complete. */
    fun stop(): Boolean {
        val wt: Thread?
        val wasStarted: Boolean
        synchronized(stateLock) {
            if (stopped) return false
            stopped = true
            wt = writerThread
            wasStarted = started
            for (item in early) sampleQueue.recycle(item)
            early.clear()
            earlyBytes = 0
        }
        sampleQueue.close()
        var writerExited = true
        if (wt != null && wt !== Thread.currentThread()) {
            runCatching { wt.join(WRITER_JOIN_MS) }
            if (wt.isAlive) {
                Log.w("Mux", "mux-writer still alive after ${WRITER_JOIN_MS}ms; interrupting")
                wt.interrupt()
                runCatching { wt.join(2_000L) }
                if (wt.isAlive) {
                    Log.e("Mux", "mux-writer failed to exit after interrupt; aborting finalization to avoid muxer race")
                    writerTimedOut = true
                    writerExited = false
                }
            }
        }
        if (!writerExited) {
            // Do NOT touch muxer.stop() or muxer.release() while writer thread is still inside muxer.write().
            // Caller (CaptureService.finalizeOutput) will validate/quarantine the file safely.
            return false
        }
        val ok = try {
            if (wasStarted && videoSamples > 0) {
                // The last picture stays on the screen until the sound ends.
                val lastVideo = ptsTracks[VIDEO].lastOutUs
                val lastAudio = ptsTracks[AUDIO].lastOutUs
                val lastAudio2 = ptsTracks[AUDIO2].lastOutUs
                val end = maxOf(lastVideo + 1000, lastAudio, lastAudio2)
                if (muxer is ClassicSink) runCatching {
                    muxer.write(ids[VIDEO], ByteBuffer.allocateDirect(0), MediaCodec.BufferInfo().apply { set(0, 0, end, MediaCodec.BUFFER_FLAG_END_OF_STREAM) })
                }
                muxer.stop()
                // The fragmented file is told its length, so galleries show it.
                if (muxer is FragmentedSink) Mp4Duration.patch(fd, maxOf(lastVideo, lastAudio, lastAudio2) + 33_000)
                true
            } else false
        } catch (e: Exception) {
            Log.e("Mux", "stop", e); false
        }
        releaseOnce()
        return ok
    }
}
