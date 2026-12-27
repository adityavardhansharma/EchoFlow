package com.echoflow.kine.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KineParserTest {

    @Test
    fun parsesFullCinemaCompositionCleanly() {
        val src = """
            stage 16:9 @ 128bpm dur 6s bg #09090F loop {
              grain 0.04
              vignette 0.32
              shutter 180deg
            }

            param energy = 1.0 (0.2..2.0) "Energy"
            param accent = #FF4D2E "Accent"

            palette {
              ink = #F5F2EB
              hot = ${'$'}accent
            }

            route arc_in {
              from (80, 320) -> (480, 120) -> (880, 320) smooth
            }

            actor hero : morph {
              shape "circle(r: 72)"
              at (480, 270)
              fill ${'$'}hot
              glow 28 color ${'$'}hot
              scale 0.0
            }

            actor pills : group {
              at (480, 360)
              for i in 0..3 {
                actor "pill_${'$'}i" : surface {
                  at (-180 + i * 120, 0) size (104, 38) radius 19
                  opacity 0
                }
              }
            }

            choreo {
              at beat(0) {
                camera push (480, 270) zoom 1.12 over 2b ease camera
                hero.scale -> 1.0 spring settle
                foley "sub" gain 0.8
              }
              at 2b {
                hero.morph -> "star(points: 5, r: 80, inner: 36)" over 0.6s ease whip trail 0.35
                hero.follow arc_in over 1.5b ease whip orient auto
              }
              at 4b {
                stagger "pill_*" by 90ms {
                  opacity -> 1.0 over 0.25s ease smoothstep
                  y -> -18 relative spring snappy
                }
              }
              on tap(x, y) {
                hero.x -> x spring tactile
                foley "chime"
              }
            }
        """.trimIndent()

        val (doc, diags) = KineParser.parse(src)
        val errors = diags.filter { it.severity == KineDiagnostic.Severity.ERROR }
        assertTrue("Expected zero parse errors, got: $errors", errors.isEmpty())
        assertEquals(128.0, doc.stage.bpm, 1e-6)
        assertEquals(960.0, doc.stage.width, 1e-6)
        assertEquals(540.0, doc.stage.height, 1e-6)
        assertEquals(2, doc.params.size)
        assertEquals(2, doc.palette.size)
        assertEquals(1, doc.routes.size)
        assertEquals(3, doc.routes[0].points.size)
        assertEquals(2, doc.actors.size)
        assertEquals(3, doc.choreo.size)
        assertEquals(1, doc.handlers.size)
    }
}
