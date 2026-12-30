package com.zenkai.recorder.rec.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrConfigTest {
    private class FakeCoder(
        override val name: String,
        override val mime: String,
        override val hardware: Boolean = true,
        override val profile: Int = 1,
        override val hdrProfile: Int = 0,
    ) : Ladder.Coder {
        override val align = 2 to 2
        override val bitrates = 1_000_000..100_000_000
        override val modes = setOf(Ladder.VBR, Ladder.CBR)
        override fun size(w: Int, h: Int) = true
        override fun topRate(w: Int, h: Int) = 120
        override fun decodes(w: Int, h: Int) = true
    }

    @Test
    fun selectsHdr10ProfileWhenRequestedAndSupported() {
        val hevc10 = FakeCoder(
            name = "c2.qti.hevc.encoder",
            mime = "video/hevc",
            profile = 1,
            hdrProfile = 2, // HEVCProfileMain10
        )
        val rungs = Ladder.rungs(
            Ladder.Want("video/hevc", 1080, 1920, 120, 0, 0, 1, hdr = true),
            listOf(hevc10),
        )
        assertTrue(rungs.isNotEmpty())
        assertTrue(rungs.first().hdr)
        assertEquals(2, rungs.first().profile)
    }

    @Test
    fun fallsBackTo8BitSdrWhenEncoderLacksHdr10Profile() {
        val avc8 = FakeCoder(
            name = "c2.qti.avc.encoder",
            mime = "video/avc",
            profile = 8,
            hdrProfile = 0,
        )
        val rungs = Ladder.rungs(
            Ladder.Want("video/avc", 1080, 1920, 60, 0, 0, 1, hdr = true),
            listOf(avc8),
        )
        assertTrue(rungs.isNotEmpty())
        assertFalse(rungs.first().hdr)
        assertEquals(8, rungs.first().profile)
    }
}
