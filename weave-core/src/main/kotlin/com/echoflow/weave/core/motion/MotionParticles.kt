package com.echoflow.weave.core.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Live rendered particle dot. */
data class ParticleDot(
    var x: Double,
    var y: Double,
    var vx: Double,
    var vy: Double,
    var age: Double,
    val life: Double,
    val gravity: Double,
    val r: Double,
    val tone: String,
    val opacity: Double = 1.0,
) {
    val alpha: Double get() = ((1.0 - (age / life.coerceAtLeast(0.05))).coerceIn(0.0, 1.0) * opacity).coerceIn(0.0, 1.0)
}

/** Motion ribbon recorded behind moving `circle(trail: N)` or `body(trail: N)` marks. */
data class TrailRibbon(
    val id: String,
    val points: List<Vec2>,
    val tone: String,
    val radius: Double,
    val opacity: Double = 1.0,
)

/** Animated packet/pulse traveling along a `flow` or `connect(flow: true)`. */
data class FlowDot(
    val x: Double,
    val y: Double,
    val r: Double,
    val tone: String,
    val alpha: Double,
)

/**
 * Deterministic 120fps particle emitter, motion-trail ring buffer, and connector flow pulse engine.
 */
class MotionParticlesEngine(seed: Long = 0x5EED1234L) {
    private val particles = ArrayList<ParticleDot>(128)
    private val emitCarry = HashMap<String, Double>()
    private val trails = LinkedHashMap<String, ArrayDeque<Vec2>>()
    private var rngState: Long = seed

    companion object {
        const val MAX_PARTICLES = 320
    }

    fun clear() {
        particles.clear()
        emitCarry.clear()
        trails.clear()
    }

    fun activeParticles(): List<ParticleDot> = particles

