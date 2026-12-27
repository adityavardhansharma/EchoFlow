package com.echoflow.kine.runtime

import com.echoflow.kine.core.KineNoise
import com.echoflow.kine.core.KineSpring
import com.echoflow.kine.core.ScalarTrack
import com.echoflow.kine.core.SegmentCurve
import com.echoflow.kine.core.Vec2
import com.echoflow.kine.lang.ChoreoStmt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure deterministic evaluator for [KineProgram].
 *
 * `evaluate(program, timeSec, interactive, interactiveClockSec)` produces a complete [KineFrame]
 * containing world-transformed poses, exact analytic velocities `(vx, vy)` for 180° shutter motion
 * blur, camera pose with damped trauma shake, and active ink-water pulses.
 */
object KineEvaluator {

    private data class WorldTransform(
        val x: Double,
        val y: Double,
        val vx: Double,
        val vy: Double,
        val scaleX: Double,
        val scaleY: Double,
        val rotDeg: Double,
        val opacity: Double,
    )

    fun evaluate(
        program: KineProgram,
        rawTimeSec: Double,
        interactive: KineInteractiveState? = null,
        interactiveClockSec: Double = rawTimeSec,
    ): KineFrame {
        val dur = program.stage.durationSec.coerceAtLeast(0.01)
        val t = if (program.stage.loop) {
            ((rawTimeSec % dur) + dur) % dur
        } else {
            rawTimeSec.coerceIn(0.0, dur)
        }

        val camera = evaluateCamera(program.camera, t)
        val worldById = HashMap<String, WorldTransform>(program.actors.size * 2)
        val evaluated = ArrayList<EvaluatedActor>(program.actors.size)

        for (actor in program.actors) {
            val baseX = evalWithOverride(actor.x, "${actor.id}.x", t, interactive, interactiveClockSec)
            val baseY = evalWithOverride(actor.y, "${actor.id}.y", t, interactive, interactiveClockSec)
            val baseScale = evalWithOverride(actor.scale, "${actor.id}.scale", t, interactive, interactiveClockSec)
            val baseScaleX = evalWithOverride(actor.scaleX, "${actor.id}.scalex", t, interactive, interactiveClockSec)
            val baseScaleY = evalWithOverride(actor.scaleY, "${actor.id}.scaley", t, interactive, interactiveClockSec)
            val baseRot = evalWithOverride(actor.rotationDeg, "${actor.id}.rotate", t, interactive, interactiveClockSec)
            val baseOp = evalWithOverride(actor.opacity, "${actor.id}.opacity", t, interactive, interactiveClockSec)

            var lx = baseX.value
            var ly = baseY.value
            var lvx = baseX.velocity
            var lvy = baseY.velocity
            var lrot = baseRot.value

            // Route follow override (arc-length parameterized spatial curve), unless user touch overrides x/y
            val hasTouchPos = interactive?.overrides?.containsKey("${actor.id}.x") == true ||
                interactive?.overrides?.containsKey("${actor.id}.y") == true
            val activeRoute = if (hasTouchPos) null else findRouteFollow(actor.routeFollows, t)
            if (activeRoute != null) {
                val route = program.routes[activeRoute.routeName]
                if (route != null) {
                    val (u, duDt) = evalRouteProgress(activeRoute, t)
                    val pose = route.sample(u, duDt)
                    lx = pose.position.x
                    ly = pose.position.y
                    lvx = pose.velocity.x
                    lvy = pose.velocity.y
                    if (activeRoute.orientAuto) {
                        lrot += pose.angleDeg
                    }
                }
            }

            // Hierarchical parent transform propagation
            val parent = actor.parentId?.let { worldById[it] }
            val world = if (parent != null) {
                val rad = Math.toRadians(parent.rotDeg)
                val c = cos(rad)
                val s = sin(rad)
                val sx = lx * parent.scaleX
                val sy = ly * parent.scaleY
                val wx = parent.x + sx * c - sy * s
                val wy = parent.y + sx * s + sy * c
                val wvx = parent.vx + (lvx * parent.scaleX * c - lvy * parent.scaleY * s)
                val wvy = parent.vy + (lvx * parent.scaleX * s + lvy * parent.scaleY * c)
                WorldTransform(
                    x = wx,
                    y = wy,
                    vx = wvx,
                    vy = wvy,
                    scaleX = parent.scaleX * baseScale.value * baseScaleX.value,
                    scaleY = parent.scaleY * baseScale.value * baseScaleY.value,
                    rotDeg = parent.rotDeg + lrot,
                    opacity = (parent.opacity * baseOp.value).coerceIn(0.0, 1.0),
                )
            } else {
                WorldTransform(
                    x = lx,
                    y = ly,
                    vx = lvx,
                    vy = lvy,
                    scaleX = baseScale.value * baseScaleX.value,
                    scaleY = baseScale.value * baseScaleY.value,
                    rotDeg = lrot,
                    opacity = baseOp.value.coerceIn(0.0, 1.0),
                )
            }
            worldById[actor.id] = world

            val valSample = evalWithOverride(actor.value, "${actor.id}.value", t, interactive, interactiveClockSec)
            val routePoly = actor.routeRef?.let { name ->
                program.routes[name]?.samplePolyline(
                    steps = 72,
                    startU = actor.trimStart.evaluate(t).value,
                    endU = actor.trimEnd.evaluate(t).value,
                )
            } ?: emptyList()

            // Collect active ink-water / ripple pulses for this actor (both timeline & interactive!)
            val pulses = ArrayList<ActivePulse>()
            if (actor.kind == ActorKind.INKWATER) {
                for (cue in program.inkPulses) {
                    if (cue.actorId == actor.id) {
                        var age = t - cue.timeSec
                        if (program.stage.loop && age < 0.0) {
                            // Fold pulses from previous loop cycle for seamless looping!
                            age += dur
                        }
                        if (age in 0.0..2.8) {
                            pulses += ActivePulse(cue.x, cue.y, age, cue.strength)
                        }
                    }
                }
                interactive?.pulses?.forEach { lp ->
                    if (lp.actorId == actor.id) {
                        val age = interactiveClockSec - lp.startClockSec
                        if (age in 0.0..2.8) {
                            pulses += ActivePulse(lp.x, lp.y, age, lp.strength)
                        }
                    }
                }
            }

            evaluated += EvaluatedActor(
                id = actor.id,
                kind = actor.kind,
                worldX = world.x,
                worldY = world.y,
                vx = world.vx,
                vy = world.vy,
                scaleX = world.scaleX,
                scaleY = world.scaleY,
                rotationDeg = world.rotDeg,
                opacity = world.opacity,
                width = actor.width.evaluate(t).value,
                height = actor.height.evaluate(t).value,
                radius = actor.radius.evaluate(t).value,
                contour = actor.morph?.evaluate(t),
                trimStart = actor.trimStart.evaluate(t).value.coerceIn(0.0, 1.0),
                trimEnd = actor.trimEnd.evaluate(t).value.coerceIn(0.0, 1.0),
                fill = actor.fill.evaluate(t),
                stroke = actor.stroke.evaluate(t),
                strokeWidth = actor.strokeWidth.evaluate(t).value.coerceAtLeast(0.0),
                glowRadius = actor.glowRadius.evaluate(t).value.coerceAtLeast(0.0),
                glowColor = actor.glowColor.evaluate(t),
                shadowBlur = actor.shadowBlur,
                shadowDx = actor.shadowDx,
                shadowDy = actor.shadowDy,
                shadowColor = actor.shadowColor,
                blend = actor.blend,
                anchor = actor.anchor,
                text = actor.text,
                subtitle = actor.subtitle,
                format = actor.format,
                fontSize = actor.fontSize.evaluate(t).value.coerceAtLeast(6.0),
                fontWeight = actor.fontWeight,
                tracking = actor.tracking.evaluate(t).value,
                reveal = actor.reveal,
                progress = actor.progress.evaluate(t).value.coerceIn(0.0, 1.0),
                value = valSample.value,
                valueVelocity = valSample.velocity,
                secondaryColor = actor.secondaryColor.evaluate(t),
                toX = actor.toX.evaluate(t).value,
                toY = actor.toY.evaluate(t).value,
                intensity = actor.intensity.evaluate(t).value.coerceAtLeast(0.0),
                routePolyline = routePoly,
                dataValues = actor.dataValues,
                dataLabels = actor.dataLabels,
                particleCount = actor.particleCount,
                particleSeed = actor.particleSeed,
                particleSpeed = actor.particleSpeed,
                press = actor.press.evaluate(t).value.coerceIn(0.0, 1.0),
                activePulses = pulses,
            )
        }

        return KineFrame(
            timeSec = t,
            beat = program.stage.grid.secToBeat(t),
            stage = program.stage,
            camera = camera,
            actors = evaluated,
        )
    }

