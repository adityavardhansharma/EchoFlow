package com.echoflow.kine.runtime

import com.echoflow.kine.core.BeatGrid
import com.echoflow.kine.core.ColorTrack
import com.echoflow.kine.core.KineColor
import com.echoflow.kine.core.KineContour
import com.echoflow.kine.core.KineEase
import com.echoflow.kine.core.KineRoute
import com.echoflow.kine.core.KineShapes
import com.echoflow.kine.core.KineSpring
import com.echoflow.kine.core.MorphTrack
import com.echoflow.kine.core.ScalarTrack
import com.echoflow.kine.core.SegmentCurve
import com.echoflow.kine.core.Vec2
import com.echoflow.kine.lang.ActorItem
import com.echoflow.kine.lang.ChoreoItem
import com.echoflow.kine.lang.ChoreoStmt
import com.echoflow.kine.lang.CurveExpr
import com.echoflow.kine.lang.Expr
import com.echoflow.kine.lang.KineDiagnostic
import com.echoflow.kine.lang.KineDocument
import com.echoflow.kine.lang.KineParser
import com.echoflow.kine.lang.PropEntry
import com.echoflow.kine.lang.TimeExpr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Compiles KINE source code (or parsed [KineDocument]) into an immutable, zero-allocation-per-frame
 * [KineProgram], resolving BeatGrid timings, `for` unrolling, `stagger` globs, `sequence` cursors,
 * palettes, live `FilmParams` overrides, spatial routes, and Motion Quality Lint checks.
 */
object KineCompiler {

    fun compile(
        source: String,
        paramOverrides: Map<String, ParamValue> = emptyMap(),
    ): KineProgram {
        val (doc, parseDiags) = KineParser.parse(source)
        return compileDocument(doc, source, parseDiags, paramOverrides)
    }

