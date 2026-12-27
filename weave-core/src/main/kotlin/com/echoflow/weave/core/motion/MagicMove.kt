package com.echoflow.weave.core.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Evaluated snapshot of a [MotionScene] at a specific timeline timestamp. */
data class MagicMoveFrame(
    val beatIndex: Int,
    val beatCount: Int,
    val beatProgress: Double,
    val totalProgress: Double,
    val caption: String,
    val marks: List<MotionMark>,
    val camera: CameraTarget?,
    val boundsById: Map<String, Bounds>,
)

/**
 * Evaluates declarative `beat(...)` storyboards with Framer Motion / Keynote-style
 * **Magic Move** `id:`-matched morphing, enter/exit choreographies, and reduced-motion snapping.
 */
object MagicMove {

    /** Returns the start timestamp in milliseconds of [beatIndex]. */
    fun beatStartMs(scene: MotionScene, beatIndex: Int): Long {
        if (scene.beats.isEmpty()) return 0L
        val clamped = beatIndex.coerceIn(0, scene.beats.lastIndex)
        var acc = 0L
        for (i in 0 until clamped) acc += scene.beats[i].durationMs
        return acc
    }

    /** Evaluates [scene] at [timeMs], returning interpolated marks, active caption, and camera target. */
    fun evaluate(
        scene: MotionScene,
        timeMs: Long,
        reducedMotion: Boolean = false,
    ): MagicMoveFrame {
        if (scene.beats.isEmpty()) {
            val bounds = MotionScene.indexBounds(scene.marks)
            return MagicMoveFrame(
                beatIndex = 0,
                beatCount = 0,
                beatProgress = 0.0,
                totalProgress = 0.0,
                caption = "",
                marks = scene.marks,
                camera = scene.camera,
                boundsById = bounds,
            )
        }

        val total = scene.totalDurationMs.coerceAtLeast(1L)
        val clampedTime = when {
            timeMs < 0L -> 0L
            scene.loop -> timeMs % total
            else -> timeMs.coerceAtMost(total)
        }

        // Locate active beat
        var acc = 0L
        var activeIdx = scene.beats.lastIndex
        var localMs = 0L
        for (i in scene.beats.indices) {
            val dur = scene.beats[i].durationMs.coerceAtLeast(1L)
            if (clampedTime < acc + dur || i == scene.beats.lastIndex) {
                activeIdx = i
                localMs = (clampedTime - acc).coerceIn(0L, dur)
                break
            }
            acc += dur
        }

        val curr = scene.beats[activeIdx]
        val beatDur = curr.durationMs.coerceAtLeast(1L)
        val beatProg = (localMs.toDouble() / beatDur.toDouble()).coerceIn(0.0, 1.0)
        val totalProg = (clampedTime.toDouble() / total.toDouble()).coerceIn(0.0, 1.0)

        val transitionMs = (beatDur * 0.45).toLong().coerceIn(180L, 620L)
        val rawT = if (reducedMotion) 1.0 else (localMs.toDouble() / transitionMs.toDouble()).coerceIn(0.0, 1.0)

        val beatMarks = if (activeIdx == 0 || rawT >= 0.999) {
            if (activeIdx == 0 && !reducedMotion && rawT < 0.999) {
                // Gentle opening reveal on beat 0
                val e = curve(curr.ease, rawT)
                curr.marks.map { enterMark(it, rawT, e) }
            } else {
                curr.marks
            }
        } else {
            val prev = scene.beats[activeIdx - 1]
            morphMarks(prev.marks, curr.marks, rawT, curr.ease)
        }

        val combined = if (scene.marks.isEmpty()) beatMarks else scene.marks + beatMarks
        return MagicMoveFrame(
            beatIndex = activeIdx,
            beatCount = scene.beats.size,
            beatProgress = beatProg,
            totalProgress = totalProg,
            caption = curr.caption,
            marks = combined,
            camera = curr.camera ?: scene.camera,
            boundsById = MotionScene.indexBounds(combined),
        )
    }

    /** Expressive easing & spring curves shared across Magic Move and procedural motion. */
    fun curve(name: String, rawT: Double): Double {
        val t = rawT.coerceIn(0.0, 1.0)
        return when (name) {
            "linear" -> t
            "in", "easeIn" -> t * t * t
            "out", "easeOut" -> 1.0 - (1.0 - t).pow(3.0)
            "inOut", "easeInOut" -> if (t < 0.5) 4.0 * t * t * t else 1.0 - (-2.0 * t + 2.0).pow(3.0) / 2.0
            "bounce" -> bounceOut(t)
            "elastic" -> elasticOut(t)
            "spring" -> expressiveSpring(t)
            else -> expressiveSpring(t)
        }
    }

