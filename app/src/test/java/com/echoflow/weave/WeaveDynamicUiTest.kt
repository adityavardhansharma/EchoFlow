package com.echoflow.weave

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.echoflow.data.AppDatabase
import com.echoflow.ui.components.MarkdownExtensionBlock
import com.echoflow.weave.compose.WeaveAudio
import com.echoflow.weave.compose.WeaveBlock
import com.echoflow.weave.compose.motion.WeaveAnimValues
import com.echoflow.weave.compose.render.Registry
import com.echoflow.weave.core.eval.AnimSpec
import com.echoflow.weave.runtime.WeaveRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** Compose + Robolectric tests for PR 2: real spring/tween, Knob, NavBar, VoiceInput, PhotoPick, Audio synth, Shader, dynamic chrome. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WeaveDynamicUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val runtime = WeaveRuntime(db, Registry.names)

    @After fun close() { runtime.close(); db.close() }

    private fun mount(source: String) {
        val c = runtime.controller(null, null, source.hashCode())
        compose.setContent {
            MaterialTheme {
                WeaveBlock(c, MarkdownExtensionBlock(0, "weave", "weave", source, true))
            }
        }
        compose.waitForIdle()
    }

    @Test fun `Knob, NavBar, VoiceInput and PhotoPick render and NavBar switches pages`() {
        mount(
            """
            @weave 1 id: studio title: "Audio Studio" size: card
            ${'$'}tab = 0
            ${'$'}bpm = 120
            ${'$'}spoken = ""
            ${'$'}photo = null
            root = NavBar(${'$'}tab, labels: ["Dial", "Capture"], icons: ["tune", "mic"]) [
              Knob(${'$'}bpm, min: 40, max: 220, step: 1, label: "Tempo", suffix: " bpm"),
              Column(gap: s) [
                VoiceInput(${'$'}spoken, label: "Speak phrase"),
                PhotoPick(${'$'}photo, label: "Snap menu")
              ]
            ]
            """.trimIndent(),
        )
        compose.onNodeWithText("Audio Studio").assertIsDisplayed()
        compose.onNodeWithText("120 bpm").assertIsDisplayed()
        compose.onNodeWithText("Tempo").assertIsDisplayed()

        compose.onNodeWithText("Capture").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Speak phrase").assertIsDisplayed()
        compose.onNodeWithText("Snap menu").assertIsDisplayed()
    }

    @Test fun `interactive Shader and spring-animated Canvas render without crashing`() {
        val source = """
            @weave 1 id: glow title: "Glow" size: card
            ${'$'}x = 50
            root = Column(gap: s) [
              Shader(plasma, interactive: true, intensity: 1.2, h: s) [Title("Plasma")],
              Canvas(view: [0, 0, 100, 60], h: s, label: "Spring ball") [
                circle(spring(${'$'}x, bouncy), tween(30, fast), 8, fill: primary)
              ]
            ]
        """.trimIndent()
        val c = runtime.controller(null, null, source.hashCode())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                WeaveBlock(c, MarkdownExtensionBlock(0, "weave", "weave", source, true))
            }
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(32L)
            Thread.sleep(20)
        }
        compose.onNodeWithText("Plasma").assertIsDisplayed()
        compose.onNodeWithContentDescription("Spring ball").assertIsDisplayed()
    }

    @Test fun `WeaveAudio synthesizes valid bounded PCM waveforms with smooth fade envelope`() {
        for (wave in listOf("sine", "triangle", "square", "saw")) {
            val pcm = WeaveAudio.synthesizePcm(440.0, 200L, wave, 0.5)
            assertTrue("pcm size for $wave", pcm.size > 4000)
            // Attack and release fade prevent audible clicks at edges
            assertEquals(0, pcm.first().toInt())
            assertTrue(abs(pcm.last().toInt()) < 64)
            assertTrue("non-silent $wave", pcm.maxOf { abs(it.toInt()) } > 2000)
        }
    }

    @Test fun `WeaveAnimValues resolves spring, tween, and reduced motion snap specs`() {
        val bouncy = WeaveAnimValues.floatSpec(AnimSpec("spring", "bouncy"), reducedMotion = false)
        val fast = WeaveAnimValues.floatSpec(AnimSpec("tween", "fast"), reducedMotion = false)
        val snapped = WeaveAnimValues.floatSpec(AnimSpec("spring", "bouncy"), reducedMotion = true)
        assertTrue(bouncy is androidx.compose.animation.core.SpringSpec)
        assertTrue(fast is androidx.compose.animation.core.TweenSpec)
        assertTrue(snapped is androidx.compose.animation.core.SnapSpec)
    }
}