    fun compileDocument(
        doc: KineDocument,
        source: String = "",
        initialDiagnostics: List<KineDiagnostic> = emptyList(),
        paramOverrides: Map<String, ParamValue> = emptyMap(),
    ): KineProgram {
        val diags = initialDiagnostics.toMutableList()
        val grid = BeatGrid(bpm = doc.stage.bpm, fps = doc.stage.fps)

        // 1. Resolve params
        val env = HashMap<String, Any>()
        val paramDefs = ArrayList<KineParamDef>(doc.params.size)
        for (p in doc.params) {
            val defaultVal = evalParamValue(p.defaultValue, env)
            val resolved = paramOverrides[p.name] ?: defaultVal
            paramDefs += KineParamDef(p.name, p.label, defaultVal, p.min, p.max)
            env[p.name] = when (resolved) {
                is ParamValue.Number -> resolved.value
                is ParamValue.Color -> resolved.color
                is ParamValue.Text -> resolved.text
            }
        }

        // 2. Resolve palette entries
        for ((k, expr) in doc.palette) {
            env[k] = evalAny(expr, env)
        }

        val stageDur = resolveTime(doc.stage.duration, grid, env).coerceIn(0.5, 120.0)
        val stageBg = resolveColor(doc.stage.bg, env, KineColor.INK_GROUND)
        val stageCfg = KineStageConfig(
            width = doc.stage.width.coerceIn(180.0, 3840.0),
            height = doc.stage.height.coerceIn(180.0, 3840.0),
            grid = grid,
            durationSec = stageDur,
            background = stageBg,
            loop = doc.stage.loop,
            grain = doc.stage.grain.coerceIn(0.0, 0.25),
            vignette = doc.stage.vignette.coerceIn(0.0, 1.0),
            shutterDeg = doc.stage.shutterDeg.coerceIn(0.0, 360.0),
            contrast = doc.stage.contrast.coerceIn(0.5, 2.0),
            saturation = doc.stage.saturation.coerceIn(0.0, 2.0),
            letterbox = doc.stage.letterbox.coerceIn(0.0, 0.2),
        )

        // 3. Compile named spatial routes
        val routes = LinkedHashMap<String, KineRoute>()
        for (r in doc.routes) {
            val pts = r.points.map { (ex, ey) -> Vec2(evalNum(ex, env, 0.0), evalNum(ey, env, 0.0)) }
            routes[r.name] = KineRoute.build(r.name, pts, smooth = r.smooth, closed = r.closed)
        }

        // 4. Unroll actors & `for` loops into mutable builders with strict total work budgets
        val builders = LinkedHashMap<String, ActorBuilder>()
        val order = ArrayList<String>()
        var zCounter = 0
        var budgetWarned = false

        fun warnBudget(reason: String, span: com.echoflow.kine.lang.SourceSpan?) {
            if (!budgetWarned) {
                budgetWarned = true
                diags += KineDiagnostic(KineDiagnostic.Severity.WARNING, "budget_exceeded", reason, span)
            }
        }

        fun visitActorItems(items: List<ActorItem>, parentId: String?, scope: Map<String, Any>, depth: Int) {
            if (depth > MAX_NESTING_DEPTH) {
                warnBudget("Actor nesting exceeded limit ($MAX_NESTING_DEPTH)", null)
                return
            }
            for (item in items) {
                if (order.size >= MAX_ACTORS) {
                    warnBudget("Actor count exceeded limit ($MAX_ACTORS)", null)
                    return
                }
                when (item) {
                    is ActorItem.ForLoop -> {
                        val s = evalNum(item.start, scope, 0.0).toInt()
                        val rawE = evalNum(item.end, scope, 0.0).toInt()
                        val e = rawE.coerceAtMost(s + MAX_LOOP_ITERATIONS)
                        if (rawE > e) warnBudget("Actor loop clamped to $MAX_LOOP_ITERATIONS iterations", item.span)
                        for (idx in s..e) {
                            if (order.size >= MAX_ACTORS) {
                                warnBudget("Actor count exceeded limit ($MAX_ACTORS)", item.span)
                                return
                            }
                            val childScope = HashMap(scope)
                            childScope[item.varName] = idx.toDouble()
                            visitActorItems(item.body, parentId, childScope, depth + 1)
                        }
                    }
                    is ActorItem.ActorDecl -> {
                        val id = evalString(item.idExpr, scope)
                        val kind = ActorKind.parse(item.kind)
                        val builder = ActorBuilder(id, kind, parentId, zCounter++, stageCfg)
                        applyActorProps(builder, item.props, scope)
                        builders[id] = builder
                        order += id
                        if (item.children.isNotEmpty()) {
                            visitActorItems(item.children, id, scope, depth + 1)
                        }
                    }
                }
            }
        }
        visitActorItems(doc.actors, null, env, depth = 0)

        // 5. Compile choreography timeline, camera rig, foley cues & ink pulses
        val camXMoves = ArrayList<ScalarTrack.RawMove>()
        val camYMoves = ArrayList<ScalarTrack.RawMove>()
        val camZoomMoves = ArrayList<ScalarTrack.RawMove>()
        val camRollMoves = ArrayList<ScalarTrack.RawMove>()
        val camShakes = ArrayList<CameraShakeCue>()
        val foleyCues = ArrayList<FoleyCue>()
        val inkPulses = ArrayList<InkPulseCue>()
        val lintEvents = ArrayList<KineLinter.RecordedEvent>()
        var stmtBudgetCount = 0

        fun matchActors(selectorPattern: String): List<ActorBuilder> {
            if (!selectorPattern.contains('*')) {
                val direct = builders[selectorPattern]
                return if (direct != null) listOf(direct) else emptyList()
            }
            val pattern = selectorPattern.split('*').joinToString(".*") { Regex.escape(it) }
            val regex = Regex("^$pattern$")
            return order.mapNotNull { id -> if (regex.matches(id)) builders[id] else null }
        }

        /** Executes [stmt] at [atSec] and always returns its effective span duration in seconds. */
        fun applyStmt(stmt: ChoreoStmt, atSec: Double, scope: Map<String, Any>, isSequence: Boolean, depth: Int = 0): Double {
            if (depth > MAX_NESTING_DEPTH) {
                warnBudget("Choreography nesting exceeded limit ($MAX_NESTING_DEPTH)", null)
                return 0.0
            }
            if (++stmtBudgetCount > MAX_CHOREO_STMTS) {
                warnBudget("Choreography statement budget exceeded ($MAX_CHOREO_STMTS)", null)
                return 0.0
            }
            var spanOut = 0.0
            when (stmt) {
                is ChoreoStmt.Wait -> {
                    spanOut = resolveTime(stmt.duration, grid, scope).coerceAtLeast(0.0)
                }
                is ChoreoStmt.Foley -> {
                    foleyCues += FoleyCue(
                        timeSec = atSec,
                        sound = stmt.sound,
                        gain = evalNum(stmt.gain, scope, 0.75).coerceIn(0.0, 1.5),
                        pitch = evalNum(stmt.pitch, scope, 1.0).coerceIn(0.25, 4.0),
                    )
                }
                is ChoreoStmt.Pulse -> {
                    val sel = evalString(stmt.actorSelector, scope)
                    val targets = matchActors(sel)
                    val px = evalNum(stmt.x, scope, stageCfg.width * 0.5)
                    val py = evalNum(stmt.y, scope, stageCfg.height * 0.5)
                    val str = evalNum(stmt.strength, scope, 1.0)
                    for (b in targets) {
                        inkPulses += InkPulseCue(b.id, atSec, px, py, str)
                    }
                    if (targets.isEmpty()) {
                        diags += KineDiagnostic(KineDiagnostic.Severity.WARNING, "unknown_actor", "Unknown actor '$sel' in pulse()", stmt.span)
                    }
                }
                is ChoreoStmt.CameraAction -> {
                    val dur = stmt.duration?.let { resolveTime(it, grid, scope) }
                    val curve = resolveCurve(stmt.curve, dur, defaultCurve = SegmentCurve.Spring(KineSpring.CAMERA), diags = diags, span = stmt.span)
                    val spanDur = segmentDuration(curve)
                    when (stmt.action) {
                        "shake" -> {
                            val intensity = stmt.intensity?.let { evalNum(it, scope, 8.0) } ?: 8.0
                            val d = (dur ?: 0.25).coerceAtLeast(0.0)
                            camShakes += CameraShakeCue(atSec, d, intensity, (atSec * 1000).toInt() xor 0x5A17)
                            spanOut = d
                        }
                        "reset" -> {
                            camXMoves += ScalarTrack.RawMove(atSec, stageCfg.width * 0.5, false, curve)
                            camYMoves += ScalarTrack.RawMove(atSec, stageCfg.height * 0.5, false, curve)
                            camZoomMoves += ScalarTrack.RawMove(atSec, 1.0, false, curve)
                            camRollMoves += ScalarTrack.RawMove(atSec, 0.0, false, curve)
                            lintEvents += KineLinter.RecordedEvent("camera", ActorKind.GROUP, "camera", atSec, spanDur, curve)
                            spanOut = spanDur
                        }
                        else -> {
                            stmt.x?.let { camXMoves += ScalarTrack.RawMove(atSec, evalNum(it, scope, stageCfg.width * 0.5), false, curve) }
                            stmt.y?.let { camYMoves += ScalarTrack.RawMove(atSec, evalNum(it, scope, stageCfg.height * 0.5), false, curve) }
                            stmt.zoom?.let { camZoomMoves += ScalarTrack.RawMove(atSec, evalNum(it, scope, 1.0).coerceIn(0.25, 5.0), false, curve) }
                            stmt.roll?.let { camRollMoves += ScalarTrack.RawMove(atSec, evalNum(it, scope, 0.0), false, curve) }
                            lintEvents += KineLinter.RecordedEvent("camera", ActorKind.GROUP, "camera", atSec, spanDur, curve)
                            spanOut = spanDur
                        }
                    }
                }
                is ChoreoStmt.FollowRoute -> {
                    val sel = evalString(stmt.actorSelector, scope)
                    val targets = matchActors(sel)
                    val route = routes[stmt.routeName]
                    if (route == null) {
                        diags += KineDiagnostic(KineDiagnostic.Severity.WARNING, "unknown_route", "Unknown route '${stmt.routeName}'", stmt.span)
                    } else if (targets.isEmpty()) {
                        diags += KineDiagnostic(KineDiagnostic.Severity.WARNING, "unknown_actor", "Unknown actor '$sel' in follow", stmt.span)
                    } else {
                        val dur = stmt.duration?.let { resolveTime(it, grid, scope) } ?: grid.beatSec(2.0)
                        val curve = resolveCurve(stmt.curve, dur, defaultCurve = SegmentCurve.Ease(KineEase.WHIP, dur), diags = diags, span = stmt.span)
                        val endSec = atSec + segmentDuration(curve)
                        for (b in targets) {
                            b.routeFollows += RouteFollowSegment(atSec, endSec, stmt.routeName, stmt.fromU, stmt.toU, curve, stmt.orientAuto)
                            lintEvents += KineLinter.RecordedEvent(b.id, b.kind, "position", atSec, endSec - atSec, curve)
                        }
                        spanOut = endSec - atSec
                    }
                }
                is ChoreoStmt.Animate -> {
                    val sel = evalString(stmt.actorSelector, scope)
                    val targets = matchActors(sel)
                    if (targets.isEmpty()) {
                        diags += KineDiagnostic(KineDiagnostic.Severity.WARNING, "unknown_actor", "Unknown actor '$sel'", stmt.span)
                    } else {
                        val dur = stmt.duration?.let { resolveTime(it, grid, scope) }
                        val defaultCurve = if (stmt.property in COLOR_PROPS || stmt.property == "opacity") {
                            SegmentCurve.Ease(KineEase.Smoothstep, dur ?: 0.25)
                        } else {
                            SegmentCurve.Ease(KineEase.SNAP, dur ?: 0.45)
                        }
                        val curve = resolveCurve(stmt.curve, dur, defaultCurve, diags = diags, span = stmt.span)
                        val spanDur = segmentDuration(curve)
                        for (b in targets) {
                            applyAnimateToActor(b, stmt, atSec, curve, dur ?: spanDur, scope)
                            lintEvents += KineLinter.RecordedEvent(b.id, b.kind, stmt.property, atSec, spanDur, curve)
                        }
                        spanOut = spanDur
                    }
                }
                is ChoreoStmt.Stagger -> {
                    val sel = evalString(stmt.selector, scope)
                    val targets = matchActors(sel)
                    val stepSec = resolveTime(stmt.step, grid, scope).coerceAtLeast(0.0)
                    var maxEnd = 0.0
                    targets.forEachIndexed { index, b ->
                        val offset = index * stepSec
                        val childScope = HashMap(scope)
                        childScope["index"] = index.toDouble()
                        for (sub in stmt.statements) {
                            val rewritten = when (sub) {
                                is ChoreoStmt.Animate -> sub.copy(actorSelector = Expr.Str(b.id))
                                is ChoreoStmt.FollowRoute -> sub.copy(actorSelector = Expr.Str(b.id))
                                is ChoreoStmt.Pulse -> sub.copy(actorSelector = Expr.Str(b.id))
                                else -> sub
                            }
                            val childSpan = applyStmt(rewritten, atSec + offset, childScope, isSequence = false, depth = depth + 1)
                            maxEnd = max(maxEnd, offset + childSpan)
                        }
                    }
                    spanOut = maxEnd
                }
                is ChoreoStmt.ForStmt -> {
                    val s = evalNum(stmt.start, scope, 0.0).toInt()
                    val rawE = evalNum(stmt.end, scope, 0.0).toInt()
                    val e = rawE.coerceAtMost(s + MAX_LOOP_ITERATIONS)
                    var localCursor = atSec
                    var maxEnd = 0.0
                    for (idx in s..e) {
                        if (stmtBudgetCount > MAX_CHOREO_STMTS) break
                        val childScope = HashMap(scope)
                        childScope[stmt.varName] = idx.toDouble()
                        for (sub in stmt.statements) {
                            val childSpan = applyStmt(sub, localCursor, childScope, isSequence, depth + 1)
                            if (isSequence) {
                                localCursor += childSpan
                            } else {
                                maxEnd = max(maxEnd, childSpan)
                            }
                        }
                    }
                    spanOut = if (isSequence) localCursor - atSec else maxEnd
                }
            }
            return spanOut
        }

        fun visitChoreoItems(items: List<ChoreoItem>, scope: Map<String, Any>, depth: Int) {
            if (depth > MAX_NESTING_DEPTH) {
                warnBudget("Choreography nesting exceeded limit ($MAX_NESTING_DEPTH)", null)
                return
            }
            for (item in items) {
                if (stmtBudgetCount > MAX_CHOREO_STMTS) break
                when (item) {
                    is ChoreoItem.AtBlock -> {
                        var t = resolveTime(item.time, grid, scope).coerceAtLeast(0.0)
                        for (stmt in item.statements) {
                            if (stmt is ChoreoStmt.Wait) {
                                t += resolveTime(stmt.duration, grid, scope).coerceAtLeast(0.0)
                            } else {
                                applyStmt(stmt, t, scope, isSequence = false, depth = depth + 1)
                            }
                        }
                    }
                    is ChoreoItem.SequenceBlock -> {
                        var cursor = item.startTime?.let { resolveTime(it, grid, scope) } ?: 0.0
                        for (stmt in item.statements) {
                            cursor += applyStmt(stmt, cursor, scope, isSequence = true, depth = depth + 1)
                        }
                    }
                    is ChoreoItem.ForChoreo -> {
                        val s = evalNum(item.start, scope, 0.0).toInt()
                        val rawE = evalNum(item.end, scope, 0.0).toInt()
                        val e = rawE.coerceAtMost(s + MAX_LOOP_ITERATIONS)
                        for (idx in s..e) {
                            if (stmtBudgetCount > MAX_CHOREO_STMTS) break
                            val childScope = HashMap(scope)
                            childScope[item.varName] = idx.toDouble()
                            visitChoreoItems(item.items, childScope, depth + 1)
                        }
                    }
                }
            }
        }
        visitChoreoItems(doc.choreo, env, depth = 0)

        val compiledActors = order.map { builders[it]!!.build() }
        val cameraRig = CameraRigCompiled(
            x = ScalarTrack.compile(stageCfg.width * 0.5, camXMoves),
            y = ScalarTrack.compile(stageCfg.height * 0.5, camYMoves),
            zoom = ScalarTrack.compile(1.0, camZoomMoves),
            rollDeg = ScalarTrack.compile(0.0, camRollMoves),
            shakes = camShakes.sortedBy { it.startSec },
        )

        val program = KineProgram(
            stage = stageCfg,
            params = paramDefs,
            routes = routes,
            actors = compiledActors,
            camera = cameraRig,
            foleyCues = foleyCues.sortedBy { it.timeSec },
            inkPulses = inkPulses.sortedBy { it.timeSec },
            handlers = doc.handlers,
            diagnostics = diags,
            source = source,
            resolvedEnv = env.toMap(),
        )

        // 6. Run Bloodshot-inspired Motion Quality Linter
        val lintDiags = KineLinter.lint(program, lintEvents)
        return program.copy(diagnostics = diags + lintDiags)
    }

