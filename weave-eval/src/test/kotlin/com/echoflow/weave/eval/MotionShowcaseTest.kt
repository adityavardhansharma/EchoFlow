package com.echoflow.weave.eval

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.motion.MagicMove
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionGeometryLint
import com.echoflow.weave.core.program.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end verification of all 8 golden motion showcase programs:
 * compile cleanly at Tier 4, pass Scoring/CheckRunner, evaluate every beat through MagicMove,
 * and pass mobile 360dp & 412dp MotionGeometryLint with zero errors.
 */
class MotionShowcaseTest {

    @Test
    fun allEightGoldenMotionShowcasesCompileScoreAndPassMobileGeometryLint() {
        assertEquals(8, MotionTasks.showcases.size)
        for (showcase in MotionTasks.showcases) {
            val id = showcase.task.id
            val program = Compiler.compile(showcase.referenceSource, BuiltinCatalog)
            assertEquals(
                "Showcase '$id' had compile errors: ${program.errors}",
                emptyList<String>(),
                program.errors.map { it.toString() },
            )

            // 1. Score through weave-eval Harness Scoring (includes Check.MotionValid)
            val reply = "Here's an interactive visualization.\n\n```weave\n${showcase.referenceSource}\n```\n"
            val score = Scoring.score(showcase.task, reply, tier = 4, phase = 4)
            assertTrue("Showcase '$id' failed eval scoring: ${score.detail}", score.completed)
            assertTrue("Showcase '$id' parseOk should be true", score.parseOk)
            assertTrue("Showcase '$id' renders should be true", score.renders)
            assertEquals("Showcase '$id' dropped nodes", 0, score.dropped)

            // 2. Compile MotionScene, step beats/timestamps, and lint on 360dp & 412dp viewports
            val session = Session(program)
            val ev = session.evaluator()
            val canvas = session.nodes().first { it.type == "Canvas" }
            assertTrue("Showcase '$id' should trigger advanced MotionCanvas", MotionCompiler.isAdvanced(canvas))

            val scene = MotionCompiler.compile(canvas, callFn = { fn, args -> ev.safeCall(fn, args) })
            val report = MotionGeometryLint.lint(scene, listOf(360, 412))
            assertTrue(
                "Showcase '$id' failed mobile geometry lint: ${report.errors}",
                report.passed,
            )

            // 3. Evaluate at start, midpoint, and end to ensure no NaN / exceptions during morphing
            val total = scene.totalDurationMs.coerceAtLeast(2000L)
            for (t in listOf(0L, total / 3, (total * 2) / 3, total)) {
                val frame = MagicMove.evaluate(scene, t, reducedMotion = false)
                assertTrue("Showcase '$id' produced empty marks at t=$t", frame.marks.isNotEmpty())
            }
        }
    }
}
