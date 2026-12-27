package com.echoflow.weave.core.motion

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 4th-order Runge-Kutta (RK4) 1D damped harmonic oscillator for unconditionally smooth
 * spring motion even under stiff parameters.
 */
class Rk4Spring(
    var value: Double = 0.0,
    var velocity: Double = 0.0,
    val stiffness: Double = 180.0,
    val damping: Double = 20.0,
    val mass: Double = 1.0,
) {
    fun step(target: Double, dtSec: Double) {
        val dt = dtSec.coerceIn(0.0, 0.05)
        if (dt <= 0.0) return
        val m = mass.coerceAtLeast(0.05)

        fun accel(x: Double, v: Double): Double = ((target - x) * stiffness - v * damping) / m

        val k1x = velocity
        val k1v = accel(value, velocity)

        val k2x = velocity + 0.5 * dt * k1v
        val k2v = accel(value + 0.5 * dt * k1x, k2x)

        val k3x = velocity + 0.5 * dt * k2v
        val k3v = accel(value + 0.5 * dt * k2x, k3x)

        val k4x = velocity + dt * k3v
        val k4v = accel(value + dt * k3x, k4x)

        value += (dt / 6.0) * (k1x + 2.0 * k2x + 2.0 * k3x + k4x)
        velocity += (dt / 6.0) * (k1v + 2.0 * k2v + 2.0 * k3v + k4v)

        if (abs(target - value) < 1e-4 && abs(velocity) < 1e-4) {
            value = target
            velocity = 0.0
        }
    }
}

/** Live dynamic state of a simulated [BodyMark]. */
data class SimBody(
    val id: String,
    var x: Double,
    var y: Double,
    var vx: Double,
    var vy: Double,
    var r: Double,
    var mass: Double,
    var bounce: Double,
    var fixed: Boolean,
)

/** Transient collision or wall-bounce impact shockwave rendered by DrawScope & optionally sonified. */
data class PhysicsImpact(
    val x: Double,
    val y: Double,
    val intensity: Double,
    val ageSec: Double = 0.0,
    val maxAgeSec: Double = 0.36,
    val bodyRadius: Double = 5.0,
) {
    val progress: Double get() = (ageSec / maxAgeSec.coerceAtLeast(1e-3)).coerceIn(0.0, 1.0)
}

/**
 * Fixed-timestep 120Hz 2D rigid-body, spring-link, wall-bounce, elastic-collision,
 * touch-field, and finger-fling physics engine for interactive Weave `Canvas` scenes.
 */
class MotionPhysicsWorld {
    private val bodies = LinkedHashMap<String, SimBody>()
    private val bodyChains = LinkedHashMap<String, List<MotionScene.Companion.GroupTransform>>()
    private val groupedFields = java.util.IdentityHashMap<FieldMark, FieldMark>()
    private val impacts = ArrayList<PhysicsImpact>()
    private val pendingImpacts = ArrayList<PhysicsImpact>()
    private var accumulator = 0.0

    var grabbedBodyId: String? = null
        private set
    private var grabVx = 0.0
    private var grabVy = 0.0

    companion object {
        const val FIXED_DT = 1.0 / 120.0
        /** 6 substeps at 120Hz covers the full 50ms frame clamp (20fps) without falling behind. */
        const val MAX_SUBSTEPS = 6
        const val MAX_SPEED = 240.0
        const val MAX_IMPACTS = 16
        const val IMPACT_SPEED_THRESHOLD = 14.0
    }

    fun clear() {
        bodies.clear()
        bodyChains.clear()
        groupedFields.clear()
        impacts.clear()
        pendingImpacts.clear()
        accumulator = 0.0
        grabbedBodyId = null
        grabVx = 0.0
        grabVy = 0.0
    }

    fun activeImpacts(): List<PhysicsImpact> = impacts.toList()

    /** Drains impacts spawned since the last call (used for haptic & pentatonic collision audio). */
    fun drainNewImpacts(): List<PhysicsImpact> {
        if (pendingImpacts.isEmpty()) return emptyList()
        val out = pendingImpacts.toList()
        pendingImpacts.clear()
        return out
    }

