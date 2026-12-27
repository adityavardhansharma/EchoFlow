package com.echoflow.weave.compose.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.echoflow.weave.compose.render.RenderCtx
import com.echoflow.weave.compose.render.RenderNode
import com.echoflow.weave.compose.render.bool
import com.echoflow.weave.compose.render.list
import com.echoflow.weave.compose.render.num
import com.echoflow.weave.compose.render.str
import com.echoflow.weave.compose.render.word
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/** Tactile mobile-first inputs & navigation: `Knob`, `NavBar`, `VoiceInput`, `PhotoPick`. */
object DynamicInputs {

    /**
     * `Knob($value, min, max, step?, label?, format?, suffix?, detents, size)`:
     * Rotary dial drawn natively in Compose Canvas with drag sensitivity and haptic detent ticks.
     */
    @Composable
    fun KnobR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val scheme = MaterialTheme.colorScheme
        val view = LocalView.current
        val min = node.num("min") ?: 0.0
        val max = (node.num("max") ?: 100.0).coerceAtLeast(min + 1e-6)
        val step = node.num("step")?.takeIf { it > 0.0 }
        val detents = node.bool("detents", default = true)
        val disabled = node.bool("disabled")
        val place = node.places["value"]
        val current = (node.num("value") ?: min).coerceIn(min, max)
        val diameter = when (node.word("size")) {
            "s" -> 76.dp
            "l" -> 124.dp
            else -> 98.dp
        }
        val label = node.str("label")
        val suffix = node.str("suffix").orEmpty()
        val formatted = ctx.fmt(WNum.of(current), node.str("format")) + suffix
        val accent = TokenResolver.tone(node.word("tone") ?: "primary", "high", scheme, ctx.dark)?.container ?: scheme.primary
        val track = scheme.surfaceContainerHighest
        val dialFace = scheme.surfaceContainerHigh
        val tickColor = scheme.outlineVariant

        var liveVal by remember(node.key) { mutableDoubleStateOf(current) }
        liveVal = current

        val fraction = ((current - min) / (max - min)).toFloat().coerceIn(0f, 1f)

        Column(
            modifier.semantics { contentDescription = "${label ?: "Dial"}: $formatted" },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(diameter)
                    .pointerInput(place, min, max, step, disabled) {
                        if (place == null || disabled) return@pointerInput
                        var lastDetent = Double.NaN
                        detectDragGestures(
                            onDragStart = { lastDetent = liveVal },
                            onDragEnd = { ctx.controller.endDrag() },
                            onDragCancel = { ctx.controller.endDrag() },
                        ) { change, drag ->
                            change.consume()
                            val delta = (-drag.y + drag.x * 0.6f) / (size.height * 1.4f)
                            val raw = (liveVal + delta * (max - min)).coerceIn(min, max)
                            val snapped = if (step != null) {
                                (round((raw - min) / step) * step + min).coerceIn(min, max)
                            } else {
                                round(raw * 1000.0) / 1000.0
                            }
                            if (snapped != liveVal) {
                                liveVal = snapped
                                if (detents && step != null && snapped != lastDetent) {
                                    lastDetent = snapped
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                ctx.controller.input(place, WNum.of(snapped), node.args["onChange"], drag = true)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(diameter)) {
                    val strokePx = (size.minDimension * 0.085f).coerceIn(5.dp.toPx(), 10.dp.toPx())
                    val inset = strokePx + 6.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)

                    // Perimeter detent ticks
                    val tickCount = 15
                    val outerR = size.minDimension / 2f - 1.dp.toPx()
                    val innerR = outerR - 4.dp.toPx()
                    for (i in 0 until tickCount) {
                        val f = i.toFloat() / (tickCount - 1)
                        val deg = 135f + f * 270f
                        val rad = Math.toRadians(deg.toDouble())
                        val p1 = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat())
                        val p2 = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat())
                        drawLine(if (f <= fraction) accent else tickColor, p1, p2, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    }

                    // Background track & active value sweep
                    drawArc(track, startAngle = 135f, sweepAngle = 270f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                    if (fraction > 0f) {
                        drawArc(accent, startAngle = 135f, sweepAngle = 270f * fraction, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                    }

                    // Inner tactile dial cap + rotating pointer dot
                    val capRadius = (arcSize.minDimension / 2f - strokePx * 0.85f).coerceAtLeast(14.dp.toPx())
                    drawCircle(dialFace, radius = capRadius, center = center)
                    val angleRad = Math.toRadians((135.0 + 270.0 * fraction))
                    val pointerR = capRadius * 0.62f
                    val dotPos = Offset(center.x + (pointerR * cos(angleRad)).toFloat(), center.y + (pointerR * sin(angleRad)).toFloat())
                    drawCircle(accent, radius = 3.5.dp.toPx(), center = dotPos)
                }
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
            }
            if (!label.isNullOrBlank()) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
    }

    /**
     * `NavBar($index, labels: [...], icons: [...]) [pages]`:
     * Bottom navigation bar for multi-screen full-screen mini-apps.
     */
    @Composable
    fun NavBarR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val labels = node.list("labels")?.map { ctx.fmt(it) }.orEmpty()
        val icons = node.list("icons")?.map { ctx.fmt(it) }.orEmpty()
        val count = minOf(labels.size, node.children.size)
        if (count == 0) return
        val selected = (node.num("index")?.toInt() ?: 0).coerceIn(0, count - 1)
        val place = node.places["index"]

        Column(modifier.fillMaxWidth()) {
            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "weave-navbar-page",
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) { page ->
                node.children.getOrNull(page)?.let { RenderNode(it, ctx.child()) }
            }
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                for (i in 0 until count) {
                    val iconName = icons.getOrNull(i) ?: "circle"
                    NavigationBarItem(
                        selected = i == selected,
                        onClick = {
                            if (place != null) {
                                ctx.controller.input(place, WNum.of(i), node.args["onChange"])
                            }
                        },
                        icon = { Icon(TokenResolver.icon(iconName), contentDescription = labels[i]) },
                        label = { Text(labels[i], maxLines = 1) },
                    )
                }
            }
        }
    }
}
