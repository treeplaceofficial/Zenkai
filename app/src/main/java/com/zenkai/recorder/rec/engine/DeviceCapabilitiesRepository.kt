package com.zenkai.recorder.rec.engine

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Display
import com.zenkai.recorder.core.Prefs

/**
 * Single source of truth for device hardware capabilities.
 * Strictly separates:
 * 1. Display.supportedModes (screen refresh rates & physical dimensions)
 * 2. Declared encoder capabilities (MediaCodecInfo.VideoCapabilities + EncoderCapabilities, via isSizeSupported / isSizeAndRateSupported)
 * 3. Measured benchmark results (PhoneTest / Verified)
 *
 * Never multiplies supportedWidths.upper × supportedHeights.upper and never filters out encoders by "*.cq".
 */
object DeviceCapabilitiesRepository {
    /**
     * Explicit 7-state hardware capability classification (never assumes a feature works
     * solely because it appears in MediaCodecList).
     */
    enum class CapabilityStatus {
        SUPPORTED,
        UNSUPPORTED,
        RESTRICTED_BY_OS,
        RESTRICTED_BY_OEM,
        REQUIRES_PERMISSION,
        TEMPORARILY_UNAVAILABLE,
        UNKNOWN_NOT_TESTED,
    }

    /** Independent AV1 encoder and AV1 decoder capability probe result. */
    data class Av1Support(
        val encoderStatus: CapabilityStatus,
        val decoderStatus: CapabilityStatus,
        val encoderHardware: Boolean = false,
        val decoderHardware: Boolean = false,
        val encoderName: String? = null,
        val decoderName: String? = null,
    )

    data class DisplaySnapshot(
        val width: Int,
        val height: Int,
        val densityDpi: Int,
        val supportedModesHz: List<Int>,
        val effectiveMaxHz: Int,
        val measuredHz: Int,
    )

    data class CodecCapability(
        val mime: String,
        val codecName: String,
        val encoderName: String,
        val hardware: Boolean,
        val maxSupportedWidth: Int,
        val maxSupportedHeight: Int,
        val maxFpsAtScreen: Int,
        val declaredMaxBitrateBps: Int,
        val recommendedBitrateBps: Int,
        val bitrateModes: List<String>,
        val status: CapabilityStatus = CapabilityStatus.UNKNOWN_NOT_TESTED,
    )

    data class AudioSnapshot(
        val internalCaptureSupported: Boolean,
        val internalCaptureStatus: CapabilityStatus,
        val rawMicSupported: Boolean,
        val inputNames: List<String>,
    )

    data class DeviceSnapshot(
        val display: DisplaySnapshot,
        val codecs: List<CodecCapability>,
        val av1: Av1Support,
        val audio: AudioSnapshot,
        val measured: Verified,
    )

    private val TRACKED_MIMES = listOf(
        MediaFormat.MIMETYPE_VIDEO_HEVC to "H.265",
        MediaFormat.MIMETYPE_VIDEO_AVC to "H.264",
        Encoders.AV1 to "AV1",
    )

    fun snapshot(ctx: Context, p: Prefs): DeviceSnapshot {
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val screen = com.zenkai.recorder.ui.screenSize(ctx)
        val modesHz = runCatching {
            display?.supportedModes?.map { kotlin.math.round(it.refreshRate).toInt() }?.filter { it > 0 }?.distinct()?.sortedDescending()
        }.getOrNull().orEmpty()
        val effectiveMaxHz = Quality.displayHz(ctx, p)
        val displaySnap = DisplaySnapshot(
            width = screen.w,
            height = screen.h,
            densityDpi = ctx.resources.displayMetrics.densityDpi,
            supportedModesHz = modesHz,
            effectiveMaxHz = effectiveMaxHz,
            measuredHz = p.hzSeen,
        )

        val codecs = inspectEncoders(screen.w, screen.h, effectiveMaxHz)
        val av1 = inspectAv1Support(codecs)
        val hasAudioPerm = ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val internalStatus = when {
            Build.VERSION.SDK_INT < 29 -> CapabilityStatus.RESTRICTED_BY_OS
            !hasAudioPerm -> CapabilityStatus.REQUIRES_PERMISSION
            else -> CapabilityStatus.SUPPORTED
        }
        val audio = AudioSnapshot(
            internalCaptureSupported = Build.VERSION.SDK_INT >= 29,
            internalCaptureStatus = internalStatus,
            rawMicSupported = AudioCapture.hasRaw(ctx),
            inputNames = AudioCapture.inputs(ctx).map { (it.product.ifBlank { it.address }).ifBlank { "#${it.type}" } },
        )
        val measured = PhoneTest.of(p, effectiveMaxHz)
        return DeviceSnapshot(displaySnap, codecs, av1, audio, measured)
    }