    private fun expressiveSpring(t: Double): Double {
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0
        // Lightly underdamped M3-expressive style analytical spring (settling smoothly by t=1)
        val omega = 7.2
        val zeta = 0.76
        val wd = omega * kotlin.math.sqrt(1.0 - zeta * zeta)
        val raw = 1.0 - exp(-zeta * omega * t) * (cos(wd * t) + (zeta * omega / wd) * sin(wd * t))
        // Blend cleanly to exact 1.0 near the end so no residual jump occurs
        val endBlend = ((t - 0.85) / 0.15).coerceIn(0.0, 1.0)
        return raw * (1.0 - endBlend) + endBlend
    }

    private fun elasticOut(t: Double): Double {
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0
        val c4 = (2.0 * PI) / 3.0
        return 2.0.pow(-10.0 * t) * sin((t * 10.0 - 0.75) * c4) + 1.0
    }

    private fun bounceOut(t: Double): Double {
        val n1 = 7.5625
        val d1 = 2.75
        return when {
            t < 1.0 / d1 -> n1 * t * t
            t < 2.0 / d1 -> { val u = t - 1.5 / d1; n1 * u * u + 0.75 }
            t < 2.5 / d1 -> { val u = t - 2.25 / d1; n1 * u * u + 0.9375 }
            else -> { val u = t - 2.625 / d1; n1 * u * u + 0.984375 }
        }
    }

    private fun morphMarks(
        prev: List<MotionMark>,
        curr: List<MotionMark>,
        rawT: Double,
        easeName: String,
    ): List<MotionMark> {
        val prevById = HashMap<String, MotionMark>()
        for (m in prev) if (m.id != null) prevById[m.id!!] = m
        val currIds = curr.mapNotNull { it.id }.toHashSet()

        val e = curve(easeName, rawT)
        val fadeT = curve("out", rawT)
        val out = ArrayList<MotionMark>(prev.size + curr.size)

        // Exiting marks fade out first (behind incoming marks)
        if (rawT < 0.65) {
            val exitAlpha = (1.0 - rawT / 0.65).coerceIn(0.0, 1.0)
            for (m in prev) {
                if (m.id == null || m.id !in currIds) {
                    out += scaleAndFade(m, exitAlpha, 0.92 + 0.08 * exitAlpha)
                }
            }
        }

        // Morphing + entering marks
        for (m in curr) {
            val p = m.id?.let { prevById[it] }
            if (p != null) {
                out += interpolatePair(p, m, e, fadeT)
            } else {
                out += enterMark(m, fadeT, e)
            }
        }
        return out
    }