    private fun recordImpact(x: Double, y: Double, speed: Double, bodyRadius: Double = 5.0) {
        if (speed < IMPACT_SPEED_THRESHOLD) return
        val intensity = ((speed - IMPACT_SPEED_THRESHOLD) / 90.0).coerceIn(0.25, 1.0)
        val imp = PhysicsImpact(x = x, y = y, intensity = intensity, ageSec = 0.0, bodyRadius = bodyRadius)
        if (impacts.size >= MAX_IMPACTS) impacts.removeAt(0)
        impacts += imp
        if (pendingImpacts.size >= MAX_IMPACTS) pendingImpacts.removeAt(0)
        pendingImpacts += imp
    }

    fun bodyState(id: String): SimBody? = bodies[id]

    fun allBodies(): Collection<SimBody> = bodies.values

    /** Syncs world bodies with the current frame's [BodyMark] declarations in world coordinates, preserving live motion. */
    fun sync(marks: List<MotionMark>) {
        val seen = HashSet<String>()
        groupedFields.clear()
        fun collect(list: List<MotionMark>, chain: List<MotionScene.Companion.GroupTransform>) {
            for (m in list) {
                when (m) {
                    is FieldMark -> if (chain.isNotEmpty()) {
                        val wp = MotionScene.applyChain(Vec2(m.x, m.y), chain)
                        val ws = MotionScene.chainScale(chain)
                        groupedFields[m] = m.copy(x = wp.x, y = wp.y, radius = m.radius * ws)
                    }
                    is BodyMark -> {
                        seen += m.id
                        bodyChains[m.id] = chain
                        val worldPos = MotionScene.applyChain(Vec2(m.x, m.y), chain)
                        val worldScale = MotionScene.chainScale(chain)
                        val worldR = m.r * worldScale
                        val existing = bodies[m.id]
                        if (existing == null) {
                            val rotRad = Math.toRadians(MotionScene.chainRotateDeg(chain))
                            val wvx = (m.vx * kotlin.math.cos(rotRad) - m.vy * kotlin.math.sin(rotRad)) * worldScale
                            val wvy = (m.vx * kotlin.math.sin(rotRad) + m.vy * kotlin.math.cos(rotRad)) * worldScale
                            bodies[m.id] = SimBody(
                                id = m.id,
                                x = worldPos.x,
                                y = worldPos.y,
                                vx = wvx,
                                vy = wvy,
                                r = worldR,
                                mass = m.mass,
                                bounce = m.bounce,
                                fixed = m.fixed,
                            )
                        } else {
                            existing.r = worldR
                            existing.mass = m.mass
                            existing.bounce = m.bounce
                            existing.fixed = m.fixed
                            if (m.fixed) {
                                existing.x = worldPos.x
                                existing.y = worldPos.y
                                existing.vx = 0.0
                                existing.vy = 0.0
                            }
                        }
                    }
                    is GroupMark -> collect(m.children, chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate))
                    else -> Unit
                }
            }
        }
        collect(marks, emptyList())
        bodies.keys.retainAll(seen)
        bodyChains.keys.retainAll(seen)
        if (grabbedBodyId != null && grabbedBodyId !in bodies) grabbedBodyId = null
    }

    /** Finds the closest dynamic body within [hitRadius] view units of [viewPos]. */
    fun hitTest(viewPos: Vec2, minHitRadius: Double = 7.0): SimBody? {
        var best: SimBody? = null
        var bestDist = Double.POSITIVE_INFINITY
        for (b in bodies.values) {
            if (b.fixed) continue
            val d = hypot(viewPos.x - b.x, viewPos.y - b.y)
            val rad = max(b.r * 1.35, minHitRadius)
            if (d <= rad && d < bestDist) {
                best = b
                bestDist = d
            }
        }
        return best
    }

    /** Grabs a body under the user's finger. */
    fun grabBody(id: String, viewPos: Vec2): Boolean {
        val b = bodies[id] ?: return false
        if (b.fixed) return false
        grabbedBodyId = id
        b.x = viewPos.x
        b.y = viewPos.y
        b.vx = 0.0
        b.vy = 0.0
        grabVx = 0.0
        grabVy = 0.0
        return true
    }

    /** Moves the currently grabbed body and estimates its fling velocity. */
    fun moveGrabbed(viewPos: Vec2, dtSec: Double, view: ViewBox) {
        val id = grabbedBodyId ?: return
        val b = bodies[id] ?: return
        val minX = view.x + b.r
        val maxX = view.x + view.w - b.r
        val minY = view.y + b.r
        val maxY = view.y + view.h - b.r
        val clampedX = if (minX <= maxX) viewPos.x.coerceIn(minX, maxX) else view.center.x
        val clampedY = if (minY <= maxY) viewPos.y.coerceIn(minY, maxY) else view.center.y
        val dt = dtSec.coerceAtLeast(1.0 / 240.0)
        val instVx = (clampedX - b.x) / dt
        val instVy = (clampedY - b.y) / dt
        // Exponential smoothing for crisp, jitter-free fling handoff
        grabVx = grabVx * 0.55 + instVx * 0.45
        grabVy = grabVy * 0.55 + instVy * 0.45
        b.x = clampedX
        b.y = clampedY
        b.vx = 0.0
        b.vy = 0.0
    }

    /** Releases the grabbed body, handing off estimated fling velocity into the physics world. */
    fun releaseGrabbed(overrideVelocity: Vec2? = null) {
        val id = grabbedBodyId ?: return
        val b = bodies[id]
        grabbedBodyId = null
        if (b != null && !b.fixed) {
            val rawVx = overrideVelocity?.x ?: grabVx
            val rawVy = overrideVelocity?.y ?: grabVy
            val spd = hypot(rawVx, rawVy)
            if (spd > MAX_SPEED) {
                val k = MAX_SPEED / spd
                b.vx = rawVx * k
                b.vy = rawVy * k
            } else {
                b.vx = rawVx
                b.vy = rawVy
            }
        }
        grabVx = 0.0
        grabVy = 0.0
    }

    /** Advances the simulation by [dtSec] using fixed 120Hz substeps (with optional 2D tilt [gravityX]). */
    fun step(
        dtSec: Double,
        view: ViewBox,
        gravity: Double,
        links: List<SpringLinkMark>,
        fields: List<FieldMark>,
        anchors: Map<String, Vec2> = emptyMap(),
        touchPos: Vec2? = null,
        gravityX: Double = 0.0,
    ) {
        if (dtSec <= 0.0) return
        val maxFrameDt = FIXED_DT * MAX_SUBSTEPS
        val clampedDt = dtSec.coerceAtMost(maxFrameDt)

        // Age and prune existing shockwaves independently of body simulation so rings expire even if all bodies are removed
        if (impacts.isNotEmpty()) {
            val iter = impacts.listIterator()
            while (iter.hasNext()) {
                val imp = iter.next()
                val nextAge = imp.ageSec + clampedDt
                if (nextAge >= imp.maxAgeSec) iter.remove() else iter.set(imp.copy(ageSec = nextAge))
            }
        }

        if (bodies.isEmpty()) return
        accumulator = (accumulator + clampedDt).coerceAtMost(maxFrameDt)
        var steps = 0
        while (accumulator >= FIXED_DT && steps < MAX_SUBSTEPS) {
            substep(FIXED_DT, view, gravityX, gravity, links, fields, anchors, touchPos)
            accumulator -= FIXED_DT
            steps++
        }
    }

    private fun substep(
        dt: Double,
        view: ViewBox,
        gravityX: Double,
        gravityY: Double,
        links: List<SpringLinkMark>,
        fields: List<FieldMark>,
        anchors: Map<String, Vec2>,
        touchPos: Vec2?,
    ) {
        val list = bodies.values.toList()
        val fx = DoubleArray(list.size)
        val fy = DoubleArray(list.size)
        val idxById = HashMap<String, Int>(list.size)
        for (i in list.indices) idxById[list[i].id] = i

        // 1. 2D Gravity (supports phone tilt vector) + Force Fields
        for (i in list.indices) {
            val b = list[i]
            if (b.fixed || b.id == grabbedBodyId) continue
            fx[i] += gravityX * b.mass
            fy[i] += gravityY * b.mass
            for (rawField in fields) {
                val field = groupedFields[rawField] ?: rawField
                val fPos = if (field.touch && touchPos != null) touchPos else Vec2(field.x, field.y)
                val fVec = fieldForce(field, fPos, Vec2(b.x, b.y))
                fx[i] += fVec.x * b.mass
                fy[i] += fVec.y * b.mass
            }
        }

        // 2. Spring links (Hooke's law + axial damping)
        for (link in links) {
            val iA = idxById[link.from]
            val iB = idxById[link.to]
            val posA = when {
                iA != null -> Vec2(list[iA].x, list[iA].y)
                anchors[link.from] != null -> anchors[link.from]!!
                else -> continue
            }
            val posB = when {
                iB != null -> Vec2(list[iB].x, list[iB].y)
                anchors[link.to] != null -> anchors[link.to]!!
                else -> continue
            }
            val velA = if (iA != null) Vec2(list[iA].vx, list[iA].vy) else Vec2(0.0, 0.0)
            val velB = if (iB != null) Vec2(list[iB].vx, list[iB].vy) else Vec2(0.0, 0.0)

            val dx = posB.x - posA.x
            val dy = posB.y - posA.y
            val dist = hypot(dx, dy).coerceAtLeast(1e-4)
            val nx = dx / dist
            val ny = dy / dist
            val stretch = dist - link.rest
            val relV = (velB.x - velA.x) * nx + (velB.y - velA.y) * ny
            val mag = link.stiffness * stretch + link.damping * relV
            val sx = mag * nx
            val sy = mag * ny

            if (iA != null && !list[iA].fixed && list[iA].id != grabbedBodyId) {
                fx[iA] += sx
                fy[iA] += sy
            }
            if (iB != null && !list[iB].fixed && list[iB].id != grabbedBodyId) {
                fx[iB] -= sx
                fy[iB] -= sy
            }
        }

        // 3. Semi-implicit Euler integration + wall bounce
        val drag = 0.9985
        for (i in list.indices) {
            val b = list[i]
            if (b.fixed || b.id == grabbedBodyId) continue
            val invM = 1.0 / b.mass.coerceAtLeast(0.05)
            b.vx = (b.vx + fx[i] * invM * dt) * drag
            b.vy = (b.vy + fy[i] * invM * dt) * drag

            // Clamp runaway speeds
            val spd = hypot(b.vx, b.vy)
            if (spd > MAX_SPEED) {
                val k = MAX_SPEED / spd
                b.vx *= k
                b.vy *= k
            }

            b.x += b.vx * dt
            b.y += b.vy * dt
            clampToWalls(b, view, reflectVelocity = true)
        }

        // 4. Pairwise circle-circle elastic collisions
        for (i in list.indices) {
            for (j in i + 1 until list.size) {
                val a = list[i]
                val b = list[j]
                val aStatic = a.fixed || a.id == grabbedBodyId
                val bStatic = b.fixed || b.id == grabbedBodyId
                if (aStatic && bStatic) continue

                val dx = b.x - a.x
                val dy = b.y - a.y
                val minDist = a.r + b.r
                val distSq = dx * dx + dy * dy
                if (distSq >= minDist * minDist) continue

                val (dist, nx, ny) = if (distSq < 1e-8) {
                    // Deterministic nonzero separation axis when two bodies coincide exactly
                    val angle = ((i * 31 + j * 17) % 8) * (kotlin.math.PI / 4.0)
                    Triple(0.0, kotlin.math.cos(angle), kotlin.math.sin(angle))
                } else {
                    val d = hypot(dx, dy)
                    Triple(d, dx / d, dy / d)
                }
                val overlap = minDist - dist

                val invMA = if (aStatic) 0.0 else 1.0 / a.mass
                val invMB = if (bStatic) 0.0 else 1.0 / b.mass
                val invSum = invMA + invMB
                if (invSum <= 0.0) continue

                // Positional correction
                a.x -= nx * overlap * (invMA / invSum)
                a.y -= ny * overlap * (invMA / invSum)
                b.x += nx * overlap * (invMB / invSum)
                b.y += ny * overlap * (invMB / invSum)

                // Re-enforce wall bounds so collision separation never pushes bodies outside the view
                if (!aStatic) clampToWalls(a, view, reflectVelocity = false)
                if (!bStatic) clampToWalls(b, view, reflectVelocity = false)

                // Velocity impulse along collision normal
                val rvx = b.vx - a.vx
                val rvy = b.vy - a.vy
                val velAlongNormal = rvx * nx + rvy * ny
                if (velAlongNormal > 0.0) continue

                val e = min(a.bounce, b.bounce)
                val impulse = -(1.0 + e) * velAlongNormal / invSum
                a.vx -= impulse * invMA * nx
                a.vy -= impulse * invMA * ny
                b.vx += impulse * invMB * nx
                b.vy += impulse * invMB * ny
                recordImpact(a.x + nx * a.r, a.y + ny * a.r, abs(velAlongNormal), bodyRadius = (a.r + b.r) * 0.5)
            }
        }
    }

    private fun clampToWalls(b: SimBody, view: ViewBox, reflectVelocity: Boolean) {
        val minX = view.x + b.r
        val maxX = view.x + view.w - b.r
        val minY = view.y + b.r
        val maxY = view.y + view.h - b.r
        if (minX > maxX) {
            b.x = view.center.x
            if (reflectVelocity) b.vx = 0.0
        } else if (b.x < minX) {
            b.x = minX
            if (reflectVelocity && b.vx < 0) {
                recordImpact(view.x, b.y, abs(b.vx), bodyRadius = b.r)
                b.vx = -b.vx * b.bounce
            }
        } else if (b.x > maxX) {
            b.x = maxX
            if (reflectVelocity && b.vx > 0) {
                recordImpact(view.x + view.w, b.y, abs(b.vx), bodyRadius = b.r)
                b.vx = -b.vx * b.bounce
            }
        }
        if (minY > maxY) {
            b.y = view.center.y
            if (reflectVelocity) b.vy = 0.0
        } else if (b.y < minY) {
            b.y = minY
            if (reflectVelocity && b.vy < 0) {
                recordImpact(b.x, view.y, abs(b.vy), bodyRadius = b.r)
                b.vy = -b.vy * b.bounce
            }
        } else if (b.y > maxY) {
            b.y = maxY
            if (reflectVelocity && b.vy > 0) {
                recordImpact(b.x, view.y + view.h, abs(b.vy), bodyRadius = b.r)
                b.vy = -b.vy * b.bounce
            }
        }
    }

    /** Returns updated marks with live simulated positions converted back into each body's local group space. */
    fun applyToMarks(marks: List<MotionMark>): List<MotionMark> = applyWithChain(marks, emptyList())

    private fun applyWithChain(marks: List<MotionMark>, chain: List<MotionScene.Companion.GroupTransform>): List<MotionMark> = marks.map { m ->
        when (m) {
            is BodyMark -> {
                val s = bodies[m.id]
                if (s != null) {
                    val local = MotionScene.inverseChain(Vec2(s.x, s.y), chain)
                    m.copy(x = local.x, y = local.y, vx = s.vx, vy = s.vy)
                } else m
            }
            is GroupMark -> {
                val nextChain = chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate)
                m.copy(children = applyWithChain(m.children, nextChain))
            }
            else -> m
        }
    }
}

/** Shared force-field calculation used by both [MotionPhysicsWorld] and [MotionParticlesEngine]. */
fun fieldForce(field: FieldMark, origin: Vec2, point: Vec2): Vec2 {
    val dx = origin.x - point.x
    val dy = origin.y - point.y
    val dist = hypot(dx, dy)
    if (dist < 0.5 || dist > field.radius) return Vec2(0.0, 0.0)
    val falloff = 1.0 - (dist / field.radius)
    val nx = dx / dist
    val ny = dy / dist
    val mag = field.strength * falloff
    return when (field.mode) {
        "attract" -> Vec2(nx * mag, ny * mag)
        "repel" -> Vec2(-nx * mag, -ny * mag)
        "swirl" -> Vec2((-ny * 0.85 + nx * 0.25) * mag, (nx * 0.85 + ny * 0.25) * mag)
        "turbulence" -> {
            val angle = kotlin.math.sin(point.x * 0.19) * kotlin.math.cos(point.y * 0.19) * kotlin.math.PI * 2.0
            Vec2(kotlin.math.cos(angle) * mag, kotlin.math.sin(angle) * mag)
        }
        else -> Vec2(nx * mag, ny * mag)
    }
}
