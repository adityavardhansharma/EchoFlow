package com.echoflow.kine.showcase

import com.echoflow.kine.lang.KineDiagnostic
import com.echoflow.kine.runtime.KineCompiler
import com.echoflow.kine.runtime.KineEvaluator
import com.echoflow.kine.runtime.KineInteractiveState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KineShowcasesTest {

    @Test
    fun everyShowcaseCompilesLintCleanAndEvaluatesSmoothly() {
        for (show in KineShowcases.all) {
            val program = KineCompiler.compile(show.source)
            val errors = program.diagnostics.filter { it.severity == KineDiagnostic.Severity.ERROR }
            val warnings = program.diagnostics.filter { it.severity == KineDiagnostic.Severity.WARNING }
            assertTrue("${show.id} errors: $errors", errors.isEmpty())
            assertTrue("${show.id} motion lint warnings: $warnings", warnings.isEmpty())
            assertFalse("${show.id} must have actors", program.actors.isEmpty())

            // Scrub across 30 frames from start to end and ensure zero crashes & finite coordinates
            val dur = program.stage.durationSec
            for (step in 0..30) {
                val t = dur * (step / 30.0)
                val frame = KineEvaluator.evaluate(program, t)
                assertTrue(frame.camera.x.isFinite() && frame.camera.y.isFinite())
                for (a in frame.actors) {
                    assertTrue("${show.id}/${a.id} worldX finite", a.worldX.isFinite())
                    assertTrue("${show.id}/${a.id} worldY finite", a.worldY.isFinite())
                    assertTrue("${show.id}/${a.id} opacity in 0..1", a.opacity in 0.0..1.0)
                }
            }

            // Exercise interactive handler if present
            if (program.handlers.isNotEmpty()) {
                val interactive = KineInteractiveState()
                KineEvaluator.dispatchInteraction(program, "tap", 480.0, 270.0, 1.0, interactive, 2.0)
                KineEvaluator.dispatchInteraction(program, "drag", 520.0, 240.0, 1.1, interactive, 2.1)
                val post = KineEvaluator.evaluate(program, 1.2, interactive, 2.2)
                assertTrue(post.actors.isNotEmpty())
            }
        }
    }
}
