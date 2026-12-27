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
import com.echoflow.weave.compose.WeaveBlock
import com.echoflow.weave.compose.motion.MotionBitmapPalette
import com.echoflow.weave.compose.motion.MotionBitmapRenderer
import com.echoflow.weave.compose.render.Registry
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.runtime.WeaveRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Robolectric Compose + offscreen bitmap tests for PR 4's 120fps MotionCanvas engine. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MotionCanvasTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val runtime = WeaveRuntime(db, Registry.names)

    @After fun close() { runtime.close(); db.close() }

    private fun mountMotion(source: String) {
        compose.mainClock.autoAdvance = false
        val c = runtime.controller(null, null, source.hashCode())
        compose.setContent {
            MaterialTheme {
                WeaveBlock(c, MarkdownExtensionBlock(0, "weave", "weave", source, true))
            }
        }
        repeat(8) { compose.mainClock.advanceTimeBy(32L) }
    }

    @Test fun `MotionCanvas renders Magic Move beats, captions, transport controls, and steps beats`() {
        mountMotion(
            """
            @weave 1 id: tcp_test title: "TCP Handshake"
            root = Card(gap: s) [
              Canvas(view: [0, 0, 100, 60], h: l, label: "TCP stage", playing: true, controls: true) [
                beat("Client sends SYN", dur: 2s) [
                  box(8, 20, 26, 18, id: "c", label: "Client", tone: primary),
                  box(66, 20, 26, 18, id: "s", label: "Server", tone: neutral),
                  connect(from: "c", to: "s", flow: true, stroke: primary, label: "SYN")
                ],
                beat("Server replies SYN-ACK", dur: 2s) [
                  box(8, 20, 26, 18, id: "c", label: "Client", tone: neutral),
                  box(66, 20, 26, 18, id: "s", label: "Server", tone: positive),
                  connect(from: "s", to: "c", flow: true, stroke: positive, label: "SYN-ACK")
                ]
              ]
            ]
            """.trimIndent(),
        )

        compose.onNodeWithContentDescription("TCP stage").assertIsDisplayed()
        compose.onNodeWithText("1/2").assertIsDisplayed()
        compose.onNodeWithText("Client sends SYN").assertIsDisplayed()
        compose.onNodeWithText("1×").assertIsDisplayed()

        // Step to beat 2
        compose.onNodeWithContentDescription("Next beat").performClick()
        compose.mainClock.advanceTimeBy(64L)
        compose.onNodeWithText("2/2").assertIsDisplayed()
        compose.onNodeWithText("Server replies SYN-ACK").assertIsDisplayed()

        // Cycle playback speed 1x -> 2x -> 0.5x
        compose.onNodeWithText("1×").performClick()
        compose.mainClock.advanceTimeBy(32L)
        compose.onNodeWithText("2×").assertIsDisplayed()

        compose.onNodeWithText("2×").performClick()
        compose.mainClock.advanceTimeBy(32L)
        compose.onNodeWithText("0.5×").assertIsDisplayed()

        // Pause & Resume toggle
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.mainClock.advanceTimeBy(32L)
        compose.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test fun `MotionCanvas steps 2D physics, handles, particles, and fields across frames without crashing`() {
        mountMotion(
            """
            @weave 1 id: lab_test title: "Physics Lab"
            ${'$'}angle = 45
            root = Card(gap: s) [
              Canvas(view: [0, 0, 100, 60], h: l, label: "Physics stage", physics: true, gravity: 85, interactiveCamera: true, controls: true) [
                body(id: "pin", x: 50, y: 8, r: 3, fixed: true, fill: muted),
                body(id: "bob", x: 64, y: 34, r: 6, fill: primary, label: "m", trail: 12),
                springLink(from: "pin", to: "bob", rest: 22, stiffness: 140, damping: 6),
                particles(50, 30, rate: 24, speed: 20, gravity: 0, life: 1.0),
                field(x: 50, y: 30, mode: swirl, strength: 50, radius: 35, touch: true),
                handle("dial", value: ${'$'}angle, x: 24, y: 30, constraint: orbit, bounds: [24, 30, 12], autoSpin: 30)
              ]
            ]
            """.trimIndent(),
        )

        compose.onNodeWithContentDescription("Physics stage").assertIsDisplayed()
        // Advance 10 frames smoothly at 16ms each
        repeat(10) { compose.mainClock.advanceTimeBy(16L) }
        compose.onNodeWithContentDescription("Reset camera").assertIsDisplayed()
    }

    @Test fun `MotionBitmapRenderer produces crisp non-empty bitmaps for offscreen widgets and sharing`() {
        val src = """
            @weave 1 id: bmp_test title: "Plot"
            root = Canvas(view: [0, 0, 100, 60], label: "Wave") [
              axes(x: [8, 92], y: [8, 52], origin: [8, 30], grid: true),
              plot(fn: x => 30 - sin((x - 8) * 0.12) * 16, domain: [8, 92], samples: 36, stroke: primary, width: 2.5),
              box(60, 10, 28, 12, id: "badge", label: "sin(x)", tone: primary)
            ]
        """.trimIndent()
        val p = Compiler.compile(src, BuiltinCatalog)
        val s = Session(p)
        val canvas = s.root()!!
        val ev = s.evaluator()
        val scene = MotionCompiler.compile(canvas, callFn = { fn, args -> ev.safeCall(fn, args) })

        val bmp = MotionBitmapRenderer.renderFrame(
            scene = scene,
            widthPx = 400,
            heightPx = 240,
            timeMs = 500L,
            palette = MotionBitmapPalette(background = 0xFF0A0A0D.toInt()),
        )
        assertEquals(400, bmp.width)
        assertEquals(240, bmp.height)

        // Verify distinct non-background pixels were actually drawn
        var drawnPixels = 0
        val bg = 0xFF0A0A0D.toInt()
        for (y in 0 until bmp.height step 4) {
            for (x in 0 until bmp.width step 4) {
                if (bmp.getPixel(x, y) != bg) drawnPixels++
            }
        }
        assertTrue("Expected drawn strokes/boxes in rendered bitmap, got $drawnPixels pixels", drawnPixels > 50)
    }
}
