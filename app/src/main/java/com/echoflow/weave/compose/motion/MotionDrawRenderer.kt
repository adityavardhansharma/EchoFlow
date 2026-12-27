package com.echoflow.weave.compose.motion

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.motion.ArrowMark
import com.echoflow.weave.core.motion.AxesMark
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.Bounds
import com.echoflow.weave.core.motion.BoxMark
import com.echoflow.weave.core.motion.BracketMark
import com.echoflow.weave.core.motion.CircleMark
import com.echoflow.weave.core.motion.ConnectMark
import com.echoflow.weave.core.motion.FieldMark
import com.echoflow.weave.core.motion.FlowDot
import com.echoflow.weave.core.motion.FlowMark
import com.echoflow.weave.core.motion.GroupMark
import com.echoflow.weave.core.motion.HandleMark
import com.echoflow.weave.core.motion.IconMark
import com.echoflow.weave.core.motion.ImageMark
import com.echoflow.weave.core.motion.LabelMark
import com.echoflow.weave.core.motion.LineMark
import com.echoflow.weave.core.motion.MotionCamera
import com.echoflow.weave.core.motion.MotionMark
import com.echoflow.weave.core.motion.ParticleDot
import com.echoflow.weave.core.motion.ParticlesMark
import com.echoflow.weave.core.motion.PathMark
import com.echoflow.weave.core.motion.PlotMark
import com.echoflow.weave.core.motion.PointerMark
import com.echoflow.weave.core.motion.PolyMark
import com.echoflow.weave.core.motion.RectMark
import com.echoflow.weave.core.motion.SpotlightMark
import com.echoflow.weave.core.motion.SpringLinkMark
import com.echoflow.weave.core.motion.TrailRibbon
import com.echoflow.weave.core.motion.Vec2
import com.echoflow.weave.core.motion.ViewBox
import com.echoflow.weave.core.motion.quadBezier
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Compose [DrawScope] renderer for [MotionRenderSnapshot] — renders all unified motion,
 * physics, interactive handle, beat-explainer, trail, particle, and flow primitives at 60–120fps.
 */
object MotionDrawRenderer {

    private class Mapper(
        val view: ViewBox,
        val camera: MotionCamera,
        val w: Float,
        val h: Float,
        val cover: Boolean = false,
    ) {
        val ppu: Float = camera.pixelsPerUnit(view, w.toDouble(), h.toDouble(), cover).toFloat()
        fun pt(v: Vec2): Offset {
            val s = camera.viewToScreen(v, view, w.toDouble(), h.toDouble(), cover)
            return Offset(s.x.toFloat(), s.y.toFloat())
        }
        fun pt(x: Double, y: Double) = pt(Vec2(x, y))
        fun len(v: Double): Float = (v * ppu).toFloat()
    }

    fun DrawScope.renderSnapshot(
        snapshot: MotionRenderSnapshot,
        view: ViewBox,
        camera: MotionCamera,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        activeHandleId: String? = null,
        cover: Boolean = false,
        iconPainters: Map<String, VectorPainter> = emptyMap(),
    ) {
        val m = Mapper(view, camera, size.width, size.height, cover)

        // 1. Background trails behind marks
        for (ribbon in snapshot.trails) {
            drawTrail(ribbon, m, scheme, dark)
        }

        // 2. Main scene marks (anchor-based marks referencing world-space boundsById defer to pass 2b)
        val deferredWorldMarks = ArrayList<Pair<MotionMark, Float>>()
        for (mark in snapshot.marks) {
            drawMark(mark, m, snapshot, scheme, dark, measurer, activeHandleId, iconPainters, parentAlpha = 1f, deferredWorldMarks = deferredWorldMarks)
        }

        // 2b. World-space anchored marks (ConnectMark, BracketMark, PointerMark, SpotlightMark, SpringLinkMark)
        for ((wMark, wAlpha) in deferredWorldMarks) {
            drawWorldAnchoredMark(wMark, wAlpha, m, snapshot, scheme, dark, measurer)
        }

        // 3. Animated flow packets on top of connectors
        for (dot in snapshot.flows) {
            val c = resolveColor(dot.tone, scheme, dark)
            val center = m.pt(dot.x, dot.y)
            val rPx = max(2.5f, m.len(dot.r))
            drawCircle(c.copy(alpha = (dot.alpha * 0.28).toFloat()), radius = rPx * 2.1f, center = center)
            drawCircle(c.copy(alpha = dot.alpha.toFloat()), radius = rPx, center = center)
        }

        // 4. Particles
        for (p in snapshot.particles) {
            drawParticle(p, m, scheme, dark)
        }

        // 5. Kinetic collision & wall-bounce impact shockwave rings
        for (imp in snapshot.impacts) {
            val t = imp.progress.toFloat().coerceIn(0f, 1f)
            val eased = 1f - (1f - t) * (1f - t)
            val center = m.pt(imp.x, imp.y)
            val rad = max(4f, m.len(2.5 + 11.0 * imp.intensity * eased))
            val alpha = ((1f - t) * 0.55f * imp.intensity.toFloat()).coerceIn(0f, 1f)
            drawCircle(
                color = scheme.primary.copy(alpha = alpha),
                radius = rad,
                center = center,
                style = Stroke(width = max(1.2f, (2.4f * (1f - t)).dp.toPx())),
            )
        }
    }

