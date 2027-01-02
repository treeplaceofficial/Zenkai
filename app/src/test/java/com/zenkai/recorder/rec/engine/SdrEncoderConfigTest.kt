package com.zenkai.recorder.rec.engine

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The recording is always 8-bit SDR BT.709, the way SurfaceFlinger composes the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SdrEncoderConfigTest {
    private class FakeCoder(
        override val name: String,
        override val mime: String,
        override val profile: Int,
        override val hardware: Boolean = true,
    ) : Ladder.Coder {
        override val align = 2 to 2
        override val bitrates = 1_000_000..100_000_000
        override val modes = setOf(Ladder.VBR, Ladder.CBR)
        override fun size(w: Int, h: Int) = true
        override fun topRate(w: Int, h: Int) = 120
        override fun decodes(w: Int, h: Int) = true
    }

    @Test
    fun profilesAreAlways8Bit() {
        val hevc = MediaFormat.MIMETYPE_VIDEO_HEVC
        val avc = MediaFormat.MIMETYPE_VIDEO_AVC
        val all = setOf(
            CodecProfileLevel.HEVCProfileMain, CodecProfileLevel.HEVCProfileMain10,
            CodecProfileLevel.AVCProfileHigh, CodecProfileLevel.AVCProfileMain, CodecProfileLevel.AVCProfileHigh10,
            CodecProfileLevel.AV1ProfileMain8, CodecProfileLevel.AV1ProfileMain10,
        )
        assertEquals(CodecProfileLevel.HEVCProfileMain, Encoders.profile8Bit(hevc, all))
        assertEquals(CodecProfileLevel.AVCProfileHigh, Encoders.profile8Bit(avc, all))
        assertEquals(CodecProfileLevel.AV1ProfileMain8, Encoders.profile8Bit(Encoders.AV1, all))
        // No High listed: Main; nothing 8-bit listed: the encoder's own default.
        assertEquals(CodecProfileLevel.AVCProfileMain, Encoders.profile8Bit(avc, setOf(CodecProfileLevel.AVCProfileMain, CodecProfileLevel.AVCProfileBaseline)))
        assertEquals(0, Encoders.profile8Bit(avc, setOf(CodecProfileLevel.AVCProfileBaseline)))
        assertEquals(0, Encoders.profile8Bit(hevc, setOf(CodecProfileLevel.HEVCProfileMain10)))
        assertEquals(0, Encoders.profile8Bit(Encoders.AV1, setOf(CodecProfileLevel.AV1ProfileMain10)))
    }

    @Test
    fun ladderKeepsTheCodersProfile() {
        val rungs = Ladder.rungs(
            Ladder.Want(MediaFormat.MIMETYPE_VIDEO_HEVC, 1080, 1920, 120, 0, 0, 1),
            listOf(FakeCoder("c2.hw.hevc.encoder", MediaFormat.MIMETYPE_VIDEO_HEVC, CodecProfileLevel.HEVCProfileMain)),
        )
        assertEquals(CodecProfileLevel.HEVCProfileMain, rungs.first().profile)
    }

    @Test
    fun encoderFormatIsBt709SdrLimited() {
        val picks = listOf(
            Pick("c2.hw.hevc", MediaFormat.MIMETYPE_VIDEO_HEVC, 1080, 2400, 120, 20_000_000, profile = CodecProfileLevel.HEVCProfileMain),
            Pick("c2.hw.avc", MediaFormat.MIMETYPE_VIDEO_AVC, 1080, 2400, 60, 16_000_000, profile = CodecProfileLevel.AVCProfileHigh),
            Pick("c2.hw.av1", Encoders.AV1, 1080, 2400, 60, 12_000_000, profile = CodecProfileLevel.AV1ProfileMain8),
        )
        for (p in picks) {
            for (f in listOf(Encoders.videoFormat(p), Encoders.plainFormat(p))) {
                assertEquals(MediaFormat.COLOR_STANDARD_BT709, f.getInteger(MediaFormat.KEY_COLOR_STANDARD))
                assertEquals(MediaFormat.COLOR_TRANSFER_SDR_VIDEO, f.getInteger(MediaFormat.KEY_COLOR_TRANSFER))
                assertEquals(MediaFormat.COLOR_RANGE_LIMITED, f.getInteger(MediaFormat.KEY_COLOR_RANGE))
            }
            assertEquals(p.profile, Encoders.videoFormat(p).getInteger(MediaFormat.KEY_PROFILE))
            assertFalse(Encoders.plainFormat(p).containsKey(MediaFormat.KEY_PROFILE))
        }
    }

    @Test
    fun videoFormatSetsLowLatencyCaptureRateAndAdaptiveVfr() {
        val pick = Pick(
            codec = "c2.qti.hevc.encoder",
            mime = MediaFormat.MIMETYPE_VIDEO_HEVC,
            w = 1200,
            h = 2656,
            fps = 120,
            bitrate = 50_000_000,
            keySec = 4,
            profile = CodecProfileLevel.HEVCProfileMain,
        )
        val f = Encoders.videoFormat(pick)
        assertEquals(120, f.getInteger(MediaFormat.KEY_FRAME_RATE))
        assertEquals(120, f.getInteger(MediaFormat.KEY_CAPTURE_RATE))
        assertEquals(4, f.getInteger(MediaFormat.KEY_I_FRAME_INTERVAL))
        assertEquals(100_000L, f.getLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER))
        assertEquals(0, f.getInteger(MediaFormat.KEY_MAX_B_FRAMES))
        assertEquals(0, f.getInteger(MediaFormat.KEY_PRIORITY))
        assertEquals(1, f.getInteger(MediaFormat.KEY_LOW_LATENCY))
    }
}