    /** Independently probes AV1 Encoder and AV1 Decoder without assuming symmetry. */
    fun inspectAv1Support(encoders: List<CodecCapability> = emptyList()): Av1Support {
        val av1Enc = encoders.filter { it.mime.equals(Encoders.AV1, ignoreCase = true) }
            .let { list -> list.firstOrNull { it.hardware } ?: list.firstOrNull() }
        val decoders = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        }.getOrDefault(emptyList())
        val av1DecInfos = decoders.filter { info -> info.supportedTypes.any { it.equals(Encoders.AV1, ignoreCase = true) } }
        val av1Dec = av1DecInfos.firstOrNull { isHardware(it) } ?: av1DecInfos.firstOrNull()
        val decHw = av1Dec?.let(::isHardware) ?: false
        return Av1Support(
            encoderStatus = when {
                av1Enc == null -> CapabilityStatus.UNSUPPORTED
                av1Enc.maxSupportedWidth > 0 -> CapabilityStatus.SUPPORTED
                else -> CapabilityStatus.UNKNOWN_NOT_TESTED
            },
            decoderStatus = if (av1Dec != null) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            encoderHardware = av1Enc?.hardware == true,
            decoderHardware = decHw,
            encoderName = av1Enc?.encoderName,
            decoderName = av1Dec?.name,
        )
    }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            Encoders.isHardwareCodecName(info.name)
        }

    /**
     * Queries all regular video encoders for H.265, H.264, and AV1 without excluding `*.cq` names.
     * Validates concrete resolutions via `isSizeSupported()` and `isSizeAndRateSupported()`.
     */
    fun inspectEncoders(screenW: Int, screenH: Int, targetHz: Int): List<CodecCapability> {
        val list = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
        }.getOrDefault(emptyList())
        val out = ArrayList<CodecCapability>()
        for ((mime, label) in TRACKED_MIMES) {
            val matching = list.filter { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
            for (info in matching) {
                if (Build.VERSION.SDK_INT >= 29 && info.isAlias) continue
                val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
                val vc = caps.videoCapabilities ?: continue
                val ec = caps.encoderCapabilities
                val hw = isHardware(info)
                val (bestW, bestH) = resolveMaxSupportedSize(vc, screenW, screenH)
                val maxFps = resolveMaxFpsForScreen(vc, screenW, screenH, targetHz)
                val modes = buildList {
                    if (ec?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true) add("VBR")
                    if (ec?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) == true) add("CBR")
                    if (ec?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) == true) add("CQ")
                }
                val declaredMaxBr = vc.bitrateRange.upper
                val recommendedBr = Geometry.autoBitrate(
                    bestW.coerceAtLeast(720),
                    bestH.coerceAtLeast(1280),
                    minOf(maxFps.coerceAtLeast(30), targetHz.coerceAtLeast(30)),
                    hevc = mime != MediaFormat.MIMETYPE_VIDEO_AVC,
                ).coerceAtMost(declaredMaxBr)

                out += CodecCapability(
                    mime = mime,
                    codecName = label,
                    encoderName = info.name,
                    hardware = hw,
                    maxSupportedWidth = bestW,
                    maxSupportedHeight = bestH,
                    maxFpsAtScreen = maxFps,
                    declaredMaxBitrateBps = declaredMaxBr,
                    recommendedBitrateBps = recommendedBr,
                    bitrateModes = modes,
                )
            }
        }
        return out
    }

    /**
     * Finds the highest actually supported resolution using `isSizeSupported()` with alignment and orientation
     * checks — never by naively multiplying `supportedWidths.upper × supportedHeights.upper`.
     */
    internal fun resolveMaxSupportedSize(
        vc: MediaCodecInfo.VideoCapabilities,
        screenW: Int,
        screenH: Int,
    ): Pair<Int, Int> {
        val alignW = vc.widthAlignment.coerceAtLeast(2)
        val alignH = vc.heightAlignment.coerceAtLeast(2)
        fun align(v: Int, step: Int): Int = ((v / step) * step).coerceAtLeast(step)

        val candidates = listOf(
            3840 to 2160,
            2560 to 1440,
            maxOf(screenW, screenH) to minOf(screenW, screenH),
            1920 to 1080,
            1280 to 720,
            854 to 480,
        )
        for ((rawLong, rawShort) in candidates) {
            if (rawLong <= 0 || rawShort <= 0) continue
            val lw = align(rawLong, alignW)
            val lh = align(rawShort, alignH)
            if (runCatching { vc.isSizeSupported(lw, lh) }.getOrDefault(false)) {
                return lw to lh
            }
            val pw = align(rawShort, alignW)
            val ph = align(rawLong, alignH)
            if (runCatching { vc.isSizeSupported(pw, ph) }.getOrDefault(false)) {
                return pw to ph
            }
        }
        return 0 to 0
    }

    private fun resolveMaxFpsForScreen(
        vc: MediaCodecInfo.VideoCapabilities,
        screenW: Int,
        screenH: Int,
        targetHz: Int,
    ): Int {
        val alignW = vc.widthAlignment.coerceAtLeast(2)
        val alignH = vc.heightAlignment.coerceAtLeast(2)
        val w = ((minOf(screenW, screenH) / alignW) * alignW).coerceAtLeast(alignW)
        val h = ((maxOf(screenW, screenH) / alignH) * alignH).coerceAtLeast(alignH)
        val oriented = when {
            runCatching { vc.isSizeSupported(w, h) }.getOrDefault(false) -> w to h
            runCatching { vc.isSizeSupported(h, w) }.getOrDefault(false) -> h to w
            else -> null
        } ?: return vc.supportedFrameRates.upper
        val declared = runCatching { vc.getSupportedFrameRatesFor(oriented.first, oriented.second).upper.toInt() }.getOrDefault(0)
        if (declared > 0) return declared
        // Fallback probe via areSizeAndRateSupported for common rates.
        val probe = listOf(targetHz, 120, 90, 60, 30).filter { it > 0 }.distinct().sortedDescending()
        for (fps in probe) {
            if (runCatching { vc.areSizeAndRateSupported(oriented.first, oriented.second, fps.toDouble()) }.getOrDefault(false)) {
                return fps
            }
        }
        return vc.supportedFrameRates.upper
    }
}