    /**
     * Trigger an interactive event (`"tap"` or `"drag"`) at stage coordinates `(stageX, stageY)`.
     * Applies velocity-inheriting spring overrides & ink-water pulses to [interactive] and returns
     * any triggered foley cues.
     */
    fun dispatchInteraction(
        program: KineProgram,
        event: String,
        stageX: Double,
        stageY: Double,
        timelineSec: Double,
        interactive: KineInteractiveState,
        interactiveClockSec: Double,
    ): List<FoleyCue> {
        val handlers = program.handlers.filter { it.event.equals(event, ignoreCase = true) }
        if (handlers.isEmpty()) return emptyList()
        val currentFrame = evaluate(program, timelineSec, interactive, interactiveClockSec)
        val actorById = currentFrame.actors.associateBy { it.id }
        val compiledById = program.actors.associateBy { it.id }
        val triggeredFoley = ArrayList<FoleyCue>()

        // Helper: convert world position or velocity to an actor's local coordinates when parented
        fun worldPointToLocal(actorId: String, wx: Double, wy: Double): Pair<Double, Double> {
            val parentId = compiledById[actorId]?.parentId ?: return wx to wy
            val parent = actorById[parentId] ?: return wx to wy
            val dx = wx - parent.worldX
            val dy = wy - parent.worldY
            val rad = Math.toRadians(-parent.rotationDeg)
            val c = cos(rad)
            val s = sin(rad)
            val rx = dx * c - dy * s
            val ry = dx * s + dy * c
            val sx = if (kotlin.math.abs(parent.scaleX) > 1e-6) parent.scaleX else 1.0
            val sy = if (kotlin.math.abs(parent.scaleY) > 1e-6) parent.scaleY else 1.0
            return (rx / sx) to (ry / sy)
        }

        fun worldVelToLocal(actorId: String, wvx: Double, wvy: Double): Pair<Double, Double> {
            val parentId = compiledById[actorId]?.parentId ?: return wvx to wvy
            val parent = actorById[parentId] ?: return wvx to wvy
            val dvx = wvx - parent.vx
            val dvy = wvy - parent.vy
            val rad = Math.toRadians(-parent.rotationDeg)
            val c = cos(rad)
            val s = sin(rad)
            val rx = dvx * c - dvy * s
            val ry = dvx * s + dvy * c
            val sx = if (kotlin.math.abs(parent.scaleX) > 1e-6) parent.scaleX else 1.0
            val sy = if (kotlin.math.abs(parent.scaleY) > 1e-6) parent.scaleY else 1.0
            return (rx / sx) to (ry / sy)
        }

        for (h in handlers) {
            val scope = HashMap<String, Any>(program.resolvedEnv)
            scope[h.xParam] = stageX
            scope[h.yParam] = stageY
            for (stmt in h.statements) {
                when (stmt) {
                    is ChoreoStmt.Pulse -> {
                        val id = KineCompiler.evalString(stmt.actorSelector, scope)
                        val px = KineCompiler.evalNum(stmt.x, scope, stageX)
                        val py = KineCompiler.evalNum(stmt.y, scope, stageY)
                        val str = KineCompiler.evalNum(stmt.strength, scope, 1.0)
                        interactive.addPulse(id, interactiveClockSec, px, py, str)
                    }
                    is ChoreoStmt.Foley -> {
                        triggeredFoley += FoleyCue(
                            timeSec = interactiveClockSec,
                            sound = stmt.sound,
                            gain = KineCompiler.evalNum(stmt.gain, scope, 0.75),
                            pitch = KineCompiler.evalNum(stmt.pitch, scope, 1.0),
                        )
                    }
                    is ChoreoStmt.Animate -> {
                        val id = KineCompiler.evalString(stmt.actorSelector, scope)
                        val cur = actorById[id] ?: continue
                        val parent = compiledById[id]?.parentId?.let { actorById[it] }
                        val target = KineCompiler.evalNum(stmt.target, scope, 0.0)
                        val curve = KineCompiler.resolveCurve(stmt.curve, null, SegmentCurve.Spring(KineSpring.TACTILE))
                        val spring = when (curve) {
                            is SegmentCurve.Spring -> curve.spring
                            else -> KineSpring.TACTILE
                        }
                        val canonicalProp = when (stmt.property.lowercase()) {
                            "rotation", "angle" -> "rotate"
                            "alpha" -> "opacity"
                            else -> stmt.property.lowercase()
                        }
                        val (localX, localY) = worldPointToLocal(id, cur.worldX, cur.worldY)
                        val (localVx, localVy) = worldVelToLocal(id, cur.vx, cur.vy)
                        val (curVal, curVel, resolvedTarget) = when (canonicalProp) {
                            "x" -> {
                                val tLocal = if (stmt.relative) {
                                    localX + target
                                } else {
                                    worldPointToLocal(id, target, cur.worldY).first
                                }
                                Triple(localX, localVx, tLocal)
                            }
                            "y" -> {
                                val tLocal = if (stmt.relative) {
                                    localY + target
                                } else {
                                    worldPointToLocal(id, cur.worldX, target).second
                                }
                                Triple(localY, localVy, tLocal)
                            }
                            "scale" -> {
                                val pScale = parent?.scaleX?.takeIf { kotlin.math.abs(it) > 1e-6 } ?: 1.0
                                val curS = cur.scaleX / pScale
                                Triple(curS, 0.0, if (stmt.relative) curS + target else target)
                            }
                            "rotate" -> {
                                val curR = cur.rotationDeg - (parent?.rotationDeg ?: 0.0)
                                Triple(curR, 0.0, if (stmt.relative) curR + target else target)
                            }
                            "opacity" -> {
                                val pOp = parent?.opacity?.takeIf { it > 1e-6 } ?: 1.0
                                val curO = (cur.opacity / pOp).coerceIn(0.0, 1.0)
                                Triple(curO, 0.0, (if (stmt.relative) curO + target else target).coerceIn(0.0, 1.0))
                            }
                            "value" -> Triple(cur.value, cur.valueVelocity, if (stmt.relative) cur.value + target else target)
                            else -> Triple(0.0, 0.0, target)
                        }
                        interactive.setOverride(
                            key = "$id.$canonicalProp",
                            clockSec = interactiveClockSec,
                            currentVal = curVal,
                            currentVel = curVel,
                            target = resolvedTarget,
                            spring = spring,
                        )
                    }
                    else -> Unit
                }
            }
        }
        return triggeredFoley
    }

