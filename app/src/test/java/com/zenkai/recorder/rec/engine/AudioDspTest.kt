package com.zenkai.recorder.rec.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class AudioDspTest {

    private fun tone(frames: Int, channels: Int, amplitude: Short, freqHz: Double = 440.0, rate: Int = 48000): ShortArray {
        val out = ShortArray(frames * channels)
        for (f in 0 until frames) {
            val s = (sin(2.0 * Math.PI * freqHz * f / rate) * amplitude).toInt().toShort()
            for (c in 0 until channels) out[f * channels + c] = s
        }
        return out
    }

    @Test
    fun micGateAttenuatesQuietRoomNoiseAndOpensOnVoice() {
        val rate = 48_000
        val ch = 2
        val proc = AudioDsp.MicProcessor(rate, ch)

        // Feed ~1 second of very quiet room noise (-60 dBFS, amp ~32) -> gate should close toward floor (~0.05)
        repeat(45) {
            val noise = tone(1024, ch, amplitude = 32)
            proc.process(noise, 1024, gateEnabled = true)
        }
        assertTrue("Expected noise gate to close on room hum, gain=${proc.currentGateGain}", proc.currentGateGain < 0.15f)

        // Feed loud speech (-14 dBFS, amp ~6500) -> gate must open quickly (> 0.9)
        val speech = tone(1024, ch, amplitude = 6500)
        proc.process(speech, 1024, gateEnabled = true)
        assertTrue("Expected noise gate to open quickly on speech, gain=${proc.currentGateGain}", proc.currentGateGain > 0.90f)
    }

    @Test
    fun micSoftLimiterPreventsHardClippingOnLoudSignal() {
        val proc = AudioDsp.MicProcessor(48_000, 1)
        val loud = ShortArray(512) { 32767 }
        proc.process(loud, 512, gateEnabled = false)
        // Soft limiter pulls full-scale peaks smoothly below 32767 without wrap-around
        assertTrue(loud.all { it in 28000..32766 })
    }

    @Test
    fun autoDuckerDucksAppAudioDuringSpeechAndRecoversSmoothly() {
        val rate = 48_000
        val ch = 2
        val ducker = AudioDsp.AutoDucker(rate, ch)

        // Start with silent mic -> app audio stays at unity gain
        val silentMic = ShortArray(1024 * ch)
        val appAudio = tone(1024, ch, amplitude = 16000)
        val originalRms = AudioDsp.rms(appAudio, appAudio.size)
        ducker.apply(silentMic, appAudio, 1024, enabled = true)
        assertEquals(1f, ducker.currentGain, 0.001f)
        assertEquals(originalRms, AudioDsp.rms(appAudio, appAudio.size), 0.001f)

        // Speech enters microphone -> after ~100 ms, app audio should be ducked to ~ -10 dB (gain ~ 0.316)
        repeat(6) {
            val voice = tone(1024, ch, amplitude = 8000)
            val game = tone(1024, ch, amplitude = 16000)
            ducker.apply(voice, game, 1024, enabled = true)
        }
        assertTrue("Expected app audio to duck below 0.45, got ${ducker.currentGain}", ducker.currentGain < 0.45f)

        // Voice stops -> after hold (240 ms) + release (~1.2 s), gain recovers smoothly back near 1.0
        repeat(70) {
            val silence = ShortArray(1024 * ch)
            val game = tone(1024, ch, amplitude = 16000)
            ducker.apply(silence, game, 1024, enabled = true)
        }
        assertTrue("Expected app audio gain to recover > 0.92, got ${ducker.currentGain}", ducker.currentGain > 0.92f)
    }

    @Test
    fun autoDuckerDisablingRampsBackToUnity() {
        val ducker = AudioDsp.AutoDucker(48_000, 1)
        repeat(5) {
            ducker.apply(tone(1024, 1, 9000), tone(1024, 1, 15000), 1024, enabled = true)
        }
        assertTrue(ducker.currentGain < 0.5f)
        repeat(60) {
            val game = tone(1024, 1, 15000)
            ducker.apply(tone(1024, 1, 9000), game, 1024, enabled = false)
            assertTrue(abs(game[0].toInt()) <= 32767)
        }
        assertTrue("Disabled ducker must recover to ~1.0, got ${ducker.currentGain}", ducker.currentGain > 0.95f)
    }
}