    private fun interpolatePair(a: MotionMark, b: MotionMark, e: Double, clampT: Double): MotionMark = when {
        a is BoxMark && b is BoxMark -> b.copy(
            x = lerp(a.x, b.x, e),
            y = lerp(a.y, b.y, e),
            w = lerp(a.w, b.w, e).coerceAtLeast(1.0),
            h = lerp(a.h, b.h, e).coerceAtLeast(1.0),
            radius = lerp(a.radius, b.radius, e).coerceAtLeast(0.0),
            tone = if (clampT < 0.5) a.tone else b.tone,
            label = if (clampT < 0.5 && a.label != null) a.label else b.label,
            sublabel = if (clampT < 0.5 && a.sublabel != null) a.sublabel else b.sublabel,
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            rotate = lerp(a.rotate, b.rotate, e),
        )
        a is CircleMark && b is CircleMark -> b.copy(
            x = lerp(a.x, b.x, e),
            y = lerp(a.y, b.y, e),
            r = lerp(a.r, b.r, e).coerceAtLeast(0.1),
            trim = lerp(a.trim, b.trim, clampT).coerceIn(0.0, 1.0),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            rotate = lerp(a.rotate, b.rotate, e),
        )
        a is RectMark && b is RectMark -> b.copy(
            x = lerp(a.x, b.x, e),
            y = lerp(a.y, b.y, e),
            w = lerp(a.w, b.w, e).coerceAtLeast(0.1),
            h = lerp(a.h, b.h, e).coerceAtLeast(0.1),
            radius = lerp(a.radius, b.radius, e).coerceAtLeast(0.0),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            rotate = lerp(a.rotate, b.rotate, e),
        )
        a is LabelMark && b is LabelMark -> b.copy(
            x = lerp(a.x, b.x, e),
            y = lerp(a.y, b.y, e),
            content = if (clampT < 0.5) a.content else b.content,
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            rotate = lerp(a.rotate, b.rotate, e),
        )
        a is LineMark && b is LineMark -> b.copy(
            x1 = lerp(a.x1, b.x1, e),
            y1 = lerp(a.y1, b.y1, e),
            x2 = lerp(a.x2, b.x2, e),
            y2 = lerp(a.y2, b.y2, e),
            trim = lerp(a.trim, b.trim, clampT).coerceIn(0.0, 1.0),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
        )
        a is ArrowMark && b is ArrowMark -> b.copy(
            x1 = lerp(a.x1, b.x1, e),
            y1 = lerp(a.y1, b.y1, e),
            x2 = lerp(a.x2, b.x2, e),
            y2 = lerp(a.y2, b.y2, e),
            curve = lerp(a.curve, b.curve, e),
            trim = lerp(a.trim, b.trim, clampT).coerceIn(0.0, 1.0),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
        )
        a is ConnectMark && b is ConnectMark -> b.copy(
            curve = lerp(a.curve, b.curve, e),
            trim = lerp(a.trim, b.trim, clampT).coerceIn(0.0, 1.0),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
        )
        a is PlotMark && b is PlotMark -> {
            val pts = if (a.points.size == b.points.size) {
                a.points.indices.map { idx -> a.points[idx].lerp(b.points[idx], e) }
            } else b.points
            b.copy(
                points = pts,
                trim = lerp(a.trim, b.trim, clampT).coerceIn(0.0, 1.0),
                opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            )
        }
        a is PolyMark && b is PolyMark -> {
            val pts = if (a.points.size == b.points.size) {
                a.points.indices.map { idx -> a.points[idx].lerp(b.points[idx], e) }
            } else b.points
            b.copy(
                points = pts,
                opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
                scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
                rotate = lerp(a.rotate, b.rotate, e),
            )
        }
        a is IconMark && b is IconMark -> b.copy(
            x = lerp(a.x, b.x, e),
            y = lerp(a.y, b.y, e),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            rotate = lerp(a.rotate, b.rotate, e),
        )
        a is ImageMark && b is ImageMark -> b.copy(
            x = lerp(a.x, b.x, e),
            y = lerp(a.y, b.y, e),
            w = lerp(a.w, b.w, e).coerceAtLeast(0.5),
            h = lerp(a.h, b.h, e).coerceAtLeast(0.5),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            rotate = lerp(a.rotate, b.rotate, e),
        )
        a is GroupMark && b is GroupMark -> b.copy(
            tx = lerp(a.tx, b.tx, e),
            ty = lerp(a.ty, b.ty, e),
            rotate = lerp(a.rotate, b.rotate, e),
            scale = lerp(a.scale, b.scale, e).coerceAtLeast(0.01),
            opacity = lerp(a.opacity, b.opacity, clampT).coerceIn(0.0, 1.0),
            children = morphMarks(a.children, b.children, clampT, "linear"),
        )
        else -> scaleAndFade(b, clampT, 0.92 + 0.08 * clampT)
    }

    private fun enterMark(m: MotionMark, fadeT: Double, springE: Double): MotionMark {
        val alpha = fadeT.coerceIn(0.0, 1.0)
        val pop = (0.86 + 0.14 * springE).coerceAtLeast(0.5)
        return when (m) {
            is LineMark -> m.copy(trim = m.trim * alpha, opacity = m.opacity * alpha)
            is ArrowMark -> m.copy(trim = m.trim * alpha, opacity = m.opacity * alpha)
            is ConnectMark -> m.copy(trim = m.trim * alpha, opacity = m.opacity * alpha)
            is PlotMark -> m.copy(trim = m.trim * alpha, opacity = m.opacity * alpha)
            is PathMark -> m.copy(trim = m.trim * alpha, opacity = m.opacity * alpha)
            else -> scaleAndFade(m, alpha, pop)
        }
    }

    private fun scaleAndFade(m: MotionMark, alphaFactor: Double, scaleFactor: Double): MotionMark {
        val a = alphaFactor.coerceIn(0.0, 1.0)
        val s = scaleFactor.coerceAtLeast(0.01)
        return when (m) {
            is CircleMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is RectMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is BoxMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is LineMark -> m.copy(opacity = m.opacity * a)
            is ArrowMark -> m.copy(opacity = m.opacity * a)
            is ConnectMark -> m.copy(opacity = m.opacity * a)
            is PathMark -> m.copy(opacity = m.opacity * a)
            is PolyMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is LabelMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is IconMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is ImageMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is AxesMark -> m.copy(opacity = m.opacity * a)
            is PlotMark -> m.copy(opacity = m.opacity * a)
            is BracketMark -> m.copy(opacity = m.opacity * a)
            is PointerMark -> m.copy(opacity = m.opacity * a)
            is SpotlightMark -> m.copy(opacity = m.opacity * a)
            is HandleMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is BodyMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
            is SpringLinkMark -> m.copy(opacity = m.opacity * a)
            is FlowMark -> m.copy(opacity = m.opacity * a)
            is ParticlesMark -> m.copy(opacity = m.opacity * a)
            is FieldMark -> m.copy(opacity = m.opacity * a)
            is GroupMark -> m.copy(opacity = m.opacity * a, scale = m.scale * s)
        }
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
}
