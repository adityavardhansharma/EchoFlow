package com.echoflow.weave.compose.motion

import com.echoflow.weave.compose.WeaveAudio
import com.echoflow.weave.core.motion.PhysicsImpact
import kotlin.math.roundToInt

/**
 * Musical pentatonic collision sonifier for `Canvas(sound: true)` interactive physics toys.
 *
 * Maps smaller orbs to higher chime pitches and larger orbs to warmer bass notes along a lush
 * C-major pentatonic scale (`C4`..`A5`), with velocity-sensitive volume and rate-limiting so
 * even dense multi-orb collisions sound harmonious rather than noisy.
 */
class MotionSoundEngine(
    private val minIntervalMs: Long = 75L,
    private val maxNotesPerBurst: Int = 2,
    private val playFn: (freqHz: Double, durMs: Long, wave: String, volume: Double) -> Unit = { f, d, w, v ->
        WeaveAudio.playTone(f, d, w, v)
    },
) {
    private var lastNoteMs: Long = 0L

    companion object {
        /** C-major pentatonic scale spanning C4 to A5 (larger radius -> lower pitch). */
        val PENTATONIC_HZ = doubleArrayOf(
            261.63, // C4
            293.66, // D4
            329.63, // E4
            392.00, // G4
            440.00, // A4
            523.25, // C5
            587.33, // D5
            659.25, // E5
            783.99, // G5
            880.00, // A5
        )

        /** Maps a colliding body's view-unit [bodyRadius] (typical range 2.5..10) to a pentatonic frequency. */
        fun frequencyForRadius(bodyRadius: Double): Double {
            val norm = ((9.5 - bodyRadius) / 7.0).coerceIn(0.0, 1.0)
            val idx = (norm * PENTATONIC_HZ.lastIndex).roundToInt().coerceIn(0, PENTATONIC_HZ.lastIndex)
            return PENTATONIC_HZ[idx]
        }
    }

    /**
     * Plays musical chimes for the loudest newly spawned [impacts] if [nowMs] clears the cooldown.
     * Returns the number of notes actually triggered.
     */
    fun trigger(impacts: List<PhysicsImpact>, nowMs: Long = System.currentTimeMillis()): Int {
        if (impacts.isEmpty()) return 0
        if (lastNoteMs != 0L && nowMs - lastNoteMs < minIntervalMs) return 0
        val top = impacts.sortedByDescending { it.intensity }.take(maxNotesPerBurst)
        var played = 0
        for (imp in top) {
            val freq = frequencyForRadius(imp.bodyRadius)
            val vol = (0.14 + imp.intensity * 0.28).coerceIn(0.12, 0.45)
            val durMs = (110L + (imp.intensity * 140.0).toLong()).coerceIn(90L, 260L)
            val wave = if (imp.bodyRadius >= 6.5) "triangle" else "sine"
            playFn(freq, durMs, wave, vol)
            played++
        }
        if (played > 0) lastNoteMs = nowMs
        return played
    }

    fun reset() {
        lastNoteMs = 0L
    }
}
