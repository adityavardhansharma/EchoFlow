package com.echoflow.weave.core.motion

import com.echoflow.weave.core.eval.Formatter
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WDur
import com.echoflow.weave.core.eval.WFn
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.eval.truthy

/**
 * Compiles a Weave `Canvas` [WNode] into a pure, immutable [MotionScene] so DrawScope can render
 * and step physics/particles/Magic Move at 60–120fps without touching the Weave evaluator per frame.
 */
object MotionCompiler {

    private val ADVANCED_MARKS = setOf(
        "beat", "box", "arrow", "connect", "axes", "plot", "bracket", "pointer",
        "spotlight", "camera", "handle", "body", "springLink", "flow", "particles", "field",
    )

    /** True when a `Canvas` uses any advanced motion, beat, physics, handle, or storytelling feature. */
    fun isAdvanced(canvas: WNode): Boolean {
        if (canvas.args["playing"]?.truthy() == true) return true
        if (canvas.args["controls"]?.truthy() == true) return true
        if (canvas.args["physics"]?.truthy() == true) return true
        if (canvas.args["tilt"]?.truthy() == true) return true
        if (canvas.args["sound"]?.truthy() == true) return true
        if (canvas.args["interactiveCamera"]?.truthy() == true) return true
        fun hasAdv(nodes: List<WNode>): Boolean = nodes.any { n ->
            n.type in ADVANCED_MARKS ||
                (n.args["trail"] as? WNum)?.v?.let { it > 0.0 } == true ||
                (n.args["trim"] as? WNum)?.v?.let { it < 1.0 } == true ||
                (n.args["opacity"] as? WNum)?.v?.let { it < 1.0 } == true ||
                (n.args["scale"] as? WNum)?.v?.let { it != 1.0 } == true ||
                (n.type != "group" && (n.args["rotate"] as? WNum)?.v?.let { it != 0.0 } == true) ||
                hasAdv(n.children)
        }
        return hasAdv(canvas.children)
    }

    fun compile(
        canvas: WNode,
        formatter: Formatter = Formatter(),
        callFn: (WFn, List<WValue>) -> WValue? = { _, _ -> null },
    ): MotionScene {
        val viewNums = (canvas.args["view"] as? WList)?.items?.mapNotNull { (it as? WNum)?.v }
        val view = if (viewNums != null && viewNums.size >= 4) {
            ViewBox(viewNums[0], viewNums[1], viewNums[2].coerceAtLeast(1e-3), viewNums[3].coerceAtLeast(1e-3))
        } else ViewBox()

        val beats = ArrayList<MotionBeat>()
        val topMarks = ArrayList<MotionMark>()
        var topCamera: CameraTarget? = null

        for (child in canvas.children) {
            when (child.type) {
                "beat" -> {
                    val caption = str(child, "caption", formatter).orEmpty()
                    val durMs = ((child.args["dur"] as? WDur)?.ms ?: 1600L).coerceIn(200L, 20_000L)
                    val ease = word(child, "ease") ?: "spring"
                    val beatMarks = ArrayList<MotionMark>()
                    var beatCam: CameraTarget? = null
                    for (m in child.children) {
                        if (m.type == "camera") beatCam = parseCamera(m, formatter)
                        else compileMark(m, formatter, callFn)?.let { beatMarks += it }
                    }
                    beats += MotionBeat(beats.size, caption, durMs, ease, beatMarks, beatCam)
                }
                "camera" -> topCamera = parseCamera(child, formatter)
                else -> compileMark(child, formatter, callFn)?.let { topMarks += it }
            }
        }

        val hasBeats = beats.isNotEmpty()
        val tilt = canvas.args["tilt"]?.truthy() ?: false
        val sound = canvas.args["sound"]?.truthy() ?: false
        val physics = (canvas.args["physics"]?.truthy() ?: topMarks.any { it is BodyMark || it is SpringLinkMark }) || tilt
        return MotionScene(
            view = view,
            playing = canvas.args["playing"]?.truthy() ?: (hasBeats || tilt),
            controls = canvas.args["controls"]?.truthy() ?: hasBeats,
            captions = canvas.args["captions"]?.truthy() ?: true,
            physics = physics,
            gravity = num(canvas, "gravity") ?: if (tilt) 95.0 else 0.0,
            interactiveCamera = canvas.args["interactiveCamera"]?.truthy() ?: false,
            loop = canvas.args["loop"]?.truthy() ?: true,
            beats = beats,
            marks = topMarks,
            camera = topCamera,
            tilt = tilt,
            sound = sound,
        )
    }

