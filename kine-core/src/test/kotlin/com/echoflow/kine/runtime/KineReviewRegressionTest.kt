package com.echoflow.kine.runtime

import com.echoflow.kine.core.KineContour
import com.echoflow.kine.core.KineEase
import com.echoflow.kine.core.KineShapes
import com.echoflow.kine.core.KineSpring
import com.echoflow.kine.core.Vec2
import com.echoflow.kine.lang.KinePrompt
import com.echoflow.kine.showcase.KineShowcases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KineReviewRegressionTest {

    @Test
    fun longSpringAndOverdampedSpringNeverCrashOrOverflow() {
        val src = """
            stage 16:9 @ 120bpm dur 10s
            actor a : morph { shape "cross(r: 2, thick: 4)"; at (100, 100) }
            choreo {
              at 0s { a.x -> 400 over 8s spring snappy }
            }
        """.trimIndent()
        val prog = KineCompiler.compile(src)
        assertFalse("Should not fail compilation: ${prog.diagnostics}", prog.hasErrors)
        val frame = KineEvaluator.evaluate(prog, 4.0)
        assertTrue(frame.actors.first().worldX.isFinite())

        val extreme = KineSpring(0.04, -1.0, "overdamped")
        val sample = extreme.evaluate(0.0, 100.0, 0.0, 3.0)
        assertTrue("Overdamped position must stay finite: ${sample.value}", sample.value.isFinite())
        assertTrue("Overdamped velocity must stay finite: ${sample.velocity}", sample.velocity.isFinite())
        assertEquals(100.0, sample.value, 0.01)

        // > 10s spring clamps cleanly and emits diagnostic
        val clamped = KineCompiler.compile("""
            stage 16:9 dur 15s
            actor a : morph { at (0, 0) }
            choreo { at 0s { a.x -> 10 over 14s spring snappy } }
        """.trimIndent())
        assertTrue(clamped.diagnostics.any { it.code == "spring_duration_clamped" })
    }

    @Test
    fun nestedActorLoopsStayBoundedBySharedWorkBudget() {
        val evil = """
            stage 16:9 dur 2s
            for i in 0..96 {
              for j in 0..96 {
                for k in 0..96 {
                  actor "a_${'$'}i_${'$'}j_${'$'}k" : morph { at (10, 10) }
                }
              }
            }
        """.trimIndent()
        val prog = KineCompiler.compile(evil)
        assertTrue("Actor count bounded <= 256, was ${prog.actors.size}", prog.actors.size <= 256)
        assertTrue("Budget diagnostic emitted", prog.diagnostics.any { it.code == "budget_exceeded" })
    }

    @Test
    fun semicolonSeparatedPromptExamplePreservesAllPropertiesAndFoley() {
        val prompt = KinePrompt.section()
        val block = prompt.substringAfter("```kine\n").substringBefore("\n```")
        val prog = KineCompiler.compile(block)
        assertFalse("Prompt example should compile without errors: ${prog.diagnostics}", prog.hasErrors)
        val title = prog.actors.first { it.id == "title" }
        assertEquals(TextRevealKind.KERNING_SNAP, title.reveal)
        assertEquals(150.0, title.y.initial, 1e-6)
        assertTrue("Prompt example must preserve foley whoosh", prog.foleyCues.any { it.sound == "whoosh" })
        assertTrue("Prompt example must preserve foley chime", prog.foleyCues.any { it.sound == "chime" })
    }

    @Test
    fun hopEaseReturnsToStartWithoutEndJump() {
        val src = """
            stage 16:9 dur 3s
            actor a : morph { at (100, 200) }
            choreo {
              at 0s { a.y -> 100 over 1s ease hop }
              at 1.2s { a.y -> -20 relative over 0.5s ease snap }
            }
        """.trimIndent()
        val prog = KineCompiler.compile(src)
        val peak = KineEvaluator.evaluate(prog, 0.5).actors.first().worldY
        val justBeforeEnd = KineEvaluator.evaluate(prog, 0.999).actors.first().worldY
        val afterEnd = KineEvaluator.evaluate(prog, 1.05).actors.first().worldY
        val afterRel = KineEvaluator.evaluate(prog, 2.0).actors.first().worldY
        assertEquals(100.0, peak, 1.0)
        assertEquals(200.0, justBeforeEnd, 1.0)
        assertEquals("Hop must settle back to 200 without jumping to 100", 200.0, afterEnd, 1e-6)
        assertEquals("Relative move after hop offsets from settled 200 -> 180", 180.0, afterRel, 1e-3)
    }

    @Test
    fun staggerInsideSequenceAdvancesCursorByFullChildDuration() {
        val src = """
            stage 16:9 @ 120bpm dur 6s
            actor p0 : surface { at (100, 100); opacity 0 }
            actor p1 : surface { at (200, 100); opacity 0 }
            actor end_card : type { text "DONE"; at (480, 270); opacity 0 }
            choreo {
              sequence at 0s {
                stagger "p*" by 0.2s {
                  opacity -> 1.0 over 0.5s ease smoothstep
                }
                end_card.opacity -> 1.0 over 0.2s ease smoothstep
              }
            }
        """.trimIndent()
        val prog = KineCompiler.compile(src)
        // p0 runs 0..0.5, p1 runs 0.2..0.7 -> end_card must start at 0.7, so at 0.5 it is still 0
        assertEquals(0.0, KineEvaluator.evaluate(prog, 0.5).actors.first { it.id == "end_card" }.opacity, 1e-6)
        assertEquals(1.0, KineEvaluator.evaluate(prog, 1.0).actors.first { it.id == "end_card" }.opacity, 1e-6)
    }

    @Test
    fun inlineSubtitleAndRadiusZeroArePreserved() {
        val prog = KineCompiler.compile(KineShowcases.PRODUCT_LAUNCH_REEL.source)
        val card = prog.actors.first { it.id == "hero_card" }
        assertEquals("Global 120fps runtime", card.subtitle)

        val sharp = KineCompiler.compile("""
            stage 16:9 dur 2s
            actor c : surface { at (100, 100) size (104, 38) radius 0 }
        """.trimIndent())
        assertEquals(0.0, sharp.actors.first().radius.initial, 1e-6)
    }

    @Test
    fun touchHandlersReadLiveParamsNormalizeRotationAndKeepGroupedActorsInLocalSpace() {
        val src = """
            stage 16:9 dur 4s
            param boost = 2.5 (0.5..4.0) "Boost"
            actor grp : group {
              at (100, 50)
              actor child : morph { at (20, 10) }
            }
            choreo {
              on tap(x, y) {
                child.x -> x spring quick
                child.scale -> ${'$'}boost spring quick
                child.rotation -> 45 spring quick
              }
            }
        """.trimIndent()
        val prog = KineCompiler.compile(src)
        val interactive = KineInteractiveState()
        // Initial worldX = 100 + 20 = 120; tap at world x = 300
        KineEvaluator.dispatchInteraction(prog, "tap", 300.0, 60.0, 0.0, interactive, 0.0)
        assertTrue(interactive.hasActiveMotion(0.05))
        // Immediately at t=0.0, child must NOT jump from 120 to 220!
        val atZero = KineEvaluator.evaluate(prog, 0.0, interactive, 0.0).actors.first { it.id == "child" }
        assertEquals(120.0, atZero.worldX, 0.5)
        // Once settled at t=2.0s, worldX == 300, scale == 2.5, rotationDeg == 45, and motion is no longer active
        val settled = KineEvaluator.evaluate(prog, 0.0, interactive, 2.0).actors.first { it.id == "child" }
        assertEquals(300.0, settled.worldX, 1.0)
        assertEquals(2.5, settled.scaleX, 0.05)
        assertEquals(45.0, settled.rotationDeg, 0.5)
        assertFalse("Settled touch springs should not keep frame loop running", interactive.hasActiveMotion(2.5))
    }

    @Test
    fun bezierDegenerateEndpointSlopeAndSquareContourAlignmentAreExact() {
        val linear = KineEase.Bezier(0.0, 0.0, 1.0, 1.0)
        assertEquals(1.0, linear.slope(0.0), 1e-4)
        assertEquals(1.0, linear.slope(1.0), 1e-4)

        val src = KineContour(doubleArrayOf(0.0, 1.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0, 1.0), closed = true)
        val tgt = KineContour(doubleArrayOf(0.0, 0.0, 1.0, 1.0), doubleArrayOf(1.0, 0.0, 0.0, 1.0), closed = true)
        val aligned = src.alignTarget(tgt)
        for (i in 0 until 4) {
            assertEquals("Aligned x[$i]", src.xs[i], aligned.xs[i], 1e-9)
            assertEquals("Aligned y[$i]", src.ys[i], aligned.ys[i], 1e-9)
        }

        // Cross with tiny radius never throws
        val tiny = KineShapes.cross(r = 2.0, thick = 4.0)
        assertEquals(KineContour.DEFAULT_POINTS, tiny.size)
        assertTrue(abs(tiny.xs[0]) <= 2.1)
    }

    @Test
    fun cameraPanOverExplicitDurationRetimesDefaultSpring() {
        val prog = KineCompiler.compile("""
            stage 16:9 dur 6s
            choreo {
              at 0s { camera pan (600, 270) over 2s }
            }
        """.trimIndent())
        val mid = KineEvaluator.evaluate(prog, 0.5).camera.x
        // With a 2s spring (instead of 0.56s), at t=0.5s camera should still be well short of 600
        assertTrue("Expected 2s camera spring to be mid-flight at 0.5s, got $mid", mid < 570.0)
    }
}
