package com.echoflow.kine.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Uniform arc-length resampled vector contour (`N` points around local origin `(0, 0)`).
 *
 * Inspired by Bloodmotion's contour-aligned morphing (`kit.js`) and Bloodshot's `ShapePath`:
 * any two shapes (circle, star, rounded rect, heart, shield, bolt, blob, or SVG path) can
 * morph smoothly into each other with optimal circular vertex alignment (zero inside-out
 * twisting) and optional directional vertex **trail lag** so corners ripple organically.
 */
class KineContour(
    val xs: DoubleArray,
    val ys: DoubleArray,
    val closed: Boolean = true,
) {
    val size: Int get() = xs.size

    fun centroid(): Vec2 {
        if (size == 0) return Vec2.ZERO
        var sx = 0.0
        var sy = 0.0
        for (i in 0 until size) {
            sx += xs[i]
            sy += ys[i]
        }
        return Vec2(sx / size, sy / size)
    }

    /**
     * Find the circular rotation of [target] that minimizes total squared vertex travel from `this`,
     * preventing morphs from twisting or inverting.
     */
    fun alignTarget(target: KineContour): KineContour {
        if (!closed || !target.closed || size != target.size || size == 0) return target
        val n = size
        var bestDist = Double.POSITIVE_INFINITY
        var bestOff = 0
        var bestReversed = false

        // Score all candidate offsets; use exact step=1 for small contours, coarse+refine for large ones
        val offStep = if (n <= 32) 1 else 2
        val vtxStep = if (n <= 32) 1 else 2

        fun score(rev: Boolean, off: Int, stride: Int): Double {
            var sum = 0.0
            var i = 0
            while (i < n) {
                val j = if (!rev) (i + off) % n else ((n - 1 - i) + off) % n
                val dx = xs[i] - target.xs[j]
                val dy = ys[i] - target.ys[j]
                sum += dx * dx + dy * dy
                i += stride
            }
            return sum
        }

        for (rev in booleanArrayOf(false, true)) {
            var off = 0
            while (off < n) {
                val sum = score(rev, off, vtxStep)
                if (sum < bestDist) {
                    bestDist = sum
                    bestOff = off
                    bestReversed = rev
                }
                off += offStep
            }
        }
        // Refine +/- 2 offsets around best with full vertex scoring for both windings
        if (offStep > 1 || vtxStep > 1) {
            val seedOff = bestOff
            bestDist = Double.POSITIVE_INFINITY
            for (rev in booleanArrayOf(false, true)) {
                for (delta in -2..2) {
                    val cand = ((seedOff + delta) % n + n) % n
                    val exact = score(rev, cand, 1)
                    if (exact < bestDist) {
                        bestDist = exact
                        bestOff = cand
                        bestReversed = rev
                    }
                }
            }
        }
        val outX = DoubleArray(n)
        val outY = DoubleArray(n)
        for (i in 0 until n) {
            val j = if (!bestReversed) (i + bestOff) % n else ((n - 1 - i) + bestOff) % n
            outX[i] = target.xs[j]
            outY[i] = target.ys[j]
        }
        return KineContour(outX, outY, target.closed)
    }

    /**
     * Morph between `this` and [alignedTarget] at raw progress [progress] in `[0, 1]` using [ease],
     * with optional directional vertex [trail] lag in `[0, 0.7]` (vertices along the leading angle
     * [trailAngleRad] arrive first while trailing vertices catch up like liquid motion graphics).
     */
    fun morphTo(
        alignedTarget: KineContour,
        progress: Double,
        ease: KineEase,
        trail: Double = 0.0,
        trailAngleRad: Double = 0.6,
    ): KineContour {
        val n = min(size, alignedTarget.size)
        if (n == 0) return this
        val p = progress.coerceIn(0.0, 1.0)
        if (p <= 0.0) return this
        if (p >= 1.0) return alignedTarget

        val f = trail.coerceIn(0.0, 0.7)
        val outX = DoubleArray(n)
        val outY = DoubleArray(n)

        if (f < 1e-4) {
            val e = ease.value(p)
            for (i in 0 until n) {
                outX[i] = xs[i] + (alignedTarget.xs[i] - xs[i]) * e
                outY[i] = ys[i] + (alignedTarget.ys[i] - ys[i]) * e
            }
            return KineContour(outX, outY, closed || alignedTarget.closed)
        }

        // Compute directional projection range across vertices for organic wave lag
        val dirX = cos(trailAngleRad)
        val dirY = sin(trailAngleRad)
        var minProj = Double.POSITIVE_INFINITY
        var maxProj = Double.NEGATIVE_INFINITY
        val projs = DoubleArray(n)
        for (i in 0 until n) {
            val mx = 0.5 * (xs[i] + alignedTarget.xs[i])
            val my = 0.5 * (ys[i] + alignedTarget.ys[i])
            val pr = mx * dirX + my * dirY
            projs[i] = pr
            if (pr < minProj) minProj = pr
            if (pr > maxProj) maxProj = pr
        }
        val span = (maxProj - minProj).coerceAtLeast(1e-6)
        val invWindow = 1.0 / (1.0 - f)

        for (i in 0 until n) {
            val delay = ((projs[i] - minProj) / span) * f
            val localU = ((p - delay) * invWindow).coerceIn(0.0, 1.0)
            val e = ease.value(localU)
            outX[i] = xs[i] + (alignedTarget.xs[i] - xs[i]) * e
            outY[i] = ys[i] + (alignedTarget.ys[i] - ys[i]) * e
        }
        return KineContour(outX, outY, closed || alignedTarget.closed)
    }

    companion object {
        const val DEFAULT_POINTS = 128

        /** Resample an arbitrary polyline into [count] uniform arc-length vertices. */
        fun resample(points: List<Vec2>, closed: Boolean = true, count: Int = DEFAULT_POINTS): KineContour {
            if (points.isEmpty()) {
                return KineContour(DoubleArray(count), DoubleArray(count), closed)
            }
            if (points.size == 1) {
                val p = points[0]
                return KineContour(DoubleArray(count) { p.x }, DoubleArray(count) { p.y }, closed)
            }
            val segs = if (closed) points.size else points.size - 1
            val cum = DoubleArray(segs + 1)
            var total = 0.0
            for (i in 0 until segs) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                total += hypot(b.x - a.x, b.y - a.y)
                cum[i + 1] = total
            }
            if (total < 1e-9) {
                val p = points[0]
                return KineContour(DoubleArray(count) { p.x }, DoubleArray(count) { p.y }, closed)
            }
            val xs = DoubleArray(count)
            val ys = DoubleArray(count)
            val denom = if (closed) count.toDouble() else (count - 1).coerceAtLeast(1).toDouble()
            var segIdx = 0
            for (k in 0 until count) {
                val target = (k.toDouble() / denom) * total
                while (segIdx + 1 < segs && cum[segIdx + 1] < target) segIdx++
                val d0 = cum[segIdx]
                val d1 = cum[segIdx + 1]
                val t = if (d1 > d0 + 1e-9) ((target - d0) / (d1 - d0)).coerceIn(0.0, 1.0) else 0.0
                val a = points[segIdx]
                val b = points[(segIdx + 1) % points.size]
                xs[k] = a.x + (b.x - a.x) * t
                ys[k] = a.y + (b.y - a.y) * t
            }
            return KineContour(xs, ys, closed)
        }
    }
}

