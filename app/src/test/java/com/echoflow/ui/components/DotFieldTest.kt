package com.echoflow.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class DotFieldTest {
    @Test
    fun everyArrangementStaysInsideTheOrb() {
        val out = FloatArray(4)
        for (state in DotState.entries) for (frame in 0..400) for (i in 0 until DotField.COUNT) {
            DotField.place(state, i, frame * 0.05f, out)
            // DotOrb draws positions at 92% of its half width.
            assertTrue("$state dot $i", hypot(out[0], out[1]) * 0.92f + out[2] <= 1f)
            assertTrue("$state dot $i", out[2] >= 0f && out[3] in -0.001f..1.001f)
        }
    }

    @Test
    fun dotsTravelToTheNewStateInsteadOfJumping() {
        val field = DotField()
        val start = field.x.copyOf()
        field.step(DotState.Delegate, 0f, 0.016f)
        assertTrue(field.x.indices.all { kotlin.math.abs(field.x[it] - start[it]) < 0.3f })

        val target = FloatArray(4)
        repeat(300) { field.step(DotState.Delegate, 0f, 0.016f) }
        for (i in 0 until DotField.COUNT) {
            DotField.place(DotState.Delegate, i, 0f, target)
            assertEquals(target[0], field.x[i], 0.01f)
            assertEquals(target[1], field.y[i], 0.01f)
        }
    }

    @Test
    fun marksFitTheirBox() {
        for (state in DotState.entries) markDots(state).toList().chunked(3).forEach { (x, y, r) ->
            assertTrue("$state", x - r >= 0f && x + r <= 24f && y - r >= 0f && y + r <= 24f)
        }
    }
}