    /** Collect foley cues that fall inside `(prevSec, currSec]`, handling loop wrap cleanly. */
    fun collectFoleyBetween(
        program: KineProgram,
        prevSec: Double,
        currSec: Double,
    ): List<FoleyCue> {
        if (program.foleyCues.isEmpty()) return emptyList()
        if (currSec == prevSec) return emptyList()
        return if (currSec > prevSec) {
            program.foleyCues.filter { it.timeSec > prevSec && it.timeSec <= currSec }
        } else if (program.stage.loop) {
            // Wrapped around loop boundary
            program.foleyCues.filter { it.timeSec > prevSec || it.timeSec <= currSec }
        } else {
            emptyList()
        }
    }

    private fun evalWithOverride(
        track: ScalarTrack,
        key: String,
        t: Double,
        interactive: KineInteractiveState?,
        clockSec: Double,
    ): ScalarTrack.Sample {
        val ov = interactive?.overrides?.get(key)
        if (ov != null) {
            val s = ov.sample(clockSec)
            return ScalarTrack.Sample(s.value, s.velocity)
        }
        return track.evaluate(t)
    }

    private fun evaluateCamera(rig: CameraRigCompiled, t: Double): CameraPose {
        val sx = rig.x.evaluate(t)
        val sy = rig.y.evaluate(t)
        val sz = rig.zoom.evaluate(t)
        val sr = rig.rollDeg.evaluate(t)

        var shakeX = 0.0
        var shakeY = 0.0
        var shakeRoll = 0.0
        for (sh in rig.shakes) {
            val dt = t - sh.startSec
            if (dt in 0.0..sh.durationSec) {
                val u = dt / sh.durationSec.coerceAtLeast(1e-4)
                val decay = exp(-4.2 * u) * (1.0 - u)
                val amp = sh.intensity * decay
                shakeX += KineNoise.noise1D(dt * 34.0, sh.seed) * amp
                shakeY += KineNoise.noise1D(dt * 34.0 + 7.1, sh.seed xor 0x1B873593) * amp
                shakeRoll += KineNoise.noise1D(dt * 26.0 + 3.3, sh.seed xor 0x517CC1B7) * (amp * 0.14)
            }
        }
        return CameraPose(
            x = sx.value + shakeX,
            y = sy.value + shakeY,
            zoom = sz.value.coerceIn(0.25, 5.0),
            rollDeg = sr.value + shakeRoll,
            vx = sx.velocity,
            vy = sy.velocity,
        )
    }

    private fun findRouteFollow(segments: List<RouteFollowSegment>, t: Double): RouteFollowSegment? {
        if (segments.isEmpty()) return null
        var active: RouteFollowSegment? = null
        for (seg in segments) {
            if (t >= seg.startSec) active = seg else break
        }
        return active
    }

    private fun evalRouteProgress(seg: RouteFollowSegment, t: Double): Pair<Double, Double> {
        val dt = (t - seg.startSec).coerceAtLeast(0.0)
        val span = seg.toU - seg.fromU
        return when (val c = seg.curve) {
            SegmentCurve.Step -> seg.toU to 0.0
            is SegmentCurve.Ease -> {
                val dur = c.durationSec.coerceAtLeast(1e-6)
                if (dt >= dur) {
                    seg.toU to 0.0
                } else {
                    val norm = (dt / dur).coerceIn(0.0, 1.0)
                    val u = seg.fromU + span * c.ease.value(norm)
                    val du = (span / dur) * c.ease.slope(norm)
                    u to du
                }
            }
            is SegmentCurve.Spring -> {
                val s = c.spring.evaluate(seg.fromU, seg.toU, 0.0, dt)
                s.value to s.velocity
            }
        }
    }
}
