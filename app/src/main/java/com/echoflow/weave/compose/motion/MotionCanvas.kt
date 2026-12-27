package com.echoflow.weave.compose.motion

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.echoflow.ui.theme.rememberReducedMotion
import com.echoflow.weave.compose.motion.MotionDrawRenderer.renderSnapshot
import com.echoflow.weave.compose.render.RenderCtx
import com.echoflow.weave.compose.render.str
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.Place
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WFn
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.motion.HandleMark
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.Vec2
import kotlin.math.max

/**
 * 120fps DrawScope motion stage for Weave's unified `Canvas` engine:
 * supports Magic Move beats, RK4/2D physics + fling handoff, finger-draggable constrained
 * handles with haptic snap detents, touch-reactive force fields, and pinch-zoom/pan camera.
 */
@Composable
fun MotionCanvas(
    node: WNode,
    ctx: RenderCtx,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val view = LocalView.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()

    val compiled = remember(node, ctx.controller.version) {
        MotionCompiler.compile(
            canvas = node,
            formatter = ctx.formatter,
            callFn = { fn, args -> ctx.controller.callFn(fn, args) },
        )
    }

    // Key by node source statement or viewBox so live state updates preserve physics/clock/camera
    val stateKey = node.sourceStmt.ifEmpty { node.str("label") ?: "motion_canvas" }
    val state = remember(stateKey) { MotionCanvasState(compiled) }

    LaunchedEffect(compiled) {
        state.updateScene(compiled)
    }

    // Collect handle state places directly from the raw WNode tree so drags write back cleanly
    val handlePlaces = remember(node) { collectHandlePlaces(node) }

    // 120fps zero-recomposition frame loop (reads/writes inside MotionCanvasState without bumping controller.version)
    LaunchedEffect(state, compiled.hasContinuousMotion, state.isPlaying, reducedMotion) {
        if (!compiled.hasContinuousMotion && !state.isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        var lastAutoWriteNs = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000.0).coerceIn(0.0, 0.05)
                    val updates = state.stepFrame(dt, reducedMotion)
                    // Throttle autoSpin state writebacks to ~20Hz so reactive text readouts stay crisp without churn
                    if (updates.isNotEmpty() && now - lastAutoWriteNs >= 50_000_000L) {
                        lastAutoWriteNs = now
                        for (u in updates) {
                            val place = handlePlaces[u.handleId] ?: u.placeState?.let { Place(it, emptyList()) }
                            if (place != null) {
                                ctx.controller.input(place, WNum.of(u.scalarValue), drag = true)
                            }
                        }
                    }
                }
                lastNanos = now
            }
        }
    }

    val canvasHeight = TokenResolver.heightOr(node.args["h"], "l", ctx.screenHeight)
    val stageShape = RoundedCornerShape(18.dp)

    fun fireCanvasFn(key: String, payload: WRec) {
        val fn = node.args[key] as? WFn ?: return
        ctx.controller.callFn(fn, listOf(payload))?.let { ctx.fire(it) }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(stageShape)
                .background(scheme.surfaceContainerLowest)
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.45f), stageShape),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(canvasHeight)
                    .semantics { contentDescription = node.str("label") ?: "Interactive motion canvas" }
                    .pointerInput(state, compiled.interactiveCamera) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (compiled.interactiveCamera) {
                                    state.camera.resetUserOverride()
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            },
                            onTap = { off ->
                                val v = state.camera.screenToView(
                                    off.x.toDouble(),
                                    off.y.toDouble(),
                                    state.scene.view,
                                    size.width.toDouble(),
                                    size.height.toDouble(),
                                )
                                fireCanvasFn("onTap", WRec.of("x" to WNum.of(v.x), "y" to WNum.of(v.y)))
                            },
                        )
                    }
                    .pointerInput(state, handlePlaces, compiled.interactiveCamera) {
                        val minTouchPx = with(density) { 48.dp.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toDouble()
                            val h = size.height.toDouble()
                            val downView = state.camera.screenToView(down.position.x.toDouble(), down.position.y.toDouble(), state.scene.view, w, h)
                            val ppu = state.camera.pixelsPerUnit(state.scene.view, w, h).coerceAtLeast(1e-3)
                            val hitRadView = max(6.0, (minTouchPx * 0.55) / ppu)

                            val snap = state.snapshot()
                            var activeHandle: HandleMark? = state.handles.hitTest(downView, snap.marks, minHitRadius = hitRadView)
                            var grabbedBodyId: String? = null
                            var lastEventTimeNs = System.nanoTime()

                            if (activeHandle != null) {
                                val u = state.handles.beginDrag(activeHandle, downView, state.scene.view)
                                if (u.hapticTick) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val place = handlePlaces[u.handleId] ?: u.placeState?.let { Place(it, emptyList()) }
                                if (place != null) ctx.controller.input(place, WNum.of(u.scalarValue), drag = true)
                                down.consume()
                            } else {
                                val hitBody = state.physics.hitTest(downView, minHitRadius = hitRadView)
                                if (hitBody != null) {
                                    state.physics.grabBody(hitBody.id, downView)
                                    grabbedBodyId = hitBody.id
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    down.consume()
                                } else {
                                    state.setTouchPos(downView)
                                    if (node.args["onDrag"] != null) {
                                        fireCanvasFn(
                                            "onDrag",
                                            WRec.of("x" to WNum.of(downView.x), "y" to WNum.of(downView.y), "dx" to WNum(0.0), "dy" to WNum(0.0), "start" to WBool.TRUE),
                                        )
                                    }
                                }
                            }

                            var lastPos = down.position
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                val nowNs = System.nanoTime()
                                val dtSec = ((nowNs - lastEventTimeNs) / 1_000_000_000.0).coerceIn(0.002, 0.05)
                                lastEventTimeNs = nowNs

                                // Two-finger pinch-zoom & pan camera when interactiveCamera is enabled
                                if (pressed.size >= 2 && compiled.interactiveCamera && activeHandle == null && grabbedBodyId == null) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (zoom != 1f) state.camera.zoomBy(zoom.toDouble())
                                    if (pan != Offset.Zero) {
                                        val curPpu = state.camera.pixelsPerUnit(state.scene.view, w, h).coerceAtLeast(1e-3)
                                        state.camera.panByViewDelta(pan.x / curPpu, pan.y / curPpu, state.scene.view)
                                    }
                                    pressed.forEach { it.consume() }
                                    continue
                                }

                                val primary = pressed.first()
                                val delta = primary.positionChange()
                                lastPos = primary.position
                                val curView = state.camera.screenToView(primary.position.x.toDouble(), primary.position.y.toDouble(), state.scene.view, w, h)

                                when {
                                    activeHandle != null -> {
                                        val u = state.handles.dragTo(activeHandle, curView, state.scene.view)
                                        if (u.hapticTick) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        val place = handlePlaces[u.handleId] ?: u.placeState?.let { Place(it, emptyList()) }
                                        if (place != null) ctx.controller.input(place, WNum.of(u.scalarValue), drag = true)
                                        primary.consume()
                                    }
                                    grabbedBodyId != null -> {
                                        state.physics.moveGrabbed(curView, dtSec, state.scene.view)
                                        primary.consume()
                                    }
                                    else -> {
                                        state.setTouchPos(curView)
                                        if (compiled.interactiveCamera && delta != Offset.Zero) {
                                            val curPpu = state.camera.pixelsPerUnit(state.scene.view, w, h).coerceAtLeast(1e-3)
                                            state.camera.panByViewDelta(delta.x / curPpu, delta.y / curPpu, state.scene.view)
                                            primary.consume()
                                        } else if (node.args["onDrag"] != null && delta != Offset.Zero) {
                                            val curPpu = state.camera.pixelsPerUnit(state.scene.view, w, h).coerceAtLeast(1e-3)
                                            fireCanvasFn(
                                                "onDrag",
                                                WRec.of(
                                                    "x" to WNum.of(curView.x),
                                                    "y" to WNum.of(curView.y),
                                                    "dx" to WNum.of(delta.x / curPpu),
                                                    "dy" to WNum.of(delta.y / curPpu),
                                                    "start" to WBool.FALSE,
                                                ),
                                            )
                                            primary.consume()
                                        }
                                    }
                                }
                            }

                            // Release & fling handoff
                            if (activeHandle != null) {
                                state.handles.endDrag()
                                ctx.controller.endDrag()
                            } else if (grabbedBodyId != null) {
                                state.physics.releaseGrabbed()
                            } else {
                                state.setTouchPos(null)
                                if (node.args["onDragEnd"] != null) {
                                    val endV = state.camera.screenToView(lastPos.x.toDouble(), lastPos.y.toDouble(), state.scene.view, w, h)
                                    fireCanvasFn("onDragEnd", WRec.of("x" to WNum.of(endV.x), "y" to WNum.of(endV.y)))
                                    ctx.controller.endDrag()
                                }
                            }
                        }
                    },
            ) {
                // Reading frameVersion ONLY inside DrawScope keeps parent recompositions at ZERO!
                @Suppress("UNUSED_VARIABLE")
                val tick = state.frameVersion
                renderSnapshot(
                    snapshot = state.snapshot(),
                    view = state.scene.view,
                    camera = state.camera,
                    scheme = scheme,
                    dark = ctx.dark,
                    measurer = measurer,
                    activeHandleId = state.handles.activeHandleId,
                )
            }
        }
    }
}

private fun collectHandlePlaces(root: WNode): Map<String, Place> {
    val out = LinkedHashMap<String, Place>()
    fun walk(n: WNode) {
        if (n.type == "handle") {
            val id = (n.args["id"] as? com.echoflow.weave.core.eval.WStr)?.v ?: "handle"
            val place = n.places["value"]
            if (place != null) out[id] = place
        }
        for (c in n.children) walk(c)
    }
    walk(root)
    return out
}