/**
 * Rich parametric vector shape library for KINE (`circle`, `star`, `rect`, `pill`, `polygon`,
 * `heart`, `shield`, `bolt`, `spark`, `diamond`, `arrow`, `cross`, `blob`, `wave`, `path(...)`).
 */
object KineShapes {

    /**
     * Parse a declarative shape descriptor such as:
     * - `"circle(r: 72)"` or `"circle(72)"`
     * - `"rect(w: 160, h: 96, r: 22)"`
     * - `"pill(180, 56)"`
     * - `"star(points: 5, r: 80, inner: 36)"`
     * - `"polygon(sides: 6, r: 74)"`
     * - `"heart(r: 70)"` / `"shield(r: 76)"` / `"bolt(r: 78)"` / `"spark(r: 80)"`
     * - `"diamond(w: 120, h: 160)"` / `"arrow(w: 140, h: 90)"` / `"cross(r: 70, thick: 22)"`
     * - `"blob(r: 72, lobes: 5, seed: 3)"` / `"wave(w: 280, amp: 24, freq: 2)"`
     * - `"path(M 0 -60 L 52 30 L -52 30 Z)"`
     */
    fun parse(spec: String, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val trimmed = spec.trim()
        val paren = trimmed.indexOf('(')
        val kind = if (paren >= 0) trimmed.substring(0, paren).trim().lowercase() else trimmed.lowercase()
        val inner = if (paren >= 0 && trimmed.endsWith(")")) {
            trimmed.substring(paren + 1, trimmed.length - 1).trim()
        } else {
            ""
        }

        if (kind == "path" || trimmed.startsWith("M ", ignoreCase = true) || trimmed.startsWith("M", ignoreCase = false)) {
            val d = if (kind == "path") inner.trim('"', '\'') else trimmed
            return fromSvgPath(d, count)
        }

        val named = HashMap<String, Double>()
        val positional = ArrayList<Double>()
        if (inner.isNotEmpty()) {
            for (part in inner.split(',')) {
                val p = part.trim()
                val colon = p.indexOf(':')
                if (colon >= 0) {
                    val k = p.substring(0, colon).trim().lowercase()
                    val v = p.substring(colon + 1).trim().toDoubleOrNull()
                    if (v != null) named[k] = v
                } else {
                    val v = p.toDoubleOrNull()
                    if (v != null) positional += v
                }
            }
        }
        fun num(key: String, posIdx: Int, default: Double): Double =
            named[key] ?: positional.getOrNull(posIdx) ?: default

        return when (kind) {
            "circle", "dot", "orb" -> ellipse(num("r", 0, 60.0), num("r", 0, 60.0), count)
            "ellipse", "oval" -> ellipse(num("rx", 0, num("w", 0, 120.0) * 0.5), num("ry", 1, num("h", 1, 80.0) * 0.5), count)
            "rect", "box", "square" -> roundedRect(
                w = num("w", 0, 140.0),
                h = num("h", 1, num("w", 0, 140.0)),
                r = num("r", 2, 16.0),
                count = count,
            )
            "pill", "capsule" -> {
                val w = num("w", 0, 180.0)
                val h = num("h", 1, 56.0)
                roundedRect(w, h, min(w, h) * 0.5, count)
            }
            "polygon", "poly", "hex", "hexagon", "triangle" -> {
                val defaultSides = when (kind) {
                    "triangle" -> 3.0
                    "hex", "hexagon" -> 6.0
                    else -> 6.0
                }
                polygon(
                    sides = num("sides", 0, defaultSides).toInt().coerceIn(3, 24),
                    r = num("r", 1, 70.0),
                    count = count,
                )
            }
            "star" -> star(
                points = num("points", 0, 5.0).toInt().coerceIn(3, 24),
                outerR = num("r", 1, 76.0),
                innerR = num("inner", 2, num("r", 1, 76.0) * 0.46),
                count = count,
            )
            "spark", "sparkle", "burst" -> star(
                points = num("points", 0, 4.0).toInt().coerceIn(4, 16),
                outerR = num("r", 1, 80.0),
                innerR = num("inner", 2, num("r", 1, 80.0) * 0.24),
                count = count,
            )
            "diamond", "rhombus" -> {
                val rx = num("w", 0, 110.0) * 0.5
                val ry = num("h", 1, 150.0) * 0.5
                KineContour.resample(listOf(Vec2(0.0, -ry), Vec2(rx, 0.0), Vec2(0.0, ry), Vec2(-rx, 0.0)), true, count)
            }
            "heart" -> heart(num("r", 0, 70.0), count)
            "shield" -> shield(num("r", 0, 74.0), count)
            "bolt", "lightning" -> bolt(num("r", 0, 78.0), count)
            "arrow" -> arrow(num("w", 0, 140.0), num("h", 1, 90.0), count)
            "cross", "plus" -> cross(num("r", 0, 68.0), num("thick", 1, 22.0), count)
            "blob", "organic" -> blob(
                r = num("r", 0, 70.0),
                lobes = num("lobes", 1, 5.0).toInt().coerceIn(3, 12),
                amp = num("amp", 2, 0.18),
                seed = num("seed", 3, 7.0).toInt(),
                count = count,
            )
            "wave" -> wave(
                w = num("w", 0, 280.0),
                amp = num("amp", 1, 26.0),
                freq = num("freq", 2, 2.0),
                phase = num("phase", 3, 0.0),
                count = count,
            )
            else -> ellipse(60.0, 60.0, count)
        }
    }

