package com.echoflow.kine.runtime

import com.echoflow.kine.lang.KineDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KineCompilerEvaluatorTest {

    @Test
    fun compilesUnrollsStaggersAndEvaluatesDeterministically() {
        val src = """
            stage 16:9 @ 120bpm dur 6s bg #09090F loop
            param boost = 1.5 (0.5..3.0) "Boost"
            palette {
              hot = #FF4D2E
              lime = #C8FF3D
            }
            route swoop {
              from (100, 300) -> (480, 120) -> (860, 300) smooth
            }
            actor backdrop : inkwater {
              ground #09090F
              tint ${'$'}hot
            }
            actor orb : morph {
              shape "circle(r: 60)"
              at (100, 300)
              fill ${'$'}hot
            }
            actor stack : group {
              at (480, 360)
              for i in 0..3 {
                actor "pill_${'$'}i" : surface {
                  at (-180 + i * 120, 0) size (100, 36)
                  title "S${'$'}{i + 1}"
                  opacity 0
                }
              }
            }
            choreo {
              at 0b {
                orb.follow swoop over 2b ease whip orient auto
                backdrop.pulse(480, 270, 0.9)
                foley "whoosh"
              }
              at 2b {
                orb.morph -> "star(points: 5, r: 75, inner: 35)" over 0.5s ease snap trail 0.3
                orb.fill -> ${'$'}lime over 0.35s ease smoothstep
                stagger "pill_*" by 80ms {
                  opacity -> 1.0 over 0.2s ease smoothstep
                  y -> -20 relative spring snappy
                }
              }
              on tap(x, y) {
                backdrop.pulse(x, y, 1.0)
                orb.x -> x spring tactile
                foley "chime"
              }
            }
        """.trimIndent()

        val program = KineCompiler.compile(src)
        assertFalse("Should have zero compile errors: ${program.diagnostics}", program.hasErrors)
        assertEquals(7, program.actors.size) // backdrop, orb, stack, pill_0..pill_3

        // Deterministic seek forward & backward yields byte-identical coordinates
        val f1a = KineEvaluator.evaluate(program, 0.5)
        val f2 = KineEvaluator.evaluate(program, 2.2)
        val f1b = KineEvaluator.evaluate(program, 0.5)
        val orb1a = f1a.actors.first { it.id == "orb" }
        val orb1b = f1b.actors.first { it.id == "orb" }
        assertEquals(orb1a.worldX, orb1b.worldX, 1e-9)
        assertEquals(orb1a.worldY, orb1b.worldY, 1e-9)
        assertTrue("Orb moving along whip arc at midpoint has real speed (> 200 px/s)", kotlin.math.hypot(orb1a.vx, orb1a.vy) > 200.0)

        // Verify staggered pills rise in sequence (pill_0 already moving before pill_3)
        val fStagger = KineEvaluator.evaluate(program, 1.10)
        val p0 = fStagger.actors.first { it.id == "pill_0" }
        val p3 = fStagger.actors.first { it.id == "pill_3" }
        assertTrue("pill_0 should fade in ahead of pill_3: p0=${p0.opacity}, p3=${p3.opacity}", p0.opacity > p3.opacity)

        // Verify interactive tap dispatches pulse, spring override & foley
        val interactive = KineInteractiveState()
        val foley = KineEvaluator.dispatchInteraction(program, "tap", 720.0, 200.0, 1.5, interactive, 10.0)
        assertEquals(1, foley.size)
        assertEquals("chime", foley[0].sound)
        val afterTap = KineEvaluator.evaluate(program, 1.5, interactive, 10.5)
        val tappedOrb = afterTap.actors.first { it.id == "orb" }
        assertTrue("Orb moved toward tapped x=720, got ${tappedOrb.worldX}", tappedOrb.worldX > 650.0)
        val tappedWater = afterTap.actors.first { it.id == "backdrop" }
        assertTrue("InkWater has active pulse", tappedWater.activePulses.isNotEmpty())
        assertTrue("f2 frame evaluated cleanly", f2.actors.isNotEmpty())
    }

    @Test
    fun motionQualityLinterCatchesFloatySpatialAndJellyOnType() {
        val bad = """
            stage 16:9 @ 120bpm dur 2s
            actor title : type {
              text "Readable Headline"
              at (480, 270)
            }
            choreo {
              at 0s {
                title.x -> 600 over 0.6s ease smoothstep
                title.scale -> 1.1 spring jelly
              }
            }
        """.trimIndent()

        val program = KineCompiler.compile(bad)
        val codes = program.diagnostics.map { it.code }.toSet()
        assertTrue("Expected floaty_spatial_ease warning, got $codes", "floaty_spatial_ease" in codes)
        assertTrue("Expected jelly_on_readable_type warning, got $codes", "jelly_on_readable_type" in codes)
        assertTrue(program.diagnostics.none { it.severity == KineDiagnostic.Severity.ERROR })
    }
}
