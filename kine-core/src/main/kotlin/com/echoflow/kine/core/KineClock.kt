package com.echoflow.kine.core

import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Exact, drift-free musical & frame clock for KINE.
 *
 * Every boundary is computed directly from its index (`beat * 60 / bpm`), never by accumulating
 * rounded frame durations, so seeking backward, scrubbing, and shutter sampling always land on
 * the exact same world state.
 */
data class BeatGrid(
    val bpm: Double = 120.0,
    val fps: Double = 60.0,
    val beatsPerBar: Int = 4,
) {
    val safeBpm: Double = bpm.coerceIn(20.0, 320.0)
    val safeFps: Double = fps.coerceIn(12.0, 240.0)
    val secondsPerBeat: Double = 60.0 / safeBpm

    fun beatSec(beat: Double): Double = beat * secondsPerBeat
    fun barSec(bar: Double): Double = bar * beatsPerBar * secondsPerBeat
    fun frameSec(frame: Double): Double = frame / safeFps
    fun secToBeat(sec: Double): Double = sec / secondsPerBeat

    fun secToNanos(sec: Double): Long = (sec * 1_000_000_000.0).roundToLong()
    fun beatNanos(beat: Double): Long = secToNanos(beatSec(beat))

    /** List of beat timestamps (in seconds) within `[0, durationSec]`. */
    fun beatMarkers(durationSec: Double): List<Double> {
        if (durationSec <= 0.0) return emptyList()
        val count = floor(durationSec / secondsPerBeat).toInt().coerceAtMost(256)
        return List(count + 1) { it * secondsPerBeat }
    }
}

/** Deterministic Mulberry32 PRNG — guarantees reproducible seeded variation across seeks. */
class KineRng(seed: Int) {
    private var state: Int = seed

    fun nextInt(): Int {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return t xor (t ushr 14)
    }

    /** Uniform Double in `[0.0, 1.0)`. */
    fun nextDouble(): Double = (nextInt().toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0

    /** Uniform Double in `[min, max)`. */
    fun range(min: Double, max: Double): Double = min + (max - min) * nextDouble()
}

/**
 * Deterministic, smooth, zero-allocation 1D value noise & fractal wiggle.
 * Used for organic camera trauma shake, living idle micro-drift, and procedural ribbons.
 */
object KineNoise {
    private fun hash(i: Int, seed: Int): Double {
        var h = i * 374761393 + seed * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h.toLong() and 0xFFFFFFFFL).toDouble() / 2147483648.0) - 1.0 // [-1, 1]
    }

    /** Smooth C2 1D noise in `[-1, 1]`. */
    fun noise1D(x: Double, seed: Int = 0): Double {
        val i = floor(x).toInt()
        val f = x - i
        val u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0)
        val a = hash(i, seed)
        val b = hash(i + 1, seed)
        return a + (b - a) * u
    }

    /** Two-octave organic wiggle at frequency [freqHz] and amplitude [amp]. */
    fun wiggle(timeSec: Double, freqHz: Double, amp: Double, seed: Int = 0): Double {
        val p = timeSec * freqHz
        val n = 0.72 * noise1D(p, seed) + 0.28 * noise1D(p * 2.17 + 13.37, seed xor 0x517CC1B7)
        return n * amp
    }
}