    fun ellipse(rx: Double, ry: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val xs = DoubleArray(count)
        val ys = DoubleArray(count)
        for (i in 0 until count) {
            val a = -PI * 0.5 + (2.0 * PI * i) / count
            xs[i] = cos(a) * rx
            ys[i] = sin(a) * ry
        }
        return KineContour(xs, ys, closed = true)
    }

    fun roundedRect(w: Double, h: Double, r: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val hw = max(1.0, w * 0.5)
        val hh = max(1.0, h * 0.5)
        val cr = r.coerceIn(0.0, min(hw, hh))
        val pts = ArrayList<Vec2>(40)
        val arcSteps = 8
        fun addArc(cx: Double, cy: Double, startAngle: Double, endAngle: Double) {
            for (i in 0..arcSteps) {
                val a = startAngle + (endAngle - startAngle) * (i.toDouble() / arcSteps)
                pts += Vec2(cx + cos(a) * cr, cy + sin(a) * cr)
            }
        }
        if (cr < 0.5) {
            pts += Vec2(-hw, -hh)
            pts += Vec2(hw, -hh)
            pts += Vec2(hw, hh)
            pts += Vec2(-hw, hh)
        } else {
            // Top-right, bottom-right, bottom-left, top-left (clockwise starting top)
            addArc(hw - cr, -hh + cr, -PI * 0.5, 0.0)
            addArc(hw - cr, hh - cr, 0.0, PI * 0.5)
            addArc(-hw + cr, hh - cr, PI * 0.5, PI)
            addArc(-hw + cr, -hh + cr, PI, PI * 1.5)
        }
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun polygon(sides: Int, r: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val pts = List(sides) { i ->
            val a = -PI * 0.5 + (2.0 * PI * i) / sides
            Vec2(cos(a) * r, sin(a) * r)
        }
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun star(points: Int, outerR: Double, innerR: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val total = points * 2
        val pts = List(total) { i ->
            val a = -PI * 0.5 + (PI * i) / points
            val rad = if (i % 2 == 0) outerR else innerR
            Vec2(cos(a) * rad, sin(a) * rad)
        }
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun heart(r: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val scale = r / 17.0
        val pts = List(96) { i ->
            val t = (2.0 * PI * i) / 96.0
            val s = sin(t)
            val x = 16.0 * s * s * s
            val y = -(13.0 * cos(t) - 5.0 * cos(2.0 * t) - 2.0 * cos(3.0 * t) - cos(4.0 * t))
            Vec2(x * scale, y * scale)
        }
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun shield(r: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val pts = listOf(
            Vec2(0.0, -r),
            Vec2(r * 0.78, -r * 0.72),
            Vec2(r * 0.74, -r * 0.05),
            Vec2(r * 0.45, r * 0.58),
            Vec2(0.0, r),
            Vec2(-r * 0.45, r * 0.58),
            Vec2(-r * 0.74, -r * 0.05),
            Vec2(-r * 0.78, -r * 0.72),
        )
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun bolt(r: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val pts = listOf(
            Vec2(r * 0.14, -r),
            Vec2(-r * 0.52, r * 0.08),
            Vec2(-r * 0.04, r * 0.08),
            Vec2(-r * 0.22, r),
            Vec2(r * 0.56, -r * 0.12),
            Vec2(r * 0.06, -r * 0.12),
        )
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun arrow(w: Double, h: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val hw = w * 0.5
        val hh = h * 0.5
        val shaftH = hh * 0.38
        val headX = hw * 0.12
        val pts = listOf(
            Vec2(-hw, -shaftH),
            Vec2(headX, -shaftH),
            Vec2(headX, -hh),
            Vec2(hw, 0.0),
            Vec2(headX, hh),
            Vec2(headX, shaftH),
            Vec2(-hw, shaftH),
        )
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun cross(r: Double, thick: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val safeR = max(0.0, r)
        val maxT = safeR * 0.6
        val t = (thick * 0.5).coerceIn(min(2.0, maxT), maxT)
        val pts = listOf(
            Vec2(-t, -safeR), Vec2(t, -safeR),
            Vec2(t, -t), Vec2(safeR, -t),
            Vec2(safeR, t), Vec2(t, t),
            Vec2(t, safeR), Vec2(-t, safeR),
            Vec2(-t, t), Vec2(-safeR, t),
            Vec2(-safeR, -t), Vec2(-t, -t),
        )
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun blob(r: Double, lobes: Int, amp: Double, seed: Int, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val rng = KineRng(seed)
        val p1 = rng.range(0.0, 2.0 * PI)
        val p2 = rng.range(0.0, 2.0 * PI)
        val pts = List(96) { i ->
            val a = -PI * 0.5 + (2.0 * PI * i) / 96.0
            val mod = 1.0 + amp * sin(lobes * a + p1) + (amp * 0.45) * cos((lobes + 2) * a + p2)
            Vec2(cos(a) * r * mod, sin(a) * r * mod)
        }
        return KineContour.resample(pts, closed = true, count = count)
    }

    fun wave(w: Double, amp: Double, freq: Double, phase: Double, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val pts = List(count) { i ->
            val u = i.toDouble() / (count - 1).coerceAtLeast(1)
            val x = (u - 0.5) * w
            val y = sin(u * freq * 2.0 * PI + phase) * amp
            Vec2(x, y)
        }
        return KineContour.resample(pts, closed = false, count = count)
    }

    /** Parse a subset of SVG path commands (`M/m`, `L/l`, `H/h`, `V/v`, `Q/q`, `C/c`, `Z/z`) into a resampled contour. */
    fun fromSvgPath(d: String, count: Int = KineContour.DEFAULT_POINTS): KineContour {
        val tokens = Regex("[MmLlHhVvQqCcZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
            .findAll(d)
            .map { it.value }
            .toList()
        val pts = ArrayList<Vec2>()
        var idx = 0
        var cmd = 'M'
        var cx = 0.0
        var cy = 0.0
        var sx = 0.0
        var sy = 0.0
        var closed = false

        fun nextNum(): Double? = tokens.getOrNull(idx)?.toDoubleOrNull()?.also { idx++ }

        while (idx < tokens.size) {
            val tok = tokens[idx]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                idx++
                if (cmd == 'Z' || cmd == 'z') {
                    closed = true
                    cx = sx
                    cy = sy
                    continue
                }
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextNum() ?: break
                    val y = nextNum() ?: break
                    if (cmd == 'm') { cx += x; cy += y } else { cx = x; cy = y }
                    sx = cx; sy = cy
                    pts += Vec2(cx, cy)
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextNum() ?: break
                    val y = nextNum() ?: break
                    if (cmd == 'l') { cx += x; cy += y } else { cx = x; cy = y }
                    pts += Vec2(cx, cy)
                }
                'H', 'h' -> {
                    val x = nextNum() ?: break
                    cx = if (cmd == 'h') cx + x else x
                    pts += Vec2(cx, cy)
                }
                'V', 'v' -> {
                    val y = nextNum() ?: break
                    cy = if (cmd == 'v') cy + y else y
                    pts += Vec2(cx, cy)
                }
                'Q', 'q' -> {
                    val x1 = nextNum() ?: break
                    val y1 = nextNum() ?: break
                    val x2 = nextNum() ?: break
                    val y2 = nextNum() ?: break
                    val ax1 = if (cmd == 'q') cx + x1 else x1
                    val ay1 = if (cmd == 'q') cy + y1 else y1
                    val ax2 = if (cmd == 'q') cx + x2 else x2
                    val ay2 = if (cmd == 'q') cy + y2 else y2
                    val steps = 10
                    for (s in 1..steps) {
                        val t = s.toDouble() / steps
                        val u = 1.0 - t
                        val px = u * u * cx + 2.0 * u * t * ax1 + t * t * ax2
                        val py = u * u * cy + 2.0 * u * t * ay1 + t * t * ay2
                        pts += Vec2(px, py)
                    }
                    cx = ax2; cy = ay2
                }
                'C', 'c' -> {
                    val x1 = nextNum() ?: break
                    val y1 = nextNum() ?: break
                    val x2 = nextNum() ?: break
                    val y2 = nextNum() ?: break
                    val x3 = nextNum() ?: break
                    val y3 = nextNum() ?: break
                    val ax1 = if (cmd == 'c') cx + x1 else x1
                    val ay1 = if (cmd == 'c') cy + y1 else y1
                    val ax2 = if (cmd == 'c') cx + x2 else x2
                    val ay2 = if (cmd == 'c') cy + y2 else y2
                    val ax3 = if (cmd == 'c') cx + x3 else x3
                    val ay3 = if (cmd == 'c') cy + y3 else y3
                    val steps = 12
                    for (s in 1..steps) {
                        val t = s.toDouble() / steps
                        val u = 1.0 - t
                        val px = u * u * u * cx + 3.0 * u * u * t * ax1 + 3.0 * u * t * t * ax2 + t * t * t * ax3
                        val py = u * u * u * cy + 3.0 * u * u * t * ay1 + 3.0 * u * t * t * ay2 + t * t * t * ay3
                        pts += Vec2(px, py)
                    }
                    cx = ax3; cy = ay3
                }
                else -> idx++
            }
        }
        return KineContour.resample(pts, closed = closed, count = count)
    }
}