    private fun applyActorProps(b: ActorBuilder, props: List<PropEntry>, scope: Map<String, Any>) {
        for (p in props) {
            fun v0(): Expr? = p.values.getOrNull(0)
            fun v1(): Expr? = p.values.getOrNull(1)
            when (p.key) {
                "at", "pos", "position" -> {
                    val first = v0()
                    if (first is Expr.VecLit) {
                        b.x = evalNum(first.x, scope, b.x)
                        b.y = evalNum(first.y, scope, b.y)
                    } else if (first != null && v1() != null) {
                        b.x = evalNum(first, scope, b.x)
                        b.y = evalNum(v1()!!, scope, b.y)
                    }
                    p.named["anchor"]?.let { b.anchor = parseAnchor(evalString(it, scope)) }
                }
                "x" -> v0()?.let { b.x = evalNum(it, scope, b.x) }
                "y" -> v0()?.let { b.y = evalNum(it, scope, b.y) }
                "anchor", "align" -> v0()?.let { b.anchor = parseAnchor(evalString(it, scope)) }
                "scale" -> {
                    val first = v0()
                    if (first is Expr.VecLit) {
                        b.scaleX = evalNum(first.x, scope, 1.0)
                        b.scaleY = evalNum(first.y, scope, 1.0)
                    } else if (first != null) {
                        b.scale = evalNum(first, scope, 1.0)
                    }
                }
                "scalex" -> v0()?.let { b.scaleX = evalNum(it, scope, 1.0) }
                "scaley" -> v0()?.let { b.scaleY = evalNum(it, scope, 1.0) }
                "rotate", "rotation", "angle" -> v0()?.let { b.rotationDeg = evalNum(it, scope, 0.0) }
                "opacity", "alpha" -> v0()?.let { b.opacity = evalNum(it, scope, 1.0) }
                "size" -> {
                    val first = v0()
                    if (first is Expr.VecLit) {
                        b.width = evalNum(first.x, scope, b.width)
                        b.height = evalNum(first.y, scope, b.height)
                    } else if (first != null && v1() != null) {
                        b.width = evalNum(first, scope, b.width)
                        b.height = evalNum(v1()!!, scope, b.height)
                    } else if (first != null) {
                        val s = evalNum(first, scope, 48.0)
                        if (b.kind == ActorKind.TYPE || b.kind == ActorKind.ODOMETER) {
                            b.fontSize = s
                        } else {
                            b.width = s
                            b.height = s
                        }
                    }
                    p.named["weight"]?.let { b.fontWeight = parseWeight(evalString(it, scope)) }
                    p.named["tracking"]?.let { b.tracking = evalNum(it, scope, b.tracking) }
                    p.named["radius"]?.let { b.radius = evalNum(it, scope, b.radius) }
                }
                "width", "w" -> v0()?.let { b.width = evalNum(it, scope, b.width) }
                "height", "h" -> v0()?.let { b.height = evalNum(it, scope, b.height) }
                "radius", "r" -> v0()?.let { b.radius = evalNum(it, scope, b.radius) }
                "shape", "morph" -> v0()?.let { b.initialShapeSpec = evalString(it, scope) }
                "trim" -> {
                    if (v0() != null && v1() != null) {
                        b.trimStart = evalNum(v0()!!, scope, 0.0)
                        b.trimEnd = evalNum(v1()!!, scope, 1.0)
                    } else if (v0() != null) {
                        b.trimEnd = evalNum(v0()!!, scope, 1.0)
                    }
                }
                "trimstart" -> v0()?.let { b.trimStart = evalNum(it, scope, 0.0) }
                "trimend" -> v0()?.let { b.trimEnd = evalNum(it, scope, 1.0) }
                "fill", "color", "tint" -> {
                    v0()?.let { b.fill = resolveColor(it, scope, b.fill) }
                    p.named["stroke"]?.let { b.stroke = resolveColor(it, scope, b.stroke) }
                    p.named["width"]?.let { b.strokeWidth = evalNum(it, scope, b.strokeWidth) }
                    p.named["strokewidth"]?.let { b.strokeWidth = evalNum(it, scope, b.strokeWidth) }
                }
                "ground", "secondary", "accent", "color2" -> {
                    v0()?.let { b.secondaryColor = resolveColor(it, scope, b.secondaryColor) }
                }
                "stroke" -> {
                    v0()?.let { b.stroke = resolveColor(it, scope, b.stroke) }
                    p.named["width"]?.let { b.strokeWidth = evalNum(it, scope, b.strokeWidth) }
                    if (v1() != null) b.strokeWidth = evalNum(v1()!!, scope, b.strokeWidth)
                }
                "strokewidth" -> v0()?.let { b.strokeWidth = evalNum(it, scope, b.strokeWidth) }
                "glow" -> {
                    v0()?.let { b.glowRadius = evalNum(it, scope, 20.0) }
                    p.named["color"]?.let { b.glowColor = resolveColor(it, scope, b.fill) }
                }
                "shadow" -> {
                    b.shadowBlur = p.named["blur"]?.let { evalNum(it, scope, 24.0) } ?: v0()?.let { evalNum(it, scope, 24.0) } ?: 24.0
                    b.shadowDx = p.named["dx"]?.let { evalNum(it, scope, 0.0) } ?: 0.0
                    b.shadowDy = p.named["dy"]?.let { evalNum(it, scope, 12.0) } ?: 12.0
                    b.shadowColor = p.named["color"]?.let { resolveColor(it, scope, KineColor(0x88000000.toInt())) } ?: KineColor(0x88000000.toInt())
                }
                "blend" -> v0()?.let { b.blend = BlendKind.parse(evalString(it, scope)) }
                "text", "title" -> {
                    v0()?.let { b.text = evalString(it, scope) }
                    p.named["subtitle"]?.let { b.subtitle = evalString(it, scope) }
                    p.named["label"]?.let { b.subtitle = evalString(it, scope) }
                }
                "subtitle", "label" -> v0()?.let { b.subtitle = evalString(it, scope) }
                "format" -> v0()?.let { b.format = evalString(it, scope) }
                "weight" -> v0()?.let { b.fontWeight = parseWeight(evalString(it, scope)) }
                "tracking" -> v0()?.let { b.tracking = evalNum(it, scope, 0.0) }
                "reveal" -> v0()?.let { b.reveal = TextRevealKind.parse(evalString(it, scope)) }
                "progress" -> v0()?.let { b.progress = evalNum(it, scope, 1.0) }
                "value" -> {
                    v0()?.let { b.value = evalNum(it, scope, 0.0) }
                    p.named["format"]?.let { b.format = evalString(it, scope) }
                }
                "from" -> {
                    val first = v0()
                    if (first is Expr.VecLit) {
                        b.x = evalNum(first.x, scope, b.x)
                        b.y = evalNum(first.y, scope, b.y)
                    }
                    p.named["to"]?.let { toExpr ->
                        if (toExpr is Expr.VecLit) {
                            b.toX = evalNum(toExpr.x, scope, b.toX)
                            b.toY = evalNum(toExpr.y, scope, b.toY)
                        }
                    }
                    p.named["width"]?.let { b.width = evalNum(it, scope, b.width) }
                    p.named["color"]?.let { b.fill = resolveColor(it, scope, b.fill) }
                    p.named["intensity"]?.let { b.intensity = evalNum(it, scope, b.intensity) }
                }
                "to" -> {
                    val first = v0()
                    if (first is Expr.VecLit) {
                        b.toX = evalNum(first.x, scope, b.toX)
                        b.toY = evalNum(first.y, scope, b.toY)
                    }
                }
                "intensity" -> v0()?.let { b.intensity = evalNum(it, scope, b.intensity) }
                "route" -> v0()?.let { b.routeRef = evalString(it, scope) }
                "values", "data" -> {
                    val first = v0()
                    if (first is Expr.ListLit) {
                        b.dataValues = first.items.map { evalNum(it, scope, 0.0) }
                    }
                }
                "labels" -> {
                    val first = v0()
                    if (first is Expr.ListLit) {
                        b.dataLabels = first.items.map { evalString(it, scope) }
                    }
                }
                "count" -> v0()?.let { b.particleCount = evalNum(it, scope, 48.0).toInt().coerceIn(4, 240) }
                "seed" -> v0()?.let { b.particleSeed = evalNum(it, scope, 1.0).toInt() }
                "speed" -> v0()?.let { b.particleSpeed = evalNum(it, scope, 1.0) }
                "posterize" -> v0()?.let { b.posterizeFps = evalNum(it, scope, 12.0).coerceIn(0.0, 60.0) }
                "wiggle" -> {
                    b.wiggleFreq = p.named["freq"]?.let { evalNum(it, scope, 2.0) } ?: v0()?.let { evalNum(it, scope, 2.0) } ?: 2.0
                    b.wiggleAmp = p.named["amp"]?.let { evalNum(it, scope, 6.0) } ?: v1()?.let { evalNum(it, scope, 6.0) } ?: 6.0
                    b.wiggleSeed = p.named["seed"]?.let { evalNum(it, scope, 1.0).toInt() } ?: b.id.hashCode()
                }
                "drop" -> {
                    val first = v0()
                    if (first is Expr.VecLit) {
                        b.x = evalNum(first.x, scope, b.x)
                        b.y = evalNum(first.y, scope, b.y)
                    }
                }
                "press" -> v0()?.let { b.press = evalNum(it, scope, 0.0) }
            }
            // Also apply trailing named modifiers on any prop line (e.g. `at (...) fill ... opacity ...`)
            if (p.key != "shadow" && p.key != "wiggle") {
                p.named["fill"]?.let { b.fill = resolveColor(it, scope, b.fill) }
                p.named["opacity"]?.let { b.opacity = evalNum(it, scope, b.opacity) }
                p.named["scale"]?.let { b.scale = evalNum(it, scope, b.scale) }
                p.named["rotate"]?.let { b.rotationDeg = evalNum(it, scope, b.rotationDeg) }
                p.named["glow"]?.let { b.glowRadius = evalNum(it, scope, b.glowRadius) }
                p.named["size"]?.let { sExpr ->
                    if (sExpr is Expr.VecLit) {
                        b.width = evalNum(sExpr.x, scope, b.width)
                        b.height = evalNum(sExpr.y, scope, b.height)
                    }
                }
                p.named["radius"]?.let { b.radius = evalNum(it, scope, b.radius) }
                p.named["subtitle"]?.let { b.subtitle = evalString(it, scope) }
                p.named["title"]?.let { b.text = evalString(it, scope) }
                p.named["stroke"]?.let { b.stroke = resolveColor(it, scope, b.stroke) }
                p.named["strokewidth"]?.let { b.strokeWidth = evalNum(it, scope, b.strokeWidth) }
            }
        }
    }