    private fun DrawScope.drawMark(
        mark: MotionMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        activeHandleId: String?,
        iconPainters: Map<String, VectorPainter>,
        parentAlpha: Float,
        deferredWorldMarks: MutableList<Pair<MotionMark, Float>>,
    ) {
        val alpha = (mark.opacity.toFloat().coerceIn(0f, 1f) * parentAlpha).coerceIn(0f, 1f)
        if (alpha <= 0.01f) return

        when (mark) {
            is AxesMark -> drawAxes(mark, m, scheme, dark, measurer, alpha)
            is PlotMark -> drawPlot(mark, m, scheme, dark, alpha)
            is BoxMark -> drawBox(mark, m, scheme, dark, measurer, alpha)
            is CircleMark -> drawCircleMark(mark, m, scheme, dark, alpha)
            is RectMark -> drawRectMark(mark, m, scheme, dark, alpha)
            is LineMark -> drawLineMark(mark, m, scheme, dark, alpha)
            is ArrowMark -> drawArrow(
                start = Vec2(mark.x1, mark.y1),
                end = Vec2(mark.x2, mark.y2),
                curve = mark.curve,
                stroke = resolveColor(mark.stroke, scheme, dark).copy(alpha = alpha),
                widthPx = max(1.5f, m.len(mark.width * 0.45)),
                dashed = mark.dashed,
                trim = mark.trim,
                arrowHead = true,
                label = mark.label,
                m = m,
                scheme = scheme,
                measurer = measurer,
            )
            is ConnectMark, is BracketMark, is PointerMark, is SpotlightMark, is SpringLinkMark -> {
                // Always draw in world coordinates outside any GroupMark transform since boundsById is already world-space
                deferredWorldMarks += mark to alpha
            }
            is PathMark -> drawPathMark(mark, m, scheme, dark, alpha)
            is PolyMark -> drawPolyMark(mark, m, scheme, dark, alpha)
            is LabelMark -> drawLabelMark(mark, m, scheme, dark, measurer, alpha)
            is IconMark -> {
                val c = resolveColor(mark.tone ?: "onSurface", scheme, dark).copy(alpha = alpha)
                val center = m.pt(mark.x, mark.y)
                val s = when (mark.size) { "s" -> 18.dp.toPx(); "l" -> 32.dp.toPx(); else -> 24.dp.toPx() }
                val painter = iconPainters[mark.name]
                if (painter != null) {
                    translate(center.x - s * 0.5f, center.y - s * 0.5f) {
                        with(painter) {
                            draw(Size(s, s), alpha = alpha, colorFilter = ColorFilter.tint(c))
                        }
                    }
                } else {
                    val r = s * 0.5f
                    drawCircle(c.copy(alpha = alpha * 0.16f), r, center)
                    drawCircle(c, r * 0.35f, center)
                }
            }
            is ImageMark -> {
                val tl = m.pt(mark.x, mark.y)
                val sz = Size(max(2f, m.len(mark.w)), max(2f, m.len(mark.h)))
                drawRoundRect(
                    color = scheme.surfaceContainerHigh.copy(alpha = alpha),
                    topLeft = tl,
                    size = sz,
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
            is HandleMark -> drawHandle(mark, m, snap, scheme, dark, measurer, activeHandleId == mark.id, alpha)
            is BodyMark -> drawBody(mark, m, scheme, dark, measurer, alpha)
            is FieldMark -> drawField(mark, m, snap, scheme, dark, alpha)
            is GroupMark -> {
                val pivot = m.pt(mark.ox, mark.oy)
                withTransform({
                    translate(m.len(mark.tx), m.len(mark.ty))
                    if (mark.rotate != 0.0) rotate(mark.rotate.toFloat(), pivot)
                    if (mark.scale != 1.0) scale(mark.scale.toFloat(), mark.scale.toFloat(), pivot)
                }) {
                    for (child in mark.children) {
                        drawMark(child, m, snap, scheme, dark, measurer, activeHandleId, iconPainters, parentAlpha = alpha, deferredWorldMarks = deferredWorldMarks)
                    }
                }
            }
            is FlowMark, is ParticlesMark -> Unit // Rendered by flow & particle passes
        }
    }

    private fun DrawScope.drawWorldAnchoredMark(
        mark: MotionMark,
        alpha: Float,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
    ) {
        when (mark) {
            is ConnectMark -> {
                val a = snap.boundsById[mark.from] ?: return
                val b = snap.boundsById[mark.to] ?: return
                val start = a.edgeToward(b.center, clearance = 1.0)
                val end = b.edgeToward(a.center, clearance = 1.0)
                drawArrow(
                    start = start,
                    end = end,
                    curve = mark.curve,
                    stroke = resolveColor(mark.stroke, scheme, dark).copy(alpha = alpha),
                    widthPx = max(1.5f, m.len(mark.width * 0.45)),
                    dashed = mark.dashed,
                    trim = mark.trim,
                    arrowHead = mark.arrow,
                    label = mark.label,
                    m = m,
                    scheme = scheme,
                    measurer = measurer,
                )
            }
            is BracketMark -> drawBracket(mark, m, snap, scheme, dark, measurer, alpha)
            is PointerMark -> drawPointer(mark, m, snap, scheme, dark, measurer, alpha)
            is SpotlightMark -> drawSpotlight(mark, m, snap, scheme, dark, alpha)
            is SpringLinkMark -> drawSpringLink(mark, m, snap, scheme, dark, alpha)
            else -> Unit
        }
    }

    private fun DrawScope.drawAxes(
        mark: AxesMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        alpha: Float,
    ) {
        val color = resolveColor(mark.tone, scheme, dark).copy(alpha = alpha * 0.65f)
        val gridColor = scheme.outlineVariant.copy(alpha = alpha * 0.32f)
        val (x0, x1) = mark.xRange
        val (y0, y1) = mark.yRange

        if (mark.grid) {
            val steps = mark.ticks.coerceIn(2, 10)
            for (i in 0..steps) {
                val gx = x0 + (x1 - x0) * i / steps
                val gy = y0 + (y1 - y0) * i / steps
                drawLine(gridColor, m.pt(gx, y0), m.pt(gx, y1), strokeWidth = 1f)
                drawLine(gridColor, m.pt(x0, gy), m.pt(x1, gy), strokeWidth = 1f)
            }
        }

        // Main X & Y axis lines
        val ox = mark.origin.x.coerceIn(min(x0, x1), max(x0, x1))
        val oy = mark.origin.y.coerceIn(min(y0, y1), max(y0, y1))
        drawLine(color, m.pt(x0, oy), m.pt(x1, oy), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, m.pt(ox, y0), m.pt(ox, y1), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)

        // Axis labels
        val labelStyle = TextStyle(color = scheme.onSurfaceVariant.copy(alpha = alpha), fontSize = 10.sp, fontWeight = FontWeight.Medium)
        mark.xLabel?.let { lbl ->
            val layout = measurer.measure(lbl, style = labelStyle)
            val endPt = m.pt(x1, oy)
            drawText(layout, topLeft = Offset(endPt.x - layout.size.width, endPt.y + 4.dp.toPx()))
        }
        mark.yLabel?.let { lbl ->
            val layout = measurer.measure(lbl, style = labelStyle)
            val topPt = m.pt(ox, min(y0, y1))
            drawText(layout, topLeft = Offset(topPt.x + 4.dp.toPx(), topPt.y))
        }
    }

    private fun DrawScope.drawPlot(
        mark: PlotMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        if (mark.points.size < 2 || mark.trim <= 0.001) return
        val fullPath = Path()
        val first = m.pt(mark.points.first())
        fullPath.moveTo(first.x, first.y)
        for (i in 1 until mark.points.size) {
            val p = m.pt(mark.points[i])
            fullPath.lineTo(p.x, p.y)
        }

        val strokeColor = resolveColor(mark.stroke, scheme, dark).copy(alpha = alpha)
        val strokePx = max(2f, m.len(mark.width * 0.45))

        val drawPath = if (mark.trim < 0.999) {
            val pm = PathMeasure()
            pm.setPath(fullPath, false)
            Path().also { seg -> pm.getSegment(0f, pm.length * mark.trim.toFloat(), seg, true) }
        } else fullPath

        mark.fill?.let { fillName ->
            val fillColor = resolveColor(fillName, scheme, dark)
            val areaPath = Path().apply {
                addPath(drawPath)
                val lastIdx = ((mark.points.lastIndex) * mark.trim).toInt().coerceIn(0, mark.points.lastIndex)
                val lastPt = m.pt(mark.points[lastIdx])
                val bottomY = mark.points.maxOf { m.pt(it).y } + 12f
                lineTo(lastPt.x, bottomY)
                lineTo(first.x, bottomY)
                close()
            }
            drawPath(
                areaPath,
                brush = Brush.verticalGradient(
                    listOf(fillColor.copy(alpha = alpha * 0.28f), fillColor.copy(alpha = 0f)),
                ),
            )
        }

        drawPath(drawPath, color = strokeColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Glowing leading tip while animating trim
        if (mark.trim in 0.03..0.98) {
            val pm = PathMeasure()
            pm.setPath(fullPath, false)
            val tip = pm.getPosition(pm.length * mark.trim.toFloat())
            drawCircle(strokeColor.copy(alpha = alpha * 0.3f), radius = strokePx * 2.4f, center = tip)
            drawCircle(strokeColor, radius = strokePx * 1.15f, center = tip)
        }
    }

    private fun DrawScope.drawBox(
        mark: BoxMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        alpha: Float,
    ) {
        val topLeft = m.pt(mark.x, mark.y)
        val boxW = max(2f, m.len(mark.w))
        val boxH = max(2f, m.len(mark.h))
        val center = Offset(topLeft.x + boxW * 0.5f, topLeft.y + boxH * 0.5f)
        val (container, border, onContainer) = boxPalette(mark.tone, scheme, dark)
        val corner = CornerRadius(m.len(mark.radius).coerceAtMost(min(boxW, boxH) * 0.45f))

        withTransform({
            if (mark.rotate != 0.0) rotate(mark.rotate.toFloat(), center)
            if (mark.scale != 1.0) scale(mark.scale.toFloat(), mark.scale.toFloat(), center)
        }) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        container.copy(alpha = alpha),
                        container.copy(alpha = (alpha * 0.86f).coerceIn(0f, 1f)),
                    ),
                    startY = topLeft.y,
                    endY = topLeft.y + boxH,
                ),
                topLeft = topLeft,
                size = Size(boxW, boxH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = border.copy(alpha = alpha * 0.88f),
                topLeft = topLeft,
                size = Size(boxW, boxH),
                cornerRadius = corner,
                style = Stroke(width = 1.4.dp.toPx()),
            )

            // Auto-fitted mobile-safe typography inside box
            val padX = max(4f, boxW * 0.08f)
            val availW = max(12, (boxW - padX * 2f).toInt())
            val titleText = mark.label.orEmpty()
            val subText = mark.sublabel.orEmpty()
            if (titleText.isNotEmpty()) {
                val baseSp = when {
                    boxH < 28.dp.toPx() -> 10.sp
                    boxW < 56.dp.toPx() -> 11.sp
                    else -> 12.5.sp
                }
                val titleStyle = TextStyle(
                    color = onContainer.copy(alpha = alpha),
                    fontSize = baseSp,
                    fontWeight = FontWeight.SemiBold,
                )
                val titleLayout = measurer.measure(
                    text = titleText,
                    style = titleStyle,
                    maxLines = if (subText.isEmpty()) 2 else 1,
                    constraints = Constraints(maxWidth = availW),
                )
                if (subText.isEmpty()) {
                    drawText(
                        titleLayout,
                        topLeft = Offset(
                            topLeft.x + (boxW - titleLayout.size.width) * 0.5f,
                            topLeft.y + (boxH - titleLayout.size.height) * 0.5f,
                        ),
                    )
                } else {
                    val subStyle = TextStyle(
                        color = onContainer.copy(alpha = alpha * 0.72f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Normal,
                    )
                    val subLayout = measurer.measure(
                        text = subText,
                        style = subStyle,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = availW),
                    )
                    val totalH = titleLayout.size.height + subLayout.size.height + 2f
                    val startY = topLeft.y + (boxH - totalH) * 0.5f
                    drawText(titleLayout, topLeft = Offset(topLeft.x + (boxW - titleLayout.size.width) * 0.5f, startY))
                    drawText(subLayout, topLeft = Offset(topLeft.x + (boxW - subLayout.size.width) * 0.5f, startY + titleLayout.size.height + 2f))
                }
            }
        }
    }

