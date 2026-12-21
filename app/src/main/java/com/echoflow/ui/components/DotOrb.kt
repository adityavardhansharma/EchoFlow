package com.echoflow.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.echoflow.ui.theme.rememberReducedMotion
import kotlin.math.cos
import kotlin.math.sin

/** The orb beside a live step in the reply. */
internal val DotOrbSize = 60.dp

/** How many tones the top-to-bottom primary → tertiary shading is split into. */
private const val TONES = 12

/**
 * EchoFlow at work: one field of dots that rearranges itself as [state] changes, over a soft mesh
 * of the theme's primary and tertiary. Only live work gets an orb, and only one per step on
 * screen; finished steps leave a [DotMark].
 *
 * Purely decorative, so the text beside it must say what is happening. With animations turned off
 * each state is drawn as a still arrangement.
 */
@Composable
fun DotOrb(state: DotState, modifier: Modifier = Modifier, size: Dp = DotOrbSize) {
    val cs = MaterialTheme.colorScheme
    val primary = cs.primary
    val tertiary = cs.tertiary
    val meshAlpha = if (cs.surface.luminance() < 0.5f) 0.55f else 0.38f
    val reducedMotion = rememberReducedMotion()
    val current by rememberUpdatedState(state)
    val field = remember { DotField() }
    // Read only while drawing: a frame redraws the orb without recomposing the reply around it.
    var frame by remember { mutableLongStateOf(0L) }

    if (reducedMotion) {
        LaunchedEffect(state) {
            field.snap(state, STILL_TIME)
            frame++
        }
    } else {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) {
                withInfiniteAnimationFrameNanos { now ->
                    val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                    last = now
                    field.step(current, seconds(now), dt)
                    frame = now
                }
            }
        }
    }

    Spacer(
        modifier.size(size).drawWithCache {
            val half = this.size.minDimension / 2f
            val tones = Array(TONES) { lerp(primary, tertiary, it / (TONES - 1f)) }
            fun blob(color: Color) = Brush.radialGradient(
                0f to color,
                0.5f to color.copy(alpha = 0.4f),
                1f to color.copy(alpha = 0f),
                center = Offset.Zero,
                radius = half * MESH_RADIUS,
            )
            val primaryBlob = blob(primary)
            val tertiaryBlob = blob(tertiary)
            onDrawBehind {
                val t = if (reducedMotion) STILL_TIME else seconds(frame)
                // Read even when still, so the snap above triggers this draw.
                val glow = if (frame >= 0L) field.glow * meshAlpha else 0f
                meshBlob(primaryBlob, half, t, 0f, glow)
                meshBlob(tertiaryBlob, half, t, 2.1f, glow)
                meshBlob(primaryBlob, half, t, 4.2f, glow * 0.7f)
                for (i in 0 until field.count) {
                    val a = field.alpha[i].coerceIn(0f, 1f)
                    if (a <= 0.01f) continue
                    val tone = ((0.5f + field.y[i] * 0.7f) * (TONES - 1)).toInt().coerceIn(0, TONES - 1)
                    drawCircle(
                        color = tones[tone],
                        radius = field.radius[i].coerceAtLeast(0f) * half,
                        center = Offset(half + field.x[i] * half * 0.92f, half + field.y[i] * half * 0.92f),
                        alpha = a,
                    )
                }
            }
        },
    )
}

private const val STILL_TIME = 2f
private const val MESH_RADIUS = 0.72f

/** Seconds on a clock that wraps every 1000s, keeping float precision after long uptimes. */
private fun seconds(nanos: Long): Float = (nanos % 1_000_000_000_000L) / 1e9f

private fun DrawScope.meshBlob(brush: Brush, half: Float, t: Float, phase: Float, alpha: Float) {
    // The drift plus the radius stays inside the orb's box, so the glow never shows a cut edge.
    translate(
        half + cos(t * 0.5f + phase) * half * 0.26f,
        half + sin(t * 0.63f + phase * 1.3f) * half * 0.26f,
    ) {
        drawCircle(brush, radius = half * MESH_RADIUS, center = Offset.Zero, alpha = alpha.coerceIn(0f, 1f))
    }
}

/** A [DotState] frozen into a few dots: the mark a finished step leaves behind. */
@Composable
fun DotMark(
    state: DotState,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val dots = remember(state) { markDots(state) }
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        for (i in dots.indices step 3) {
            drawCircle(color, dots[i + 2] * unit, Offset(dots[i] * unit, dots[i + 1] * unit))
        }
    }
}

/** Packed x, y, radius on a 24 by 24 grid. */
internal fun markDots(state: DotState): FloatArray {
    val out = ArrayList<Float>()
    fun dot(x: Float, y: Float, r: Float) {
        out += x
        out += y
        out += r
    }
    fun circle(n: Int, distance: Float, r: Float, turn: Float = 0f) = repeat(n) {
        val a = turn + it * 2f * Math.PI.toFloat() / n
        dot(12f + distance * cos(a), 12f + distance * sin(a), r)
    }
    when (state) {
        DotState.Wait -> dot(12f, 12f, 3f)
        DotState.Think -> {
            dot(12f, 12f, 2.8f)
            circle(6, 7f, 1.9f)
        }
        DotState.Search -> {
            dot(12f, 12f, 2.6f)
            circle(8, 8.6f, 1.4f)
        }
        DotState.Tool -> repeat(9) {
            dot(5.5f + it % 3 * 6.5f, 5.5f + it / 3 * 6.5f, if (it == 1 || it == 3 || it == 8) 1.4f else 2.3f)
        }
        DotState.Delegate -> circle(3, 7f, 3.2f, turn = -Math.PI.toFloat() / 2f)
        DotState.Recall -> repeat(7) {
            val a = it * 0.95f
            val d = 9f - it * 1.5f
            dot(12f + d * cos(a), 12f + d * sin(a), 1.2f + it * 0.24f)
        }
        DotState.Write -> repeat(5) {
            dot(3.2f + it * 4.4f, 12f + sin(it * 1.57f) * 3.6f, 1.8f)
        }
    }
    return out.toFloatArray()
}