    private fun applyAnimateToActor(
        b: ActorBuilder,
        stmt: ChoreoStmt.Animate,
        atSec: Double,
        curve: SegmentCurve,
        durSec: Double,
        scope: Map<String, Any>,
    ) {
        val prop = stmt.property
        val easeForNonScalar = when (curve) {
            is SegmentCurve.Ease -> curve.ease
            is SegmentCurve.Spring -> KineEase.SNAP
            SegmentCurve.Step -> KineEase.Linear
        }
        when (prop) {
            "at", "pos", "position" -> {
                if (stmt.target is Expr.VecLit) {
                    val tx = evalNum(stmt.target.x, scope, b.x)
                    val ty = evalNum(stmt.target.y, scope, b.y)
                    b.xMoves += ScalarTrack.RawMove(atSec, tx, stmt.relative, curve)
                    b.yMoves += ScalarTrack.RawMove(atSec, ty, stmt.relative, curve)
                }
            }
            "x" -> b.xMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.x), stmt.relative, curve)
            "y" -> b.yMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.y), stmt.relative, curve)
            "scale" -> b.scaleMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 1.0), stmt.relative, curve)
            "scalex" -> b.scaleXMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 1.0), stmt.relative, curve)
            "scaley" -> b.scaleYMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 1.0), stmt.relative, curve)
            "rotate", "rotation", "angle" -> b.rotMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 0.0), stmt.relative, curve)
            "opacity", "alpha" -> b.opacityMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 1.0), stmt.relative, curve)
            "width", "w" -> b.widthMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.width), stmt.relative, curve)
            "height", "h" -> b.heightMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.height), stmt.relative, curve)
            "radius", "r" -> b.radiusMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.radius), stmt.relative, curve)
            "trim", "trimend" -> b.trimEndMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 1.0), stmt.relative, curve)
            "trimstart" -> b.trimStartMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 0.0), stmt.relative, curve)
            "strokewidth" -> b.strokeWidthMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.strokeWidth), stmt.relative, curve)
            "glow" -> b.glowRadiusMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.glowRadius), stmt.relative, curve)
            "fontsize", "size" -> b.fontSizeMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.fontSize), stmt.relative, curve)
            "tracking" -> b.trackingMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.tracking), stmt.relative, curve)
            "progress" -> b.progressMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 1.0), stmt.relative, curve)
            "value" -> b.valueMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.value), stmt.relative, curve)
            "intensity" -> b.intensityMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, b.intensity), stmt.relative, curve)
            "press" -> b.pressMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target, scope, 0.0), stmt.relative, curve)
            "to" -> {
                if (stmt.target is Expr.VecLit) {
                    b.toXMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target.x, scope, b.toX), stmt.relative, curve)
                    b.toYMoves += ScalarTrack.RawMove(atSec, evalNum(stmt.target.y, scope, b.toY), stmt.relative, curve)
                }
            }
            "fill", "color", "tint" -> {
                val c = resolveColor(stmt.target, scope, b.fill)
                b.fillMoves += ColorTrack.RawMove(atSec, c, durSec, easeForNonScalar)
            }
            "stroke" -> {
                val c = resolveColor(stmt.target, scope, b.stroke)
                b.strokeMoves += ColorTrack.RawMove(atSec, c, durSec, easeForNonScalar)
            }
            "glowcolor" -> {
                val c = resolveColor(stmt.target, scope, b.glowColor)
                b.glowColorMoves += ColorTrack.RawMove(atSec, c, durSec, easeForNonScalar)
            }
            "secondary", "ground", "color2" -> {
                val c = resolveColor(stmt.target, scope, b.secondaryColor)
                b.secondaryColorMoves += ColorTrack.RawMove(atSec, c, durSec, easeForNonScalar)
            }
            "morph", "shape" -> {
                val spec = evalString(stmt.target, scope)
                val targetContour = KineShapes.parse(spec)
                b.morphMoves += MorphTrack.RawMorph(atSec, targetContour, durSec, easeForNonScalar, stmt.trail)
            }
        }
    }

    internal fun resolveCurve(
        expr: CurveExpr?,
        durSec: Double?,
        defaultCurve: SegmentCurve,
        diags: MutableList<KineDiagnostic>? = null,
        span: com.echoflow.kine.lang.SourceSpan? = null,
    ): SegmentCurve {
        fun safeSpringDur(raw: Double): Double {
            if (raw > KineSpring.MAX_DURATION_SEC) {
                diags?.add(
                    KineDiagnostic(
                        KineDiagnostic.Severity.WARNING,
                        "spring_duration_clamped",
                        "Spring duration ${"%.2f".format(raw)}s exceeds max ${KineSpring.MAX_DURATION_SEC}s; clamped.",
                        span,
                    )
                )
            }
            return raw.coerceIn(0.04, KineSpring.MAX_DURATION_SEC)
        }

        if (expr == null) {
            return when {
                durSec != null && defaultCurve is SegmentCurve.Ease -> SegmentCurve.Ease(defaultCurve.ease, durSec.coerceAtLeast(0.0))
                durSec != null && defaultCurve is SegmentCurve.Spring -> SegmentCurve.Spring(defaultCurve.spring.copy(duration = safeSpringDur(durSec)))
                else -> defaultCurve
            }
        }
        return when (expr) {
            is CurveExpr.Step -> SegmentCurve.Step
            is CurveExpr.EaseName -> {
                val ease = KineEase.byName(expr.name) ?: KineEase.SNAP
                SegmentCurve.Ease(ease, (durSec ?: 0.45).coerceAtLeast(0.0))
            }
            is CurveExpr.Bezier -> SegmentCurve.Ease(KineEase.Bezier(expr.x1, expr.y1, expr.x2, expr.y2), (durSec ?: 0.45).coerceAtLeast(0.0))
            is CurveExpr.SpringName -> {
                val sp = KineSpring.byName(expr.name) ?: KineSpring.SNAPPY
                SegmentCurve.Spring(if (durSec != null) sp.copy(duration = safeSpringDur(durSec)) else sp)
            }
            is CurveExpr.SpringCustom -> SegmentCurve.Spring(KineSpring(safeSpringDur(expr.duration), expr.bounce, "custom"))
        }
    }

    internal fun segmentDuration(curve: SegmentCurve): Double = when (curve) {
        SegmentCurve.Step -> 0.0
        is SegmentCurve.Ease -> curve.durationSec
        is SegmentCurve.Spring -> curve.spring.duration
    }

    internal fun resolveTime(t: TimeExpr, grid: BeatGrid, scope: Map<String, Any>): Double = when (t) {
        is TimeExpr.Seconds -> t.value
        is TimeExpr.Beats -> grid.beatSec(t.value)
        is TimeExpr.Bars -> grid.barSec(t.value)
        is TimeExpr.Frames -> grid.frameSec(t.value)
        is TimeExpr.Dynamic -> {
            val v = evalNum(t.expr, scope, 0.0)
            when (t.unit) {
                "beat", "beats", "b" -> grid.beatSec(v)
                "bar", "bars" -> grid.barSec(v)
                "ms" -> v / 1000.0
                "f", "frame", "frames" -> grid.frameSec(v)
                else -> v
            }
        }
    }

    internal fun evalAny(expr: Expr, scope: Map<String, Any>): Any = when (expr) {
        is Expr.Num -> if (expr.unit == "ms") expr.value / 1000.0 else expr.value
        is Expr.Str -> interpolate(expr.value, scope)
        is Expr.ColorLit -> KineColor.parse(expr.hex) ?: KineColor.WHITE
        is Expr.BoolLit -> if (expr.value) 1.0 else 0.0
        is Expr.Ident -> scope[expr.name] ?: KineColor.parse(expr.name) ?: expr.name
        is Expr.VarRef -> scope[expr.name] ?: 0.0
        is Expr.VecLit -> Vec2(evalNum(expr.x, scope, 0.0), evalNum(expr.y, scope, 0.0))
        is Expr.ListLit -> expr.items.map { evalAny(it, scope) }
        is Expr.Unary -> {
            val v = evalNum(expr.operand, scope, 0.0)
            if (expr.op == "-") -v else v
        }
        is Expr.Binary -> {
            val l = evalNum(expr.left, scope, 0.0)
            val r = evalNum(expr.right, scope, 0.0)
            when (expr.op) {
                "+" -> l + r
                "-" -> l - r
                "*" -> l * r
                "/" -> if (abs(r) > 1e-9) l / r else 0.0
                "%" -> if (abs(r) > 1e-9) l % r else 0.0
                else -> l
            }
        }
        is Expr.Call -> evalCall(expr.name, expr.args, scope)
    }

    internal fun evalNum(expr: Expr, scope: Map<String, Any>, fallback: Double): Double = when (val v = evalAny(expr, scope)) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: fallback
        else -> fallback
    }

    internal fun evalString(expr: Expr, scope: Map<String, Any>): String = when (val v = evalAny(expr, scope)) {
        is String -> v
        is KineColor -> v.toHex()
        is Double -> if (v == floor(v)) v.toLong().toString() else "%.2f".format(v)
        else -> v.toString()
    }

    internal fun resolveColor(expr: Expr, scope: Map<String, Any>, fallback: KineColor): KineColor = when (val v = evalAny(expr, scope)) {
        is KineColor -> v
        is String -> KineColor.parse(v) ?: fallback
        else -> fallback
    }

    private fun evalParamValue(expr: Expr, scope: Map<String, Any>): ParamValue = when (val v = evalAny(expr, scope)) {
        is KineColor -> ParamValue.Color(v)
        is Number -> ParamValue.Number(v.toDouble())
        else -> ParamValue.Text(v.toString())
    }

    private fun evalCall(name: String, args: List<Expr>, scope: Map<String, Any>): Any {
        fun a(idx: Int, d: Double = 0.0) = args.getOrNull(idx)?.let { evalNum(it, scope, d) } ?: d
        return when (name) {
            "sin" -> sin(a(0))
            "cos" -> cos(a(0))
            "abs" -> abs(a(0))
            "sqrt" -> sqrt(max(0.0, a(0)))
            "min" -> min(a(0), a(1))
            "max" -> max(a(0), a(1))
            "clamp" -> a(0).coerceIn(a(1), a(2))
            "lerp", "mix" -> {
                val v0 = args.getOrNull(0)?.let { evalAny(it, scope) }
                val v1 = args.getOrNull(1)?.let { evalAny(it, scope) }
                val t = a(2, 0.5)
                if (v0 is KineColor && v1 is KineColor) {
                    KineColor.mix(v0, v1, t)
                } else {
                    a(0) + (a(1) - a(0)) * t
                }
            }
            "pow" -> a(0).pow(a(1))
            "floor" -> floor(a(0))
            "ceil" -> ceil(a(0))
            "round" -> round(a(0))
            "rad" -> Math.toRadians(a(0))
            "deg" -> Math.toDegrees(a(0))
            "pi" -> PI
            else -> 0.0
        }
    }

    private fun interpolate(raw: String, scope: Map<String, Any>): String {
        if (!raw.contains('$')) return raw
        val out = StringBuilder(raw.length + 16)
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '$' && i + 1 < raw.length) {
                if (raw[i + 1] == '{') {
                    val close = raw.indexOf('}', i + 2)
                    if (close > i + 2) {
                        val exprSrc = raw.substring(i + 2, close)
                        val v = evalMiniExpr(exprSrc, scope)
                        out.append(v)
                        i = close + 1
                        continue
                    }
                } else if (raw[i + 1].isLetter() || raw[i + 1] == '_') {
                    var j = i + 1
                    while (j < raw.length && (raw[j].isLetterOrDigit() || raw[j] == '_')) j++
                    val name = raw.substring(i + 1, j)
                    val v = scope[name]
                    if (v != null) {
                        out.append(formatVal(v))
                        i = j
                        continue
                    }
                }
            }
            out.append(raw[i])
            i++
        }
        return out.toString()
    }

    private fun evalMiniExpr(exprSrc: String, scope: Map<String, Any>): String {
        // Handle simple expressions inside `${i + 1}` or `${name}`
        val trimmed = exprSrc.trim()
        scope[trimmed]?.let { return formatVal(it) }
        val plus = trimmed.indexOf('+')
        if (plus > 0) {
            val l = trimmed.substring(0, plus).trim()
            val r = trimmed.substring(plus + 1).trim()
            val lv = (scope[l] as? Number)?.toDouble() ?: l.toDoubleOrNull()
            val rv = (scope[r] as? Number)?.toDouble() ?: r.toDoubleOrNull()
            if (lv != null && rv != null) return formatVal(lv + rv)
        }
        val mul = trimmed.indexOf('*')
        if (mul > 0) {
            val l = trimmed.substring(0, mul).trim()
            val r = trimmed.substring(mul + 1).trim()
            val lv = (scope[l] as? Number)?.toDouble() ?: l.toDoubleOrNull()
            val rv = (scope[r] as? Number)?.toDouble() ?: r.toDoubleOrNull()
            if (lv != null && rv != null) return formatVal(lv * rv)
        }
        return trimmed
    }

    private fun formatVal(v: Any): String = when (v) {
        is Double -> if (v == floor(v)) v.toLong().toString() else "%.2f".format(v)
        is KineColor -> v.toHex()
        else -> v.toString()
    }

    private fun parseAnchor(raw: String): AnchorKind = when (raw.lowercase()) {
        "left", "start" -> AnchorKind.LEFT
        "right", "end" -> AnchorKind.RIGHT
        "topleft", "top_left" -> AnchorKind.TOP_LEFT
        else -> AnchorKind.CENTER
    }

    private fun parseWeight(raw: String): Int = when (raw.lowercase()) {
        "thin" -> 200
        "light" -> 300
        "regular", "normal" -> 400
        "medium" -> 500
        "semibold", "semi" -> 600
        "bold" -> 700
        "extrabold", "heavy" -> 800
        "black" -> 900
        else -> raw.toIntOrNull()?.coerceIn(100, 900) ?: 600
    }

    private const val MAX_ACTORS = 256
    private const val MAX_CHOREO_STMTS = 1024
    private const val MAX_LOOP_ITERATIONS = 96
    private const val MAX_NESTING_DEPTH = 4
    private val COLOR_PROPS = setOf("fill", "color", "tint", "stroke", "glowcolor", "secondary", "ground", "color2")

    private class ActorBuilder(
        val id: String,
        val kind: ActorKind,
        val parentId: String?,
        val zIndex: Int,
        stage: KineStageConfig,
    ) {
        var x = if (parentId == null) stage.width * 0.5 else 0.0
        var y = if (parentId == null) stage.height * 0.5 else 0.0
        var scale = 1.0
        var scaleX = 1.0
        var scaleY = 1.0
        var rotationDeg = 0.0
        var opacity = 1.0
        var width = when (kind) {
            ActorKind.SURFACE -> 220.0
            ActorKind.BEAM -> 180.0
            ActorKind.CHART_BAR, ActorKind.CHART_SPARK -> 380.0
            ActorKind.GRID, ActorKind.AURORA, ActorKind.INKWATER -> stage.width
            else -> 120.0
        }
        var height = when (kind) {
            ActorKind.SURFACE -> 96.0
            ActorKind.CHART_BAR, ActorKind.CHART_SPARK -> 160.0
            ActorKind.GRID, ActorKind.AURORA, ActorKind.INKWATER -> stage.height
            else -> 120.0
        }
        var radius = when (kind) {
            ActorKind.SURFACE -> 18.0
            ActorKind.RING_GAUGE -> 68.0
            else -> 60.0
        }
        var initialShapeSpec: String? = if (kind == ActorKind.MORPH) "circle(r: 60)" else null
        var trimStart = 0.0
        var trimEnd = 1.0
        var fill = when (kind) {
            ActorKind.SURFACE -> KineColor(0xFF151522.toInt())
            ActorKind.TYPE, ActorKind.ODOMETER -> KineColor(0xFFF5F2EB.toInt())
            ActorKind.GRID -> KineColor(0x22FFFFFF)
            else -> KineColor(0xFFFF4D2E.toInt())
        }
        var stroke = KineColor.TRANSPARENT
        var strokeWidth = 0.0
        var glowRadius = 0.0
        var glowColor = KineColor.TRANSPARENT
        var shadowBlur = 0.0
        var shadowDx = 0.0
        var shadowDy = 0.0
        var shadowColor = KineColor.TRANSPARENT
        var blend = BlendKind.NORMAL
        var anchor = AnchorKind.CENTER
        var text = ""
        var subtitle = ""
        var format = "%.0f"
        var fontSize = if (kind == ActorKind.ODOMETER) 48.0 else 56.0
        var fontWeight = 700
        var tracking = -0.02
        var reveal = TextRevealKind.INSTANT
        var progress = 1.0
        var value = 0.0
        var secondaryColor = KineColor(0xFF09090F.toInt())
        var toX = stage.width * 0.5
        var toY = stage.height * 0.5
        var intensity = 1.0
        var routeRef: String? = null
        var dataValues: List<Double> = emptyList()
        var dataLabels: List<String> = emptyList()
        var particleCount = 48
        var particleSeed = 7
        var particleSpeed = 1.0
        var press = 0.0
        var posterizeFps = 0.0
        var wiggleFreq = 0.0
        var wiggleAmp = 0.0
        var wiggleSeed = 0

        val xMoves = ArrayList<ScalarTrack.RawMove>()
        val yMoves = ArrayList<ScalarTrack.RawMove>()
        val scaleMoves = ArrayList<ScalarTrack.RawMove>()
        val scaleXMoves = ArrayList<ScalarTrack.RawMove>()
        val scaleYMoves = ArrayList<ScalarTrack.RawMove>()
        val rotMoves = ArrayList<ScalarTrack.RawMove>()
        val opacityMoves = ArrayList<ScalarTrack.RawMove>()
        val widthMoves = ArrayList<ScalarTrack.RawMove>()
        val heightMoves = ArrayList<ScalarTrack.RawMove>()
        val radiusMoves = ArrayList<ScalarTrack.RawMove>()
        val trimStartMoves = ArrayList<ScalarTrack.RawMove>()
        val trimEndMoves = ArrayList<ScalarTrack.RawMove>()
        val strokeWidthMoves = ArrayList<ScalarTrack.RawMove>()
        val glowRadiusMoves = ArrayList<ScalarTrack.RawMove>()
        val fontSizeMoves = ArrayList<ScalarTrack.RawMove>()
        val trackingMoves = ArrayList<ScalarTrack.RawMove>()
        val progressMoves = ArrayList<ScalarTrack.RawMove>()
        val valueMoves = ArrayList<ScalarTrack.RawMove>()
        val toXMoves = ArrayList<ScalarTrack.RawMove>()
        val toYMoves = ArrayList<ScalarTrack.RawMove>()
        val intensityMoves = ArrayList<ScalarTrack.RawMove>()
        val pressMoves = ArrayList<ScalarTrack.RawMove>()

        val fillMoves = ArrayList<ColorTrack.RawMove>()
        val strokeMoves = ArrayList<ColorTrack.RawMove>()
        val glowColorMoves = ArrayList<ColorTrack.RawMove>()
        val secondaryColorMoves = ArrayList<ColorTrack.RawMove>()
        val morphMoves = ArrayList<MorphTrack.RawMorph>()
        val routeFollows = ArrayList<RouteFollowSegment>()

        fun build(): CompiledActor {
            val initContour = initialShapeSpec?.let { KineShapes.parse(it) }
            val resolvedGlowColor = if (glowColor == KineColor.TRANSPARENT) fill else glowColor
            return CompiledActor(
                id = id,
                kind = kind,
                parentId = parentId,
                zIndex = zIndex,
                x = ScalarTrack.compile(x, xMoves, posterizeFps, wiggleFreq, wiggleAmp, wiggleSeed),
                y = ScalarTrack.compile(y, yMoves, posterizeFps, wiggleFreq, wiggleAmp, wiggleSeed xor 0x3C6EF372),
                scale = ScalarTrack.compile(scale, scaleMoves, posterizeFps),
                scaleX = ScalarTrack.compile(scaleX, scaleXMoves, posterizeFps),
                scaleY = ScalarTrack.compile(scaleY, scaleYMoves, posterizeFps),
                rotationDeg = ScalarTrack.compile(rotationDeg, rotMoves, posterizeFps),
                opacity = ScalarTrack.compile(opacity, opacityMoves),
                width = ScalarTrack.compile(width, widthMoves),
                height = ScalarTrack.compile(height, heightMoves),
                radius = ScalarTrack.compile(radius, radiusMoves),
                morph = initContour?.let { MorphTrack.compile(it, morphMoves) },
                trimStart = ScalarTrack.compile(trimStart, trimStartMoves),
                trimEnd = ScalarTrack.compile(trimEnd, trimEndMoves),
                fill = ColorTrack.compile(fill, fillMoves),
                stroke = ColorTrack.compile(stroke, strokeMoves),
                strokeWidth = ScalarTrack.compile(strokeWidth, strokeWidthMoves),
                glowRadius = ScalarTrack.compile(glowRadius, glowRadiusMoves),
                glowColor = ColorTrack.compile(resolvedGlowColor, glowColorMoves),
                shadowBlur = shadowBlur,
                shadowDx = shadowDx,
                shadowDy = shadowDy,
                shadowColor = shadowColor,
                blend = blend,
                anchor = anchor,
                text = text,
                subtitle = subtitle,
                format = format,
                fontSize = ScalarTrack.compile(fontSize, fontSizeMoves),
                fontWeight = fontWeight,
                tracking = ScalarTrack.compile(tracking, trackingMoves),
                reveal = reveal,
                progress = ScalarTrack.compile(progress, progressMoves),
                value = ScalarTrack.compile(value, valueMoves),
                secondaryColor = ColorTrack.compile(secondaryColor, secondaryColorMoves),
                toX = ScalarTrack.compile(toX, toXMoves),
                toY = ScalarTrack.compile(toY, toYMoves),
                intensity = ScalarTrack.compile(intensity, intensityMoves),
                routeRef = routeRef,
                dataValues = dataValues,
                dataLabels = dataLabels,
                particleCount = particleCount,
                particleSeed = particleSeed,
                particleSpeed = particleSpeed,
                press = ScalarTrack.compile(press, pressMoves),
                routeFollows = routeFollows.sortedBy { it.startSec },
            )
        }
    }
}