    private fun DrawScope.drawCircleMark(
        mark: CircleMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        val c = m.pt(mark.x, mark.y)
        val r = max(1f, m.len(mark.r * mark.scale))
        val strokePx = max(1.2f, m.len(mark.width * 0.45))

        if (mark.trim < 0.999) {
            val col = resolveColor(mark.stroke ?: mark.fill ?: "primary", scheme, dark).copy(alpha = alpha)
            drawArc(
                color = col,
                startAngle = -90f + mark.rotate.toFloat(),
                sweepAngle = (360.0 * mark.trim).toFloat(),
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            return
        }

        mark.fill?.let { f ->
            drawCircle(resolveColor(f, scheme, dark).copy(alpha = alpha), radius = r, center = c)
        }
        mark.stroke?.let { s ->
            drawCircle(resolveColor(s, scheme, dark).copy(alpha = alpha), radius = r, center = c, style = Stroke(width = strokePx))
        }
    }

    private fun DrawScope.drawRectMark(
        mark: RectMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        val tl = m.pt(mark.x, mark.y)
        val sz = Size(max(1f, m.len(mark.w)), max(1f, m.len(mark.h)))
        val center = Offset(tl.x + sz.width * 0.5f, tl.y + sz.height * 0.5f)
        val corner = CornerRadius(m.len(mark.radius))
        withTransform({
            if (mark.rotate != 0.0) rotate(mark.rotate.toFloat(), center)
            if (mark.scale != 1.0) scale(mark.scale.toFloat(), mark.scale.toFloat(), center)
        }) {
            mark.fill?.let { f ->
                drawRoundRect(resolveColor(f, scheme, dark).copy(alpha = alpha), tl, sz, corner)
            }
            mark.stroke?.let { s ->
                drawRoundRect(
                    resolveColor(s, scheme, dark).copy(alpha = alpha),
                    tl,
                    sz,
                    corner,
                    style = Stroke(width = max(1.2f, m.len(mark.width * 0.45))),
                )
            }
        }
    }

    private fun DrawScope.drawLineMark(
        mark: LineMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        if (mark.trim <= 0.001) return
        val a = m.pt(mark.x1, mark.y1)
        val bFull = m.pt(mark.x2, mark.y2)
        val b = Offset(a.x + (bFull.x - a.x) * mark.trim.toFloat(), a.y + (bFull.y - a.y) * mark.trim.toFloat())
        val effect = if (mark.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
        drawLine(
            color = resolveColor(mark.stroke, scheme, dark).copy(alpha = alpha),
            start = a,
            end = b,
            strokeWidth = max(1.2f, m.len(mark.width * 0.45)),
            cap = if (mark.cap == "butt") StrokeCap.Butt else StrokeCap.Round,
            pathEffect = effect,
        )
    }

    private fun DrawScope.drawArrow(
        start: Vec2,
        end: Vec2,
        curve: Double,
        stroke: Color,
        widthPx: Float,
        dashed: Boolean,
        trim: Double,
        arrowHead: Boolean,
        label: String?,
        m: Mapper,
        scheme: ColorScheme,
        measurer: TextMeasurer,
    ) {
        if (trim <= 0.001) return
        val mid = Vec2((start.x + end.x) * 0.5, (start.y + end.y) * 0.5)
        val dir = (end - start).normalized()
        val normal = Vec2(-dir.y, dir.x)
        val ctrl = mid + normal * curve

        val p0 = m.pt(start)
        val p1 = m.pt(ctrl)
        val p2 = m.pt(end)

        val full = Path().apply {
            moveTo(p0.x, p0.y)
            if (kotlin.math.abs(curve) > 0.05) quadraticTo(p1.x, p1.y, p2.x, p2.y) else lineTo(p2.x, p2.y)
        }
        val pm = PathMeasure().apply { setPath(full, false) }
        val trimDist = pm.length * trim.toFloat().coerceIn(0f, 1f)
        val path = if (trim < 0.999) {
            Path().also { seg -> pm.getSegment(0f, trimDist, seg, true) }
        } else full

        val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 7f)) else null
        drawPath(path, color = stroke, style = Stroke(width = widthPx, cap = StrokeCap.Round, pathEffect = effect))

        if (arrowHead && trim > 0.15 && pm.length > 1f) {
            val tip = pm.getPosition(trimDist)
            val tan = pm.getTangent(trimDist)
            val angle = if (tan != Offset.Unspecified && (tan.x != 0f || tan.y != 0f)) {
                atan2(tan.y.toDouble(), tan.x.toDouble())
            } else {
                val prev = pm.getPosition((trimDist - 4f).coerceAtLeast(0f))
                atan2((tip.y - prev.y).toDouble(), (tip.x - prev.x).toDouble())
            }
            val headLen = max(8f, widthPx * 3.4f)
            val spread = 0.48
            val left = Offset(tip.x - (headLen * cos(angle - spread)).toFloat(), tip.y - (headLen * sin(angle - spread)).toFloat())
            val right = Offset(tip.x - (headLen * cos(angle + spread)).toFloat(), tip.y - (headLen * sin(angle + spread)).toFloat())
            val headPath = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(left.x, left.y)
                lineTo(right.x, right.y)
                close()
            }
            drawPath(headPath, color = stroke)
        }