    private fun compileMark(
        n: WNode,
        f: Formatter,
        callFn: (WFn, List<WValue>) -> WValue?,
    ): MotionMark? {
        val id = str(n, "id", f) ?: str(n, "key", f)
        val opacity = (num(n, "opacity") ?: 1.0).coerceIn(0.0, 1.0)
        val scale = (num(n, "scale") ?: 1.0).coerceAtLeast(0.01)
        val rotate = num(n, "rotate") ?: 0.0
        val trim = (num(n, "trim") ?: 1.0).coerceIn(0.0, 1.0)
        val strokeW = strokeWidth(n.args["width"])

        return when (n.type) {
            "circle" -> CircleMark(
                id = id,
                x = num(n, "x") ?: 0.0,
                y = num(n, "y") ?: 0.0,
                r = (num(n, "r") ?: 4.0).coerceAtLeast(0.1),
                fill = word(n, "fill") ?: if (word(n, "stroke") == null) "primary" else null,
                stroke = word(n, "stroke"),
                width = strokeW,
                trim = trim,
                trail = (num(n, "trail")?.toInt() ?: 0).coerceIn(0, 64),
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "rect" -> RectMark(
                id = id,
                x = num(n, "x") ?: 0.0,
                y = num(n, "y") ?: 0.0,
                w = (num(n, "w") ?: 10.0).coerceAtLeast(0.1),
                h = (num(n, "h") ?: 10.0).coerceAtLeast(0.1),
                radius = num(n, "radius") ?: 0.0,
                fill = word(n, "fill") ?: if (word(n, "stroke") == null) "primary" else null,
                stroke = word(n, "stroke"),
                width = strokeW,
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "box" -> BoxMark(
                id = id,
                x = num(n, "x") ?: 0.0,
                y = num(n, "y") ?: 0.0,
                w = (num(n, "w") ?: 18.0).coerceAtLeast(1.0),
                h = (num(n, "h") ?: 12.0).coerceAtLeast(1.0),
                label = str(n, "label", f),
                sublabel = str(n, "sublabel", f),
                tone = word(n, "tone") ?: "neutral",
                radius = num(n, "radius") ?: 3.0,
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "line" -> LineMark(
                id = id,
                x1 = num(n, "x1") ?: 0.0,
                y1 = num(n, "y1") ?: 0.0,
                x2 = num(n, "x2") ?: 0.0,
                y2 = num(n, "y2") ?: 0.0,
                stroke = word(n, "stroke") ?: "onSurface",
                width = strokeW,
                dashed = n.args["dashed"] == WBool.TRUE,
                cap = word(n, "cap") ?: "round",
                trim = trim,
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "arrow" -> ArrowMark(
                id = id,
                x1 = num(n, "x1") ?: 0.0,
                y1 = num(n, "y1") ?: 0.0,
                x2 = num(n, "x2") ?: 0.0,
                y2 = num(n, "y2") ?: 0.0,
                curve = num(n, "curve") ?: 0.0,
                stroke = word(n, "stroke") ?: "primary",
                width = strokeW,
                dashed = n.args["dashed"] == WBool.TRUE,
                trim = trim,
                label = str(n, "label", f),
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "connect" -> ConnectMark(
                id = id,
                from = str(n, "from", f).orEmpty(),
                to = str(n, "to", f).orEmpty(),
                curve = num(n, "curve") ?: 0.0,
                arrow = n.args["arrow"] != WBool.FALSE,
                flow = n.args["flow"] == WBool.TRUE,
                stroke = word(n, "stroke") ?: "primary",
                width = strokeW,
                dashed = n.args["dashed"] == WBool.TRUE,
                trim = trim,
                label = str(n, "label", f),
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "path" -> {
                val rawFill = word(n, "fill")
                val rawStroke = word(n, "stroke")
                val hasActiveTrim = trim < 0.999
                val resolvedFill = if (rawFill == null && rawStroke == null && !hasActiveTrim) "primary" else rawFill
                val resolvedStroke = rawStroke ?: if (rawFill == null && hasActiveTrim) "primary" else null
                PathMark(
                    id = id,
                    d = str(n, "d", f).orEmpty(),
                    fill = resolvedFill,
                    stroke = resolvedStroke,
                    width = strokeW,
                    trim = trim,
                    opacity = opacity,
                    scale = scale,
                    rotate = rotate,
                )
            }
            "poly" -> {
                val pts = (n.args["points"] as? WList)?.items?.mapNotNull { item ->
                    val pair = (item as? WList)?.items ?: return@mapNotNull null
                    val x = (pair.getOrNull(0) as? WNum)?.v ?: return@mapNotNull null
                    val y = (pair.getOrNull(1) as? WNum)?.v ?: return@mapNotNull null
                    Vec2(x, y)
                }.orEmpty()
                val closed = n.args["closed"] != WBool.FALSE
                val rawFill = word(n, "fill")
                val rawStroke = word(n, "stroke")
                PolyMark(
                    id = id,
                    points = pts,
                    fill = if (closed && rawFill == null && rawStroke == null) "primary" else rawFill,
                    stroke = rawStroke ?: if (!closed) "onSurface" else null,
                    width = strokeW,
                    closed = closed,
                    opacity = opacity,
                    scale = scale,
                    rotate = rotate,
                )
            }
            "label" -> LabelMark(
                id = id,
                x = num(n, "x") ?: 0.0,
                y = num(n, "y") ?: 0.0,
                content = str(n, "content", f).orEmpty(),
                style = word(n, "style") ?: "labelMedium",
                tone = word(n, "tone"),
                color = word(n, "color"),
                anchor = word(n, "anchor") ?: "middle",
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "icon" -> IconMark(
                id = id,
                x = num(n, "x") ?: 0.0,
                y = num(n, "y") ?: 0.0,
                name = str(n, "name", f) ?: word(n, "name") ?: "circle",
                size = word(n, "size") ?: "m",
                tone = word(n, "tone"),
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "image" -> ImageMark(
                id = id,
                x = num(n, "x") ?: 0.0,
                y = num(n, "y") ?: 0.0,
                w = (num(n, "w") ?: 20.0).coerceAtLeast(1.0),
                h = (num(n, "h") ?: 20.0).coerceAtLeast(1.0),
                src = str(n, "src", f).orEmpty(),
                opacity = opacity,
                scale = scale,
                rotate = rotate,
            )
            "axes" -> {
                val xr = numPair(n.args["x"]) ?: (10.0 to 90.0)
                val yr = numPair(n.args["y"]) ?: (10.0 to 50.0)
                val orig = numPair(n.args["origin"])?.let { Vec2(it.first, it.second) } ?: Vec2(xr.first, (yr.first + yr.second) * 0.5)
                AxesMark(
                    id = id,
                    xRange = xr,
                    yRange = yr,
                    origin = orig,
                    grid = n.args["grid"] != WBool.FALSE,
                    ticks = (num(n, "ticks")?.toInt() ?: 4).coerceIn(2, 12),
                    tone = word(n, "tone") ?: "muted",
                    xLabel = str(n, "xLabel", f),
                    yLabel = str(n, "yLabel", f),
                    opacity = opacity,
                )
            }
            "plot" -> {
                val fn = n.args["fn"] as? WFn ?: return null
                val dom = numPair(n.args["domain"]) ?: (0.0 to 100.0)
                val samples = (num(n, "samples")?.toInt() ?: 48).coerceIn(4, 240)
                val pts = ArrayList<Vec2>(samples + 1)
                for (i in 0..samples) {
                    val x = dom.first + (dom.second - dom.first) * i / samples
                    val y = (callFn(fn, listOf(WNum.of(x))) as? WNum)?.v
                    if (y != null && y.isFinite()) pts += Vec2(x, y)
                }
                PlotMark(
                    id = id,
                    points = pts,
                    stroke = word(n, "stroke") ?: "primary",
                    width = strokeW,
                    trim = trim,
                    fill = word(n, "fill"),
                    opacity = opacity,
                )
            }
            "bracket" -> BracketMark(
                id = id,
                from = str(n, "from", f).orEmpty(),
                to = str(n, "to", f).orEmpty(),
                label = str(n, "label", f),
                side = word(n, "side") ?: "bottom",
                tone = word(n, "tone") ?: "secondary",
                opacity = opacity,
            )
            "pointer" -> PointerMark(
                id = id,
                to = str(n, "to", f).orEmpty(),
                label = str(n, "label", f),
                side = word(n, "side") ?: "top",
                tone = word(n, "tone") ?: "primary",
                opacity = opacity,
            )
            "spotlight" -> SpotlightMark(
                id = id,
                target = str(n, "target", f).orEmpty(),
                pad = num(n, "pad") ?: 3.0,
                tone = word(n, "tone") ?: "primary",
                pulse = n.args["pulse"] != WBool.FALSE,
                opacity = opacity,
            )
            "handle" -> HandleMark(
                id = id ?: "handle",
                placeState = n.places["value"]?.state,
                x = num(n, "x") ?: 50.0,
                y = num(n, "y") ?: 30.0,
                constraint = word(n, "constraint") ?: "box",
                boundsList = (n.args["bounds"] as? WList)?.items?.mapNotNull { (it as? WNum)?.v }.orEmpty(),
                snap = num(n, "snap")?.takeIf { it > 0.0 },
                autoSpin = num(n, "autoSpin") ?: 0.0,
                r = (num(n, "r") ?: 4.0).coerceAtLeast(1.5),
                tone = word(n, "tone") ?: "primary",
                label = str(n, "label", f),
                haptic = n.args["haptic"] != WBool.FALSE,
                opacity = opacity,
            )
            "body" -> BodyMark(
                id = id ?: "body",
                x = num(n, "x") ?: 50.0,
                y = num(n, "y") ?: 20.0,
                r = (num(n, "r") ?: 5.0).coerceAtLeast(1.0),
                vx = num(n, "vx") ?: 0.0,
                vy = num(n, "vy") ?: 0.0,
                mass = (num(n, "mass") ?: 1.0).coerceAtLeast(0.05),
                bounce = (num(n, "bounce") ?: 0.82).coerceIn(0.0, 1.0),
                fixed = n.args["fixed"] == WBool.TRUE,
                fill = word(n, "fill") ?: "primary",
                label = str(n, "label", f),
                trail = (num(n, "trail")?.toInt() ?: 0).coerceIn(0, 64),
                opacity = opacity,
            )
            "springLink" -> SpringLinkMark(
                id = id,
                from = str(n, "from", f).orEmpty(),
                to = str(n, "to", f).orEmpty(),
                rest = (num(n, "rest") ?: 20.0).coerceAtLeast(1.0),
                stiffness = (num(n, "stiffness") ?: 120.0).coerceAtLeast(1.0),
                damping = (num(n, "damping") ?: 8.0).coerceAtLeast(0.0),
                stroke = word(n, "stroke") ?: "secondary",
                width = strokeW,
                opacity = opacity,
            )
            "flow" -> FlowMark(
                id = id,
                from = str(n, "from", f),
                to = str(n, "to", f),
                path = str(n, "path", f),
                count = (num(n, "count")?.toInt() ?: 4).coerceIn(1, 24),
                speed = (num(n, "speed") ?: 0.6).coerceIn(0.05, 5.0),
                r = (num(n, "r") ?: 1.6).coerceAtLeast(0.5),
                tone = word(n, "tone") ?: "primary",
                opacity = opacity,
            )
            "particles" -> ParticlesMark(
                id = id,
                x = num(n, "x") ?: 50.0,
                y = num(n, "y") ?: 30.0,
                rate = (num(n, "rate") ?: 16.0).coerceIn(1.0, 80.0),
                spreadDeg = (num(n, "spread") ?: 360.0).coerceIn(0.0, 360.0),
                speed = (num(n, "speed") ?: 18.0).coerceIn(0.0, 200.0),
                gravity = num(n, "gravity") ?: 20.0,
                life = (num(n, "life") ?: 1.2).coerceIn(0.1, 10.0),
                tone = word(n, "tone") ?: "primary",
                r = (num(n, "r") ?: 1.5).coerceAtLeast(0.4),
                opacity = opacity,
            )
            "field" -> FieldMark(
                id = id,
                x = num(n, "x") ?: 50.0,
                y = num(n, "y") ?: 30.0,
                mode = word(n, "mode") ?: "swirl",
                strength = num(n, "strength") ?: 40.0,
                radius = (num(n, "radius") ?: 35.0).coerceAtLeast(2.0),
                touch = n.args["touch"] != WBool.FALSE,
                opacity = opacity,
            )
            "group" -> {
                val tr = numPair(n.args["translate"]) ?: (0.0 to 0.0)
                val or = numPair(n.args["origin"]) ?: (0.0 to 0.0)
                GroupMark(
                    id = id,
                    tx = tr.first,
                    ty = tr.second,
                    ox = or.first,
                    oy = or.second,
                    rotate = rotate,
                    scale = scale,
                    opacity = opacity,
                    children = n.children.mapNotNull { compileMark(it, f, callFn) },
                )
            }
            else -> null
        }
    }

    private fun parseCamera(n: WNode, f: Formatter): CameraTarget {
        val focus = (n.args["focus"] as? WList)?.items?.mapNotNull {
            when (it) {
                is WStr -> it.v
                is WSym -> it.name
                else -> f.auto(it).takeIf { s -> s.isNotBlank() }
            }
        }.orEmpty()
        val center = numPair(n.args["center"])?.let { Vec2(it.first, it.second) }
        val zoom = (num(n, "zoom") ?: 1.0).coerceIn(0.5, 4.0)
        val pad = (num(n, "pad") ?: 8.0).coerceIn(0.0, 40.0)
        return CameraTarget(focus, center, zoom, pad)
    }

    private fun num(n: WNode, k: String): Double? = (n.args[k] as? WNum)?.v
    private fun word(n: WNode, k: String): String? = when (val v = n.args[k]) {
        is WSym -> v.name
        is WStr -> v.v
        else -> null
    }
    private fun str(n: WNode, k: String, f: Formatter): String? = when (val v = n.args[k]) {
        null, com.echoflow.weave.core.eval.WNull -> null
        is WStr -> v.v
        is WSym -> v.name
        else -> f.auto(v)
    }
    private fun numPair(v: WValue?): Pair<Double, Double>? {
        val items = (v as? WList)?.items ?: return null
        val a = (items.getOrNull(0) as? WNum)?.v ?: return null
        val b = (items.getOrNull(1) as? WNum)?.v ?: return null
        return a to b
    }
    private fun strokeWidth(v: WValue?): Double = when (v) {
        is WNum -> v.v.coerceIn(0.2, 12.0)
        is WSym -> when (v.name) { "s" -> 1.0; "l" -> 3.0; else -> 2.0 }
        is WStr -> when (v.v) { "s" -> 1.0; "l" -> 3.0; else -> 2.0 }
        else -> 2.0
    }
}
