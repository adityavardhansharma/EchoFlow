package com.echoflow.weave.compose

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Native Android audio primitives for Weave mini-apps:
 * - `!speak(text, lang?, rate?)`: Text-to-Speech (pronunciation, language tutors, flashcards)
 * - `!tone(freq, dur?, wave?, volume?)`: lightweight PCM waveform synthesizer (music theory,
 *   metronomes, timers, games) with anti-click attack/release envelope.
 */
object WeaveAudio {
    private const val SAMPLE_RATE = 44_100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var pendingSpeak: Triple<String, String?, Float>? = null

    fun speak(context: Context, text: String, lang: String? = null, rate: Float = 1f) {
        val clean = text.trim().take(1_200)
        if (clean.isEmpty()) return
        val clampedRate = rate.coerceIn(0.5f, 2.0f)
        val engine = tts
        if (engine != null && ttsReady) {
            speakNow(engine, clean, lang, clampedRate)
            return
        }
        pendingSpeak = Triple(clean, lang, clampedRate)
        if (engine == null) {
            synchronized(this) {
                if (tts == null) {
                    var created: TextToSpeech? = null
                    created = TextToSpeech(context.applicationContext) { status ->
                        if (status == TextToSpeech.SUCCESS) {
                            ttsReady = true
                            val p = pendingSpeak
                            pendingSpeak = null
                            if (p != null && created != null) {
                                speakNow(created!!, p.first, p.second, p.third)
                            }
                        } else {
                            // Clear failed engine so subsequent calls can retry initialization cleanly
                            synchronized(this) {
                                ttsReady = false
                                pendingSpeak = null
                                if (tts === created) tts = null
                            }
                            runCatching { created?.shutdown() }
                        }
                    }
                    tts = created
                }
            }
        }
    }

    private fun speakNow(engine: TextToSpeech, text: String, lang: String?, rate: Float) {
        runCatching {
            engine.language = if (!lang.isNullOrBlank()) Locale.forLanguageTag(lang) else Locale.getDefault()
            engine.setSpeechRate(rate)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "weave-${System.nanoTime()}")
        }
    }

    /** Generates 16-bit mono PCM samples for [freqHz] and [durMs] with a smooth 12ms fade envelope. */
    fun synthesizePcm(freqHz: Double, durMs: Long, wave: String = "sine", volume: Double = 0.4): ShortArray {
        val f = freqHz.coerceIn(55.0, 4_186.0)
        val ms = durMs.coerceIn(20L, 2_000L)
        val amp = volume.coerceIn(0.0, 0.85)
        val count = ((SAMPLE_RATE * ms) / 1000L).toInt().coerceAtLeast(1)
        val fadeSamples = minOf((SAMPLE_RATE * 12) / 1000, count / 2).coerceAtLeast(1)
        val pcm = ShortArray(count)
        for (i in 0 until count) {
            val phase = (i.toDouble() * f / SAMPLE_RATE) % 1.0
            val raw = when (wave.lowercase()) {
                "square" -> if (phase < 0.5) 1.0 else -1.0
                "saw" -> 2.0 * phase - 1.0
                "triangle" -> 1.0 - 4.0 * abs(phase - 0.5)
                else -> sin(2.0 * PI * phase)
            }
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i >= count - fadeSamples -> (count - 1 - i).toDouble() / fadeSamples
                else -> 1.0
            }
            pcm[i] = (raw * env * amp * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return pcm
    }

    /** Plays a synthesized musical tone asynchronously on an IO thread. */
    fun playTone(freqHz: Double, durMs: Long = 180L, wave: String = "sine", volume: Double = 0.4) {
        scope.launch {
            runCatching {
                val samples = synthesizePcm(freqHz, durMs, wave, volume)
                val bytes = samples.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(bytes.coerceAtLeast(2048))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                try {
                    track.write(samples, 0, samples.size)
                    track.play()
                    kotlinx.coroutines.delay(durMs.coerceIn(20L, 2_000L) + 40L)
                } finally {
                    runCatching { track.stop() }
                    track.release()
                }
            }
        }
    }
}