    fun activeTrails(marks: List<MotionMark>): List<TrailRibbon> {
        val out = ArrayList<TrailRibbon>()
        fun walk(list: List<MotionMark>, prefix: String, parentOpacity: Double, chain: List<MotionScene.Companion.GroupTransform>) {
            for ((idx, m) in list.withIndex()) {
                val effOpacity = (m.opacity * parentOpacity).coerceIn(0.0, 1.0)
                if (effOpacity <= 0.01) continue
                val worldScale = MotionScene.chainScale(chain)
                when (m) {
                    is CircleMark -> if (m.trail > 0) {
                        val key = m.id ?: "$prefix/circle#$idx"
                        val q = trails[key]
                        if (q != null && q.size >= 2) {
                            out += TrailRibbon(key, q.toList(), m.fill ?: m.stroke ?: "primary", m.r * worldScale * 0.7, effOpacity)
                        }
                    }
                    is BodyMark -> if (m.trail > 0) {
                        val q = trails[m.id]
                        if (q != null && q.size >= 2) {
                            out += TrailRibbon(m.id, q.toList(), m.fill, m.r * worldScale * 0.65, effOpacity)
                        }
                    }
                    is GroupMark -> walk(
                        m.children,
                        "$prefix/g#${m.id ?: idx}",
                        effOpacity,
                        chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate),
                    )
                    else -> Unit
                }
            }
        }
        walk(marks, "", 1.0, emptyList())
        return out
    }

    /** Steps particle emission, field forces, particle lifetimes, and motion trails forward by [dtSec]. */
    fun step(
        dtSec: Double,
        marks: List<MotionMark>,
        fields: List<FieldMark>,
        touchPos: Vec2? = null,
    ) {
        val dt = dtSec.coerceIn(0.0, 0.05)
        if (dt <= 0.0) return

        // Map grouped FieldMarks to world coordinates so grouped fields pull in world space
        val worldFieldByOrig = java.util.IdentityHashMap<FieldMark, FieldMark>()
        fun mapFields(list: List<MotionMark>, chain: List<MotionScene.Companion.GroupTransform>) {
            for (m in list) {
                when (m) {
                    is FieldMark -> if (chain.isNotEmpty()) {
                        val wp = MotionScene.applyChain(Vec2(m.x, m.y), chain)
                        val ws = MotionScene.chainScale(chain)
                        worldFieldByOrig[m] = m.copy(x = wp.x, y = wp.y, radius = m.radius * ws)
                    }
                    is GroupMark -> mapFields(
                        m.children,
                        chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate),
                    )
                    else -> Unit
                }
            }
        }
        mapFields(marks, emptyList())
        val effectiveFields = fields.map { worldFieldByOrig[it] ?: it }

        // 1. Update trails (in world coordinates with unique hierarchical keys, honoring opacity)
        val seenTrails = HashSet<String>()
        fun recordTrails(list: List<MotionMark>, prefix: String, parentOpacity: Double, chain: List<MotionScene.Companion.GroupTransform>) {
            for ((idx, m) in list.withIndex()) {
                val effOpacity = (m.opacity * parentOpacity).coerceIn(0.0, 1.0)
                if (effOpacity <= 0.01) continue
                when (m) {
                    is CircleMark -> if (m.trail > 0) {
                        val key = m.id ?: "$prefix/circle#$idx"
                        seenTrails += key
                        pushTrail(key, MotionScene.applyChain(Vec2(m.x, m.y), chain), m.trail)
                    }
                    is BodyMark -> if (m.trail > 0) {
                        seenTrails += m.id
                        pushTrail(m.id, MotionScene.applyChain(Vec2(m.x, m.y), chain), m.trail)
                    }
                    is GroupMark -> recordTrails(
                        m.children,
                        "$prefix/g#${m.id ?: idx}",
                        effOpacity,
                        chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate),
                    )
                    else -> Unit
                }
            }
        }
        recordTrails(marks, "", 1.0, emptyList())
        trails.keys.retainAll(seenTrails)

        // 2. Emit new particles (in world coordinates, respecting parent/mark opacity & unique hierarchical keys)
        fun emitFrom(list: List<MotionMark>, prefix: String, parentOpacity: Double, chain: List<MotionScene.Companion.GroupTransform>) {
            for ((idx, m) in list.withIndex()) {
                val effOpacity = (m.opacity * parentOpacity).coerceIn(0.0, 1.0)
                if (effOpacity <= 0.01) continue
                when (m) {
                    is ParticlesMark -> {
                        val worldOrigin = MotionScene.applyChain(Vec2(m.x, m.y), chain)
                        val worldScale = MotionScene.chainScale(chain)
                        val rotRad = Math.toRadians(MotionScene.chainRotateDeg(chain))
                        val key = m.id ?: "$prefix/emit#$idx@${m.x.toInt()},${m.y.toInt()}"
                        val carry = (emitCarry[key] ?: 0.0) + m.rate * dt
                        val count = carry.toInt()
                        emitCarry[key] = carry - count
                        val spreadRad = m.spreadDeg * PI / 180.0
                        val baseAngle = -PI * 0.5 + rotRad // upward cone rotated by parent group
                        for (i in 0 until count) {
                            if (particles.size >= MAX_PARTICLES) particles.removeAt(0)
                            val angle = baseAngle + (nextRand() - 0.5) * spreadRad
                            val spd = m.speed * worldScale * (0.65 + 0.7 * nextRand())
                            particles += ParticleDot(
                                x = worldOrigin.x,
                                y = worldOrigin.y,
                                vx = cos(angle) * spd,
                                vy = sin(angle) * spd,
                                age = 0.0,
                                life = m.life * (0.8 + 0.4 * nextRand()),
                                gravity = m.gravity * worldScale,
                                r = m.r * worldScale * (0.75 + 0.5 * nextRand()),
                                tone = m.tone,
                                opacity = effOpacity,
                            )
                        }
                    }
                    is GroupMark -> emitFrom(
                        m.children,
                        "$prefix/g#${m.id ?: idx}",
                        effOpacity,
                        chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate),
                    )
                    else -> Unit
                }
            }
        }
        emitFrom(marks, "", 1.0, emptyList())

        // 3. Integrate particles & apply world-space fields
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.age += dt
            if (p.age >= p.life) {
                it.remove()
                continue
            }
            var ax = 0.0
            var ay = p.gravity
            for (f in effectiveFields) {
                val origin = if (f.touch && touchPos != null) touchPos else Vec2(f.x, f.y)
                val force = fieldForce(f, origin, Vec2(p.x, p.y))
                ax += force.x
                ay += force.y
            }
            p.vx = (p.vx + ax * dt) * 0.992
            p.vy = (p.vy + ay * dt) * 0.992
            p.x += p.vx * dt
            p.y += p.vy * dt
        }
    }

    /** Evaluates animated packet pulses along all `flow` marks and `connect(flow: true)` links at [timeSec]. */
    fun evaluateFlows(
        timeSec: Double,
        marks: List<MotionMark>,
        boundsById: Map<String, Bounds>,
    ): List<FlowDot> {
        val out = ArrayList<FlowDot>()
        fun walk(list: List<MotionMark>, parentOpacity: Double, chain: List<MotionScene.Companion.GroupTransform>) {
            for (m in list) {
                val effOpacity = (m.opacity * parentOpacity).coerceIn(0.0, 1.0)
                if (effOpacity <= 0.01) continue
                when (m) {
                    is FlowMark -> {
                        val rawPts = m.path?.let { parsePolylinePath(it) }.orEmpty()
                        if (rawPts.size >= 2) {
                            val worldPts = if (chain.isEmpty()) rawPts else rawPts.map { MotionScene.applyChain(it, chain) }
                            val worldR = m.r * MotionScene.chainScale(chain)
                            emitPolylineFlowDots(out, worldPts, m.count, m.speed, timeSec, worldR, m.tone, effOpacity)
                        } else {
                            val a = m.from?.let { boundsById[it] } ?: continue
                            val b = m.to?.let { boundsById[it] } ?: continue
                            val start = a.edgeToward(b.center, clearance = 1.0)
                            val end = b.edgeToward(a.center, clearance = 1.0)
                            emitFlowDots(out, start, end, curve = 0.0, count = m.count, speed = m.speed, timeSec = timeSec, r = m.r, tone = m.tone, opacity = effOpacity)
                        }
                    }
                    is ConnectMark -> if (m.flow) {
                        val a = boundsById[m.from] ?: continue
                        val b = boundsById[m.to] ?: continue
                        val start = a.edgeToward(b.center, clearance = 1.0)
                        val end = b.edgeToward(a.center, clearance = 1.0)
                        emitFlowDots(out, start, end, curve = m.curve, count = 3, speed = 0.55, timeSec = timeSec, r = 1.5, tone = m.stroke, opacity = effOpacity)
                    }
                    is GroupMark -> walk(
                        m.children,
                        effOpacity,
                        chain + MotionScene.Companion.GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate),
                    )
                    else -> Unit
                }
            }
        }
        walk(marks, 1.0, emptyList())
        return out
    }

    /** Parses SVG path commands (`M/m`, `L/l`, `H/h`, `V/v`, `Q/q`, `C/c`, `Z/z`) into sampled polyline points. */
    private fun parsePolylinePath(d: String): List<Vec2> {
        val tokens = Regex("""[MmLlHhVvQqCcZz]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")
            .findAll(d).map { it.value }.toList()
        val pts = ArrayList<Vec2>()
        var i = 0
        var cmd = 'M'
        var cur = Vec2(0.0, 0.0)
        var start = Vec2(0.0, 0.0)

        fun nextNum(): Double? = tokens.getOrNull(i)?.toDoubleOrNull()?.also { i++ }

        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
                if (cmd == 'Z' || cmd == 'z') {
                    if (pts.isNotEmpty() && (cur - start).length() > 1e-4) {
                        pts += start
                        cur = start
                    }
                }
                continue
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextNum() ?: break
                    val y = nextNum() ?: break
                    cur = if (cmd == 'm') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    start = cur
                    pts += cur
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextNum() ?: break
                    val y = nextNum() ?: break
                    cur = if (cmd == 'l') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    pts += cur
                }
                'H', 'h' -> {
                    val x = nextNum() ?: break
                    cur = if (cmd == 'h') Vec2(cur.x + x, cur.y) else Vec2(x, cur.y)
                    pts += cur
                }
                'V', 'v' -> {
                    val y = nextNum() ?: break
                    cur = if (cmd == 'v') Vec2(cur.x, cur.y + y) else Vec2(cur.x, y)
                    pts += cur
                }
                'Q', 'q' -> {
                    val cx = nextNum() ?: break
                    val cy = nextNum() ?: break
                    val ex = nextNum() ?: break
                    val ey = nextNum() ?: break
                    val c = if (cmd == 'q') Vec2(cur.x + cx, cur.y + cy) else Vec2(cx, cy)
                    val e = if (cmd == 'q') Vec2(cur.x + ex, cur.y + ey) else Vec2(ex, ey)
                    val p0 = cur
                    for (s in 1..8) {
                        pts += quadBezier(p0, c, e, s / 8.0)
                    }
                    cur = e
                }
                'C', 'c' -> {
                    val c1x = nextNum() ?: break
                    val c1y = nextNum() ?: break
                    val c2x = nextNum() ?: break
                    val c2y = nextNum() ?: break
                    val ex = nextNum() ?: break
                    val ey = nextNum() ?: break
                    val p0 = cur
                    val c1 = if (cmd == 'c') Vec2(p0.x + c1x, p0.y + c1y) else Vec2(c1x, c1y)
                    val c2 = if (cmd == 'c') Vec2(p0.x + c2x, p0.y + c2y) else Vec2(c2x, c2y)
                    val e = if (cmd == 'c') Vec2(p0.x + ex, p0.y + ey) else Vec2(ex, ey)
                    for (s in 1..10) {
                        val t = s / 10.0
                        val mt = 1.0 - t
                        val x = mt * mt * mt * p0.x + 3 * mt * mt * t * c1.x + 3 * mt * t * t * c2.x + t * t * t * e.x
                        val y = mt * mt * mt * p0.y + 3 * mt * mt * t * c1.y + 3 * mt * t * t * c2.y + t * t * t * e.y
                        pts += Vec2(x, y)
                    }
                    cur = e
                }
                else -> i++
            }
        }
        return pts
    }

    private fun emitPolylineFlowDots(
        out: MutableList<FlowDot>,
        pts: List<Vec2>,
        count: Int,
        speed: Double,
        timeSec: Double,
        r: Double,
        tone: String,
        opacity: Double,
    ) {
        val segLens = DoubleArray(pts.size - 1) { s -> (pts[s + 1] - pts[s]).length() }
        val total = segLens.sum()
        if (total <= 1e-6) return
        val base = ((timeSec * speed) % 1.0 + 1.0) % 1.0
        for (i in 0 until count) {
            val t = (base + i.toDouble() / count.coerceAtLeast(1)) % 1.0
            var target = t * total
            var pos = pts.last()
            for (s in segLens.indices) {
                if (target <= segLens[s] || s == segLens.lastIndex) {
                    val u = if (segLens[s] > 1e-6) (target / segLens[s]).coerceIn(0.0, 1.0) else 0.0
                    pos = pts[s].lerp(pts[s + 1], u)
                    break
                }
                target -= segLens[s]
            }
            val edgeFade = when {
                t < 0.12 -> t / 0.12
                t > 0.88 -> (1.0 - t) / 0.12
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            out += FlowDot(pos.x, pos.y, r, tone, edgeFade * opacity)
        }
    }

    private fun emitFlowDots(
        out: MutableList<FlowDot>,
        start: Vec2,
        end: Vec2,
        curve: Double,
        count: Int,
        speed: Double,
        timeSec: Double,
        r: Double,
        tone: String,
        opacity: Double,
    ) {
        val mid = Vec2((start.x + end.x) * 0.5, (start.y + end.y) * 0.5)
        val dir = (end - start).normalized()
        val normal = Vec2(-dir.y, dir.x)
        val ctrl = mid + normal * curve
        val base = ((timeSec * speed) % 1.0 + 1.0) % 1.0
        for (i in 0 until count) {
            val t = (base + i.toDouble() / count.coerceAtLeast(1)) % 1.0
            val pos = quadBezier(start, ctrl, end, t)
            // Soft fade in/out near connector endpoints
            val edgeFade = when {
                t < 0.12 -> t / 0.12
                t > 0.88 -> (1.0 - t) / 0.12
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            out += FlowDot(pos.x, pos.y, r, tone, edgeFade * opacity)
        }
    }

    private fun pushTrail(key: String, pos: Vec2, maxLen: Int) {
        val q = trails.getOrPut(key) { ArrayDeque(maxLen) }
        val last = q.lastOrNull()
        if (last != null && (pos - last).length() < 0.25) return
        q.addLast(pos)
        while (q.size > maxLen) q.removeFirst()
    }

    private fun nextRand(): Double {
        rngState = (rngState * 6364136223846793005L + 1442695040888963407L)
        val bits = (rngState ushr 11) and ((1L shl 53) - 1L)
        return bits.toDouble() / (1L shl 53).toDouble()
    }
}

/** Evaluates a quadratic Bezier curve `B(t)` for `t in [0, 1]`. */
fun quadBezier(p0: Vec2, p1: Vec2, p2: Vec2, t: Double): Vec2 {
    val u = 1.0 - t
    return Vec2(
        u * u * p0.x + 2.0 * u * t * p1.x + t * t * p2.x,
        u * u * p0.y + 2.0 * u * t * p1.y + t * t * p2.y,
    )
}
