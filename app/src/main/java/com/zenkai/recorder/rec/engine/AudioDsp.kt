package com.zenkai.recorder.rec.engine

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Pure PCM-16 DSP building blocks for studio-grade voice recording:
 * - [MicProcessor]: hysteresis noise gate (removes room hum between phrases) + soft-knee limiter (prevents clipping).
 * - [AutoDucker]: smoothly attenuates app/game audio by ~10 dB while the user speaks into the microphone.
 *
 * All math is allocation-free in the hot audio thread and deterministic for unit testing.
 */
object AudioDsp {

    /** Computes normalized RMS amplitude in [0f, 1f] for interleaved 16-bit PCM. */
    fun rms(pcm: ShortArray, sampleCount: Int): Float {
        if (sampleCount <= 0) return 0f
        var sum = 0.0
        for (i in 0 until sampleCount) {
            val s = pcm[i] / 32768.0
            sum += s * s
        }
        return sqrt(sum / sampleCount).toFloat()
    }

    /**
     * Microphone processor combining a smooth hysteresis noise gate with a soft-knee peak limiter.
     *
     * Gate parameters:
     * - Opens above -42 dBFS (0.008) in ~6 ms so initial consonants are never clipped.
     * - Closes below -47 dBFS (0.0045) after a 180 ms hold window, fading smoothly (~160 ms) to a -26 dB floor (0.05)
     *   rather than harsh digital zero.
     */
    class MicProcessor(private val sampleRate: Int, private val channels: Int) {
        private val openThreshold = 0.008f
        private val closeThreshold = 0.0045f
        private val floorGain = 0.05f
        private val holdFrames = (sampleRate * 0.180f).toInt().coerceAtLeast(1)
        private val attackCoeff = coeff(sampleRate, 0.006f)
        private val releaseCoeff = coeff(sampleRate, 0.160f)

        private var gateOpen = false
        private var holdRemaining = 0
        var currentGateGain: Float = 1f
            private set

        fun process(pcm: ShortArray, frames: Int, gateEnabled: Boolean) {
            val count = frames * channels
            if (count <= 0) return

            val targetGain = if (!gateEnabled) {
                gateOpen = true
                holdRemaining = 0
                1f
            } else {
                val level = rms(pcm, count)
                if (level >= openThreshold) {
                    gateOpen = true
                    holdRemaining = holdFrames
                } else if (gateOpen && level < closeThreshold) {
                    if (holdRemaining > frames) {
                        holdRemaining -= frames
                    } else {
                        holdRemaining = 0
                        gateOpen = false
                    }
                }
                if (gateOpen) 1f else floorGain
            }

            var g = currentGateGain
            val alpha = if (targetGain > g) attackCoeff else releaseCoeff
            for (f in 0 until frames) {
                g += (targetGain - g) * alpha
                val base = f * channels
                for (c in 0 until channels) {
                    val v = pcm[base + c] * g
                    pcm[base + c] = Mix.softLimit(v).coerceIn(-32768f, 32767f).toInt().toShort()
                }
            }
            currentGateGain = g
        }
    }

    /**
     * Voice-triggered auto-ducker for mixed (app + microphone) recording.
     *
     * Attenuates [innerPcm] by ~10 dB (gain 0.316) with a ~25 ms attack when microphone RMS exceeds -35 dBFS,
     * holds for 240 ms between words to avoid pumping, and releases gently (~360 ms) back to unity gain.
     */
    class AutoDucker(private val sampleRate: Int, private val channels: Int) {
        private val triggerThreshold = 0.018f
        private val releaseThreshold = 0.011f
        private val duckGain = 0.316f // ~ -10 dB
        private val holdFrames = (sampleRate * 0.240f).toInt().coerceAtLeast(1)
        private val attackCoeff = coeff(sampleRate, 0.025f)
        private val releaseCoeff = coeff(sampleRate, 0.360f)

        private var ducking = false
        private var holdRemaining = 0
        var currentGain: Float = 1f
            private set

        fun apply(micPcm: ShortArray, innerPcm: ShortArray, frames: Int, enabled: Boolean) {
            val count = frames * channels
            if (count <= 0) return

            val target = if (!enabled) {
                ducking = false
                holdRemaining = 0
                1f
            } else {
                val micLevel = rms(micPcm, count)
                if (micLevel >= triggerThreshold) {
                    ducking = true
                    holdRemaining = holdFrames
                } else if (ducking && micLevel < releaseThreshold) {
                    if (holdRemaining > frames) {
                        holdRemaining -= frames
                    } else {
                        holdRemaining = 0
                        ducking = false
                    }
                }
                if (ducking) duckGain else 1f
            }

            if (target == 1f && currentGain > 0.999f) {
                currentGain = 1f
                return
            }

            var g = currentGain
            val alpha = if (target < g) attackCoeff else releaseCoeff
            for (f in 0 until frames) {
                g += (target - g) * alpha
                val base = f * channels
                for (c in 0 until channels) {
                    innerPcm[base + c] = (innerPcm[base + c] * g).coerceIn(-32768f, 32767f).toInt().toShort()
                }
            }
            currentGain = g
        }
    }

    private fun coeff(sampleRate: Int, timeConstSec: Float): Float {
        if (sampleRate <= 0 || timeConstSec <= 0f) return 1f
        return (1.0 - exp(-1.0 / (sampleRate * timeConstSec))).toFloat().coerceIn(0.00001f, 1f)
    }
}
