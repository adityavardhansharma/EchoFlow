package com.echoflow.kine.compose

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.echoflow.kine.core.KineRng
import com.echoflow.kine.runtime.FoleyCue
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Procedural Real-Time Studio Foley Synthesizer for KINE.
 *
 * Synthesizes crisp, zero-asset PCM foley directly from `choreo` `foley` cues (`sub`, `whoosh`,
 * `click`, `tick`, `chime`, `thud`, `pop`, `shimmer`, `spark`) on a dedicated low-priority audio
 * thread so 120fps frame scheduling never stutters.
 */
object KineFoleyEngine {

    private const val SAMPLE_RATE = 44_100
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kine-foley-synth").apply { isDaemon = true }
    }

    fun play(cue: FoleyCue) {
        if (cue.gain <= 0.01) return
        executor.execute {
            runCatching {
                val pcm = synthesize(cue.sound, cue.gain.coerceIn(0.05, 1.2), cue.pitch.coerceIn(0.35, 3.0))
                val byteLen = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteLen.coerceAtLeast(2048))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val ms = ((pcm.size.toDouble() / SAMPLE_RATE) * 1000.0).toLong().coerceIn(30L, 900L)
                Thread.sleep(ms + 40L)
                track.stop()
                track.release()
            }
        }
    }

    internal fun synthesize(sound: String, gain: Double, pitch: Double): ShortArray {
        val durSec = when (sound.lowercase()) {
            "click", "tick" -> 0.045
            "pop" -> 0.095
            "thud" -> 0.16
            "spark" -> 0.18
            "whoosh" -> 0.34
            "sub" -> 0.42
            "chime", "shimmer" -> 0.48
            else -> 0.14
        }
        val n = (SAMPLE_RATE * durSec).toInt().coerceIn(256, SAMPLE_RATE)
        val out = ShortArray(n)
        val rng = KineRng(sound.hashCode() xor 0x2F6E2B1)
        var lp = 0.0

        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / n
            val attack = (t / 0.004).coerceIn(0.0, 1.0)
            val sample = when (sound.lowercase()) {
                "sub" -> {
                    val f = (78.0 - 44.0 * u) * pitch
                    val env = attack * exp(-6.2 * t)
                    (sin(2.0 * PI * f * t) + 0.25 * sin(4.0 * PI * f * t)) * env
                }
                "whoosh" -> {
                    val white = rng.range(-1.0, 1.0)
                    val cutoff = 0.03 + 0.18 * sin(PI * u) * pitch.coerceIn(0.5, 2.0)
                    lp += (white - lp) * cutoff.coerceIn(0.01, 0.5)
                    val env = sin(PI * u) * sin(PI * u)
                    lp * env * 2.2
                }
                "click" -> {
                    val env = exp(-120.0 * t)
                    (sin(2.0 * PI * 1850.0 * pitch * t) * 0.65 + rng.range(-0.35, 0.35)) * env
                }
                "tick" -> {
                    val env = exp(-150.0 * t)
                    sin(2.0 * PI * 3200.0 * pitch * t) * env
                }
                "thud" -> {
                    val f = (120.0 * exp(-10.0 * t) + 46.0) * pitch
                    val env = attack * exp(-16.0 * t)
                    sin(2.0 * PI * f * t) * env
                }
                "pop" -> {
                    val f = (280.0 + 520.0 * u) * pitch
                    val env = attack * exp(-28.0 * t)
                    sin(2.0 * PI * f * t) * env
                }
                "chime" -> {
                    val f = 587.33 * pitch // D5
                    val env = attack * exp(-6.5 * t)
                    (0.58 * sin(2.0 * PI * f * t) +
                        0.28 * sin(2.0 * PI * f * 1.5 * t) +
                        0.14 * sin(2.0 * PI * f * 2.0 * t)) * env
                }
                "shimmer" -> {
                    val f = 880.0 * pitch
                    val env = attack * exp(-5.2 * t)
                    (0.45 * sin(2.0 * PI * f * t) +
                        0.35 * sin(2.0 * PI * f * 1.25 * t) +
                        0.20 * sin(2.0 * PI * f * 1.5 * t)) * env
                }
                "spark" -> {
                    val f = 1480.0 * pitch
                    val env = attack * exp(-18.0 * t)
                    (0.6 * sin(2.0 * PI * f * t) + 0.4 * sin(2.0 * PI * f * 2.75 * t)) * env
                }
                else -> {
                    val env = attack * exp(-20.0 * t)
                    sin(2.0 * PI * 660.0 * pitch * t) * env
                }
            }
            val scaled = (sample * gain * 0.72 * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = scaled.toShort()
        }
        return out
    }
}