        if (!label.isNullOrBlank() && trim > 0.4) {
            val midPt = m.pt(quadBezier(start, ctrl, end, 0.5))
            drawPillLabel(label, Offset(midPt.x, midPt.y - 10.dp.toPx()), scheme.surfaceContainerHigh, stroke, measurer)
        }
    }

    private fun DrawScope.drawPathMark(
        mark: PathMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        if (mark.d.isBlank() || mark.trim <= 0.001) return
        val androidPath = runCatching { PathParser.createPathFromPathData(mark.d) }.getOrNull() ?: return
        val matrix = android.graphics.Matrix().apply {
            val origin = m.pt(0.0, 0.0)
            postScale(m.ppu, m.ppu)
            postTranslate(origin.x, origin.y)
        }
        androidPath.transform(matrix)
        val composePath = androidPath.asComposePath()
        val drawP = if (mark.trim < 0.999) {
            val pm = PathMeasure()
            pm.setPath(composePath, false)
            Path().also { seg -> pm.getSegment(0f, pm.length * mark.trim.toFloat(), seg, true) }
        } else composePath

        mark.fill?.let { f ->
            drawPath(drawP, color = resolveColor(f, scheme, dark).copy(alpha = alpha))
        }
        mark.stroke?.let { s ->
            drawPath(
                drawP,
                color = resolveColor(s, scheme, dark).copy(alpha = alpha),
                style = Stroke(width = max(1.5f, m.len(mark.width * 0.45)), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }

    private fun DrawScope.drawPolyMark(
        mark: PolyMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        if (mark.points.size < 2) return
        val path = Path().apply {
            val first = m.pt(mark.points.first())
            moveTo(first.x, first.y)
            for (i in 1 until mark.points.size) {
                val p = m.pt(mark.points[i])
                lineTo(p.x, p.y)
            }
            if (mark.closed) close()
        }
        mark.fill?.let { f -> drawPath(path, color = resolveColor(f, scheme, dark).copy(alpha = alpha)) }
        mark.stroke?.let { s ->
            drawPath(
                path,
                color = resolveColor(s, scheme, dark).copy(alpha = alpha),
                style = Stroke(width = max(1.2f, m.len(mark.width * 0.45)), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }

    private fun DrawScope.drawLabelMark(
        mark: LabelMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        alpha: Float,
    ) {
        if (mark.content.isBlank()) return
        val color = resolveColor(mark.color ?: mark.tone ?: "onSurface", scheme, dark).copy(alpha = alpha)
        val fontSize = when (mark.style) {
            "titleLarge" -> 16.sp
            "titleMedium" -> 14.sp
            "titleSmall" -> 12.5.sp
            "labelSmall", "bodySmall" -> 10.sp
            else -> 11.5.sp
        }
        val weight = if (mark.style.startsWith("title")) FontWeight.SemiBold else FontWeight.Medium
        val layout = measurer.measure(mark.content, TextStyle(color = color, fontSize = fontSize, fontWeight = weight))
        val p = m.pt(mark.x, mark.y)
        val x = when (mark.anchor) {
            "start" -> p.x
            "end" -> p.x - layout.size.width
            else -> p.x - layout.size.width * 0.5f
        }
        drawText(layout, topLeft = Offset(x, p.y - layout.size.height * 0.5f))
    }

    private fun DrawScope.drawBracket(
        mark: BracketMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        alpha: Float,
    ) {
        val a = snap.boundsById[mark.from] ?: return
        val b = snap.boundsById[mark.to] ?: return
        val u = a.union(b)
        val col = resolveColor(mark.tone, scheme, dark).copy(alpha = alpha)
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val gap = 2.5
        val tick = 2.2
        val path = Path()
        val labelPos: Offset

        when (mark.side) {
            "top" -> {
                val y = u.top - gap
                val p1 = m.pt(u.left, y + tick); val p2 = m.pt(u.left, y); val p3 = m.pt(u.right, y); val p4 = m.pt(u.right, y + tick)
                path.moveTo(p1.x, p1.y); path.lineTo(p2.x, p2.y); path.lineTo(p3.x, p3.y); path.lineTo(p4.x, p4.y)
                labelPos = m.pt(u.cx, y - 3.0)
            }
            "left" -> {
                val x = u.left - gap
                val p1 = m.pt(x + tick, u.top); val p2 = m.pt(x, u.top); val p3 = m.pt(x, u.bottom); val p4 = m.pt(x + tick, u.bottom)
                path.moveTo(p1.x, p1.y); path.lineTo(p2.x, p2.y); path.lineTo(p3.x, p3.y); path.lineTo(p4.x, p4.y)
                labelPos = m.pt(x - 4.0, u.cy)
            }
            "right" -> {
                val x = u.right + gap
                val p1 = m.pt(x - tick, u.top); val p2 = m.pt(x, u.top); val p3 = m.pt(x, u.bottom); val p4 = m.pt(x - tick, u.bottom)
                path.moveTo(p1.x, p1.y); path.lineTo(p2.x, p2.y); path.lineTo(p3.x, p3.y); path.lineTo(p4.x, p4.y)
                labelPos = m.pt(x + 4.0, u.cy)
            }
            else -> { // bottom
                val y = u.bottom + gap
                val p1 = m.pt(u.left, y - tick); val p2 = m.pt(u.left, y); val p3 = m.pt(u.right, y); val p4 = m.pt(u.right, y - tick)
                path.moveTo(p1.x, p1.y); path.lineTo(p2.x, p2.y); path.lineTo(p3.x, p3.y); path.lineTo(p4.x, p4.y)
                labelPos = m.pt(u.cx, y + 3.5)
            }
        }
        drawPath(path, col, style = stroke)
        mark.label?.let { drawPillLabel(it, labelPos, scheme.surfaceContainerHigh, col, measurer) }
    }

    private fun DrawScope.drawPointer(
        mark: PointerMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        alpha: Float,
    ) {
        val target = snap.boundsById[mark.to] ?: return
        val col = resolveColor(mark.tone, scheme, dark).copy(alpha = alpha)
        val tip: Vec2
        val tail: Vec2
        when (mark.side) {
            "bottom" -> { tip = Vec2(target.cx, target.bottom + 1.2); tail = Vec2(target.cx, target.bottom + 9.0) }
            "left" -> { tip = Vec2(target.left - 1.2, target.cy); tail = Vec2(target.left - 10.0, target.cy) }
            "right" -> { tip = Vec2(target.right + 1.2, target.cy); tail = Vec2(target.right + 10.0, target.cy) }
            else -> { tip = Vec2(target.cx, target.top - 1.2); tail = Vec2(target.cx, target.top - 9.0) }
        }
        drawArrow(tail, tip, 0.0, col, 1.8.dp.toPx(), false, 1.0, true, null, m, scheme, measurer)
        mark.label?.let { drawPillLabel(it, m.pt(tail), col.copy(alpha = 0.16f), col, measurer) }
    }

    private fun DrawScope.drawSpotlight(
        mark: SpotlightMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        val b = snap.boundsById[mark.target] ?: return
        val pulse = if (mark.pulse) 0.5 + 0.5 * sin(snap.elapsedSec * 4.2) else 0.5
        val expanded = b.expand(mark.pad + pulse * 1.4)
        val tl = m.pt(expanded.left, expanded.top)
        val sz = Size(m.len(expanded.width), m.len(expanded.height))
        val col = resolveColor(mark.tone, scheme, dark)
        val corner = CornerRadius(12.dp.toPx())
        drawRoundRect(
            color = col.copy(alpha = (alpha * (0.10 + 0.10 * pulse)).toFloat()),
            topLeft = tl,
            size = sz,
            cornerRadius = corner,
        )
        drawRoundRect(
            color = col.copy(alpha = (alpha * (0.65 + 0.35 * pulse)).toFloat()),
            topLeft = tl,
            size = sz,
            cornerRadius = corner,
            style = Stroke(width = 2.dp.toPx()),
        )
    }

    private fun DrawScope.drawHandle(
        mark: HandleMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        isActive: Boolean,
        alpha: Float,
    ) {
        val c = m.pt(mark.x, mark.y)
        val rPx = max(9.dp.toPx(), m.len(mark.r))
        val col = resolveColor(mark.tone, scheme, dark)
        val breath = 0.5 + 0.5 * sin(snap.elapsedSec * 3.0)
        val haloScale = if (isActive) 1.95f else (1.45f + 0.18f * breath.toFloat())

        // Outer tactile halo
        drawCircle(col.copy(alpha = alpha * if (isActive) 0.28f else 0.15f), radius = rPx * haloScale, center = c)
        // Ring + crisp inner dot
        drawCircle(scheme.surface.copy(alpha = alpha), radius = rPx, center = c)
        drawCircle(col.copy(alpha = alpha), radius = rPx, center = c, style = Stroke(width = 2.4.dp.toPx()))
        drawCircle(col.copy(alpha = alpha), radius = rPx * 0.45f, center = c)

        mark.label?.let { lbl ->
            drawPillLabel(lbl, Offset(c.x, c.y - rPx - 12.dp.toPx()), scheme.surfaceContainerHigh, col, measurer)
        }
    }

    private fun DrawScope.drawBody(
        mark: BodyMark,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
        measurer: TextMeasurer,
        alpha: Float,
    ) {
        val c = m.pt(mark.x, mark.y)
        val r = max(4f, m.len(mark.r))
        val col = resolveColor(mark.fill, scheme, dark)

        // Subtle radial sheen for tactile 3D physics orb feel
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(scheme.surface.copy(alpha = alpha * 0.4f), col.copy(alpha = alpha)),
                center = Offset(c.x - r * 0.3f, c.y - r * 0.3f),
                radius = r * 1.35f,
            ),
            radius = r,
            center = c,
        )
        if (mark.fixed) {
            drawCircle(scheme.outline.copy(alpha = alpha), radius = r, center = c, style = Stroke(width = 1.8.dp.toPx()))
        }
        mark.label?.let { lbl ->
            val layout = measurer.measure(lbl, TextStyle(color = scheme.onPrimary.copy(alpha = alpha), fontSize = 10.sp, fontWeight = FontWeight.Bold))
            drawText(layout, topLeft = Offset(c.x - layout.size.width * 0.5f, c.y - layout.size.height * 0.5f))
        }
    }

    private fun DrawScope.drawSpringLink(
        mark: SpringLinkMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        val a = snap.boundsById[mark.from]?.center ?: return
        val b = snap.boundsById[mark.to]?.center ?: return
        val p0 = m.pt(a)
        val p1 = m.pt(b)
        val dx = p1.x - p0.x
        val dy = p1.y - p0.y
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val ux = dx / dist
        val uy = dy / dist
        val nx = -uy
        val ny = ux

        val coils = 8
        val amp = min(9.dp.toPx(), dist * 0.14f)
        val lead = dist * 0.12f
        val path = Path().apply {
            moveTo(p0.x, p0.y)
            lineTo(p0.x + ux * lead, p0.y + uy * lead)
            val usable = dist - lead * 2f
            for (i in 1..coils) {
                val t = (i - 0.5f) / coils
                val sign = if (i % 2 == 0) 1f else -1f
                val bx = p0.x + ux * (lead + usable * t) + nx * amp * sign
                val by = p0.y + uy * (lead + usable * t) + ny * amp * sign
                lineTo(bx, by)
            }
            lineTo(p1.x - ux * lead, p1.y - uy * lead)
            lineTo(p1.x, p1.y)
        }
        drawPath(
            path,
            color = resolveColor(mark.stroke, scheme, dark).copy(alpha = alpha),
            style = Stroke(width = max(1.4f, m.len(mark.width * 0.45)), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    private fun DrawScope.drawField(
        mark: FieldMark,
        m: Mapper,
        snap: MotionRenderSnapshot,
        scheme: ColorScheme,
        dark: Boolean,
        alpha: Float,
    ) {
        val origin = if (mark.touch && snap.touchPos != null) snap.touchPos else Vec2(mark.x, mark.y)
        val c = m.pt(origin)
        val rad = m.len(mark.radius)
        val col = when (mark.mode) {
            "repel" -> scheme.error
            "attract" -> scheme.tertiary
            else -> scheme.primary
        }
        val isTouching = mark.touch && snap.touchPos != null
        if (isTouching) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(col.copy(alpha = alpha * 0.24f), col.copy(alpha = 0f)),
                    center = c,
                    radius = rad * 0.95f,
                ),
                radius = rad * 0.95f,
                center = c,
            )
        }
        val phase = ((snap.elapsedSec * 0.65) % 1.0).toFloat()
        for (i in 0 until 3) {
            val k = (phase + i / 3f) % 1f
            val r = rad * (0.25f + 0.75f * k)
            val ringAlpha = alpha * (1f - k) * if (isTouching) 0.36f else 0.22f
            drawCircle(col.copy(alpha = ringAlpha), radius = r, center = c, style = Stroke(width = 1.2.dp.toPx()))
        }
    }

    private fun DrawScope.drawTrail(
        ribbon: TrailRibbon,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
    ) {
        if (ribbon.points.size < 2) return
        val col = resolveColor(ribbon.tone, scheme, dark)
        val maxW = max(2f, m.len(ribbon.radius))
        for (i in 1 until ribbon.points.size) {
            val frac = i.toFloat() / ribbon.points.size.toFloat()
            val a = m.pt(ribbon.points[i - 1])
            val b = m.pt(ribbon.points[i])
            drawLine(
                color = col.copy(alpha = frac * 0.55f * ribbon.opacity.toFloat()),
                start = a,
                end = b,
                strokeWidth = maxW * (0.25f + 0.75f * frac),
                cap = StrokeCap.Round,
            )
        }
    }

    private fun DrawScope.drawParticle(
        p: ParticleDot,
        m: Mapper,
        scheme: ColorScheme,
        dark: Boolean,
    ) {
        val c = m.pt(p.x, p.y)
        val r = max(1.8f, m.len(p.r))
        val col = resolveColor(p.tone, scheme, dark)
        val a = p.alpha.toFloat()
        drawCircle(col.copy(alpha = a * 0.25f), radius = r * 2.2f, center = c)
        drawCircle(col.copy(alpha = a), radius = r, center = c)
    }

    private fun DrawScope.drawPillLabel(
        text: String,
        center: Offset,
        bg: Color,
        fg: Color,
        measurer: TextMeasurer,
    ) {
        val layout = measurer.measure(text, TextStyle(color = fg, fontSize = 10.sp, fontWeight = FontWeight.SemiBold))
        val padH = 6.dp.toPx()
        val padV = 2.5.dp.toPx()
        val w = layout.size.width + padH * 2f
        val h = layout.size.height + padV * 2f
        val tl = Offset(center.x - w * 0.5f, center.y - h * 0.5f)
        drawRoundRect(bg.copy(alpha = 0.92f), topLeft = tl, size = Size(w, h), cornerRadius = CornerRadius(h * 0.5f))
        drawText(layout, topLeft = Offset(tl.x + padH, tl.y + padV))
    }

    private fun boxPalette(tone: String, scheme: ColorScheme, dark: Boolean): Triple<Color, Color, Color> = when (tone) {
        "primary" -> Triple(scheme.primaryContainer, scheme.primary, scheme.onPrimaryContainer)
        "secondary" -> Triple(scheme.secondaryContainer, scheme.secondary, scheme.onSecondaryContainer)
        "tertiary" -> Triple(scheme.tertiaryContainer, scheme.tertiary, scheme.onTertiaryContainer)
        "positive", "success" -> {
            val b = resolveColor("success", scheme, dark)
            Triple(b.copy(alpha = if (dark) 0.22f else 0.14f), b, scheme.onSurface)
        }
        "negative", "error" -> Triple(scheme.errorContainer, scheme.error, scheme.onErrorContainer)
        "warning" -> {
            val b = resolveColor("warning", scheme, dark)
            Triple(b.copy(alpha = if (dark) 0.22f else 0.14f), b, scheme.onSurface)
        }
        else -> Triple(scheme.surfaceContainerHigh, scheme.outlineVariant, scheme.onSurface)
    }

    private fun resolveColor(name: String, scheme: ColorScheme, dark: Boolean): Color =
        TokenResolver.color(WSym(name), scheme, dark, fill = true) ?: scheme.primary
}
