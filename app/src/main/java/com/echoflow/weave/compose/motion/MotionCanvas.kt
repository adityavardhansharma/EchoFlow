package com.echoflow.weave.compose.motion

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.echoflow.ui.theme.rememberReducedMotion
import com.echoflow.weave.compose.motion.MotionDrawRenderer.renderSnapshot
import com.echoflow.weave.compose.render.RenderCtx
import com.echoflow.weave.compose.render.str
import com.echoflow.weave.compose.render.word
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.Place
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WFn
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.motion.HandleMark
import com.echoflow.weave.core.motion.IconMark
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionScene
import com.echoflow.weave.core.motion.Vec2
import kotlinx.coroutines.launch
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
    allowExpand: Boolean = true,
    sharedState: MotionCanvasState? = null,
    canvasHeightOverride: Dp? = null,
    runFrameLoop: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val cover = node.word("fit") == "cover"

    // Resolve spring()/tween() WAnimated arguments on all marks before compiling to MotionScene
    val resolvedNode = resolveAnimatedTree(node)

    val compiled = remember(resolvedNode, ctx.controller.version) {
        MotionCompiler.compile(
            canvas = resolvedNode,
            formatter = ctx.formatter,
            callFn = { fn, args -> ctx.controller.callFn(fn, args) },
        )
    }

    // Preload real Material vector painters for all IconMarks in this Canvas
    val iconNames = remember(compiled) {
        compiled.allMarks().filterIsInstance<IconMark>().map { it.name }.distinct()
    }
    val iconPainters = iconNames.associateWith { name ->
        rememberVectorPainter(TokenResolver.icon(name))
    }

    // Key by node source statement or viewBox so live state updates preserve physics/clock/camera.
    // When expanded into the fullscreen stage dialog, share the exact same state & single frame loop.
    val stateKey = node.sourceStmt.ifEmpty { node.str("label") ?: "motion_canvas" }
    val state = sharedState ?: remember(stateKey) { MotionCanvasState(compiled, initialReducedMotion = reducedMotion) }
    var expandedStage by remember { mutableStateOf(false) }

    if (sharedState == null) {
        LaunchedEffect(compiled, reducedMotion) {
            state.updateScene(compiled, reducedMotion = reducedMotion)
        }
    }

    // Collect handle state places & mark-level onTap handlers directly from raw WNode tree
    val handlePlaces = remember(resolvedNode) { collectHandlePlaces(resolvedNode) }
    val markTapHandlers = remember(resolvedNode) { collectMarkTapHandlers(resolvedNode) }

    // 120fps zero-recomposition frame loop (single owner even when expanded; suspended when off-screen, paused, empty, or reducedMotion)
    val lifecycle = LocalLifecycleOwner.current
    val hasRenderableContent = compiled.marks.isNotEmpty() || compiled.beats.isNotEmpty()
    var stageVisible by remember { mutableStateOf(true) }
    val blockVisible = expandedStage || (stageVisible && (!ctx.controller.onScreen || ctx.controller.visibleFraction > 0f))

    // Hardware gravity/accelerometer sensor for `Canvas(tilt: true)` (only active while visible, playing & resumed)
    BindMotionTiltSensor(
        enabled = compiled.tilt && sharedState == null && runFrameLoop,
        active = blockVisible && !reducedMotion && state.isPlaying,
        onGravityChanged = { dir -> state.tiltGravityDir = dir },
    )
    val soundEngine = remember(state) { MotionSoundEngine() }

    LaunchedEffect(state, state.isPlaying, reducedMotion, hasRenderableContent, blockVisible, lifecycle, runFrameLoop, sharedState) {
        if (!runFrameLoop || sharedState != null || reducedMotion || !hasRenderableContent || !state.isPlaying || !blockVisible) return@LaunchedEffect
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            var lastAutoWriteNs = 0L
            var autoSpinDragging = false
            var lastImpactHapticNs = 0L
            try {
                while (true) {
                    withFrameNanos { now ->
                        if (!expandedStage && ctx.controller.onScreen && ctx.controller.visibleFraction <= 0f) {
                            if (autoSpinDragging) {
                                ctx.controller.endDrag()
                                autoSpinDragging = false
                            }
                            lastNanos = 0L
                            return@withFrameNanos
                        }
                        if (lastNanos != 0L) {
                            val dt = ((now - lastNanos) / 1_000_000_000.0).coerceIn(0.0, 0.05)
                            val updates = state.stepFrame(dt, reducedMotion)
                            val newImpacts = state.drainNewImpacts()
                            if (newImpacts.isNotEmpty()) {
                                if (state.scene.sound && !state.soundMuted) {
                                    soundEngine.trigger(newImpacts)
                                }
                                if ((state.scene.tilt || state.scene.sound) &&
                                    now - lastImpactHapticNs >= 90_000_000L &&
                                    newImpacts.any { it.intensity >= 0.45 }
                                ) {
                                    lastImpactHapticNs = now
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                            // Throttle autoSpin state writebacks to ~20Hz so reactive text readouts stay crisp without churn
                            if (updates.isNotEmpty() && now - lastAutoWriteNs >= 50_000_000L) {
                                lastAutoWriteNs = now
                                val beatKey = if (state.scene.hasBeats) state.snapshot().beatIndex else null
                                for (u in updates) {
                                    val place = handlePlaces[beatKey to u.handleId]
                                        ?: handlePlaces[null to u.handleId]
                                        ?: u.placeState?.let { Place(it, emptyList()) }
                                    if (place != null) {
                                        ctx.controller.input(place, WNum.of(u.scalarValue), drag = true)
                                        autoSpinDragging = true
                                    }
                                }
                            }
                        }
                        lastNanos = now
                    }
                }
            } finally {
                if (autoSpinDragging) ctx.controller.endDrag()
            }
        }
    }

    val canvasHeight = canvasHeightOverride ?: TokenResolver.heightOr(node.args["h"], "l", ctx.screenHeight)
    val stageShape = RoundedCornerShape(18.dp)

    if (expandedStage && allowExpand) {
        val expandedHeight = (ctx.screenHeight * 0.52f).coerceIn(220.dp, 520.dp)
        Dialog(
            onDismissRequest = { expandedStage = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                shape = RoundedCornerShape(24.dp),
            ) {
                Column(
                    Modifier
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = node.str("label") ?: "Interactive Stage",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        IconButton(onClick = { expandedStage = false }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close stage", tint = scheme.onSurfaceVariant)
                        }
                    }
                    MotionCanvas(
                        node = node,
                        ctx = ctx,
                        modifier = Modifier.fillMaxWidth(),
                        allowExpand = false,
                        sharedState = state,
                        canvasHeightOverride = expandedHeight,
                        runFrameLoop = false,
                    )
                }
            }
        }
    }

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
                    .onGloballyPositioned { coords ->
                        stageVisible = coords.isAttached && coords.size.height > 0 && coords.boundsInWindow().height > 0f
                    }
                    .semantics { contentDescription = node.str("label") ?: "Interactive motion canvas" }
                    .pointerInput(state, compiled.interactiveCamera, markTapHandlers, cover, reducedMotion) {
                        val minTouchPx = with(density) { 48.dp.toPx() }
                        detectTapGestures(
                            onDoubleTap = {
                                if (compiled.interactiveCamera) {
                                    state.camera.resetUserOverride()
                                    state.refreshNow(reducedMotion)
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            },
                            onTap = { off ->
                                val w = size.width.toDouble()
                                val h = size.height.toDouble()
                                val v = state.camera.screenToView(
                                    off.x.toDouble(),
                                    off.y.toDouble(),
                                    state.scene.view,
                                    w,
                                    h,
                                    cover,
                                )
                                // Check topmost mark-level onTap action before falling back to Canvas onTap
                                val snap = state.snapshot()
                                val ppu = state.camera.pixelsPerUnit(state.scene.view, w, h, cover).coerceAtLeast(1e-3)
                                val minHalfView = (minTouchPx * 0.5) / ppu
                                val markHit = findTappedMarkAction(
                                    v = v,
                                    minHalfView = minHalfView,
                                    snapMarks = snap.marks,
                                    activeBeatIndex = snap.beatIndex,
                                    hasBeats = state.scene.hasBeats,
                                    handlers = markTapHandlers,
                                )
                                if (markHit != null) {
                                    ctx.fire(markHit)
                                } else {
                                    fireCanvasFn("onTap", WRec.of("x" to WNum.of(v.x), "y" to WNum.of(v.y)))
                                }
                            },
                        )
                    }
                    .pointerInput(state, handlePlaces, compiled.interactiveCamera, cover, reducedMotion) {
                        val minTouchPx = with(density) { 48.dp.toPx() }
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toDouble()
                            val h = size.height.toDouble()
                            val downView = state.camera.screenToView(down.position.x.toDouble(), down.position.y.toDouble(), state.scene.view, w, h, cover)
                            val ppu = state.camera.pixelsPerUnit(state.scene.view, w, h, cover).coerceAtLeast(1e-3)
                            val hitRadView = max(6.0, (minTouchPx * 0.55) / ppu)

                            val snap = state.snapshot()
                            var activeHandle: HandleMark? = state.handles.hitTest(downView, snap.marks, minHitRadius = hitRadView)
                            var grabbedBodyId: String? = null
                            var canvasDragStarted = false
                            var lastEventTimeNs = System.nanoTime()
                            var lastPos = down.position

                            try {
                                if (activeHandle != null) {
                                    val u = state.handles.beginDrag(activeHandle, downView, state.scene.view)
                                    state.refreshNow(reducedMotion)
                                    if (u.hapticTick) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    val beatKey = if (state.scene.hasBeats) snap.beatIndex else null
                                    val place = handlePlaces[beatKey to u.handleId]
                                        ?: handlePlaces[null to u.handleId]
                                        ?: u.placeState?.let { Place(it, emptyList()) }
                                    if (place != null) ctx.controller.input(place, WNum.of(u.scalarValue), drag = true)
                                    down.consume()
                                } else {
                                    val hitBody = state.physics.hitTest(downView, minHitRadius = hitRadView)
                                    if (hitBody != null) {
                                        state.physics.grabBody(hitBody.id, downView)
                                        state.refreshNow(reducedMotion)
                                        grabbedBodyId = hitBody.id
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        down.consume()
                                    } else {
                                        state.setTouchPos(downView)
                                    }
                                }

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break

                                    val nowNs = System.nanoTime()
                                    val dtSec = ((nowNs - lastEventTimeNs) / 1_000_000_000.0).coerceIn(0.002, 0.05)
                                    lastEventTimeNs = nowNs

                                    // Two-finger pinch-zoom & pan camera AND/OR Canvas onPinch callback
                                    if (pressed.size >= 2 && activeHandle == null && grabbedBodyId == null && (compiled.interactiveCamera || node.args["onPinch"] != null)) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        if (node.args["onPinch"] != null && zoom != 1f) {
                                            val centroid = event.calculateCentroid(useCurrent = true)
                                            if (centroid != Offset.Unspecified) {
                                                val cv = state.camera.screenToView(centroid.x.toDouble(), centroid.y.toDouble(), state.scene.view, w, h, cover)
                                                fireCanvasFn(
                                                    "onPinch",
                                                    WRec.of("scale" to WNum.of(zoom.toDouble()), "cx" to WNum.of(cv.x), "cy" to WNum.of(cv.y)),
                                                )
                                            }
                                        }
                                        if (compiled.interactiveCamera) {
                                            if (zoom != 1f) state.camera.zoomBy(zoom.toDouble())
                                            if (pan != Offset.Zero) {
                                                val curPpu = state.camera.pixelsPerUnit(state.scene.view, w, h, cover).coerceAtLeast(1e-3)
                                                state.camera.panByViewDelta(pan.x / curPpu, pan.y / curPpu, state.scene.view)
                                            }
                                            state.refreshNow(reducedMotion)
                                        }
                                        pressed.forEach { it.consume() }
                                        continue
                                    }

                                    val primary = pressed.first()
                                    val delta = primary.positionChange()
                                    lastPos = primary.position
                                    val curView = state.camera.screenToView(primary.position.x.toDouble(), primary.position.y.toDouble(), state.scene.view, w, h, cover)

                                    when {
                                        activeHandle != null -> {
                                            val u = state.handles.dragTo(activeHandle, curView, state.scene.view)
                                            state.refreshNow(reducedMotion)
                                            if (u.hapticTick) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            val beatKey = if (state.scene.hasBeats) state.snapshot().beatIndex else null
                                            val place = handlePlaces[beatKey to u.handleId]
                                                ?: handlePlaces[null to u.handleId]
                                                ?: u.placeState?.let { Place(it, emptyList()) }
                                            if (place != null) ctx.controller.input(place, WNum.of(u.scalarValue), drag = true)
                                            primary.consume()
                                        }
                                        grabbedBodyId != null -> {
                                            state.physics.moveGrabbed(curView, dtSec, state.scene.view)
                                            state.refreshNow(reducedMotion)
                                            primary.consume()
                                        }
                                        else -> {
                                            state.setTouchPos(curView)
                                            if (compiled.interactiveCamera && delta != Offset.Zero) {
                                                val curPpu = state.camera.pixelsPerUnit(state.scene.view, w, h, cover).coerceAtLeast(1e-3)
                                                state.camera.panByViewDelta(delta.x / curPpu, delta.y / curPpu, state.scene.view)
                                                state.refreshNow(reducedMotion)
                                                primary.consume()
                                            } else if ((node.args["onDrag"] != null || node.args["onDragEnd"] != null) && delta != Offset.Zero) {
                                                if (!canvasDragStarted) {
                                                    val moved = (primary.position - down.position).getDistance()
                                                    if (moved >= touchSlop) {
                                                        canvasDragStarted = true
                                                        if (node.args["onDrag"] != null) {
                                                            fireCanvasFn(
                                                                "onDrag",
                                                                WRec.of("x" to WNum.of(downView.x), "y" to WNum.of(downView.y), "dx" to WNum(0.0), "dy" to WNum(0.0), "start" to WBool.TRUE),
                                                            )
                                                        }
                                                    }
                                                }
                                                if (canvasDragStarted) {
                                                    if (node.args["onDrag"] != null) {
                                                        val curPpu = state.camera.pixelsPerUnit(state.scene.view, w, h, cover).coerceAtLeast(1e-3)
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
                                                    }
                                                    primary.consume()
                                                }
                                            }
                                        }
                                    }
                                }
                            } finally {
                                // Always release handles, grabbed bodies, touchPos & controller drag even on cancellation
                                if (activeHandle != null) {
                                    state.handles.endDrag()
                                    state.refreshNow(reducedMotion)
                                    ctx.controller.endDrag()
                                } else if (grabbedBodyId != null) {
                                    state.physics.releaseGrabbed()
                                    state.refreshNow(reducedMotion)
                                } else {
                                    state.setTouchPos(null)
                                    if (canvasDragStarted) {
                                        if (node.args["onDragEnd"] != null) {
                                            val endV = state.camera.screenToView(lastPos.x.toDouble(), lastPos.y.toDouble(), state.scene.view, w, h, cover)
                                            fireCanvasFn("onDragEnd", WRec.of("x" to WNum.of(endV.x), "y" to WNum.of(endV.y)))
                                        }
                                        ctx.controller.endDrag()
                                    }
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
                    cover = cover,
                    iconPainters = iconPainters,
                )
            }

            // Top-start status pills (Zoom badge + active Tilt sensor badge)
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (compiled.interactiveCamera) {
                    CameraZoomBadge(
                        state = state,
                        reducedMotion = reducedMotion,
                        onReset = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                    )
                }
                if (compiled.tilt && !reducedMotion) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.ScreenRotation,
                                contentDescription = "Tilt physics active",
                                tint = scheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "Tilt",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Top-end stage controls (sound mute toggle + 1-tap studio card share + fullscreen expand)
            Row(
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (compiled.sound) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                state.soundMuted = !state.soundMuted
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.soundMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (state.soundMuted) "Unmute physics audio" else "Mute physics audio",
                                tint = if (state.soundMuted) scheme.onSurfaceVariant else scheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                if (compiled.hasBeats || compiled.physics || compiled.interactiveCamera || compiled.hasContinuousMotion) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val snap = state.snapshot()
                                val frozenSnap = snap.copy(
                                    particles = snap.particles.map { it.copy() },
                                    trails = snap.trails.map { it.copy(points = it.points.toList()) },
                                    impacts = snap.impacts.map { it.copy() },
                                )
                                val badge = if (compiled.hasBeats) "Beat ${frozenSnap.beatIndex + 1}/${compiled.beats.size}" else null
                                val title = node.str("label") ?: "EchoFlow Visual"
                                val palette = MotionCardExporter.paletteFromScheme(scheme)
                                val liveCamera = com.echoflow.weave.core.motion.CameraTarget(
                                    center = state.camera.effectiveCenter(),
                                    zoom = state.camera.effectiveZoom(),
                                )
                                scope.launch {
                                    val ok = MotionCardExporter.shareStudioCard(
                                        context = context,
                                        scene = state.scene,
                                        title = title,
                                        caption = frozenSnap.caption,
                                        beatBadge = badge,
                                        timeMs = state.timelineMs,
                                        palette = palette,
                                        liveMarks = frozenSnap.marks,
                                        liveCamera = liveCamera,
                                        liveSnapshot = frozenSnap,
                                    )
                                    if (!ok) ctx.controller.flashChip("Couldn't share visual card")
                                }
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = "Share visual card",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                if (allowExpand && (compiled.hasBeats || compiled.physics || compiled.interactiveCamera)) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                expandedStage = true
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Fullscreen,
                                contentDescription = "Expand motion stage",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Synced narration caption pill for beat-driven explainers
        if (compiled.captions && compiled.hasBeats && state.activeCaption.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            MotionCaptionCard(
                beatIndex = state.activeBeatIndex,
                beatCount = compiled.beats.size,
                caption = state.activeCaption,
            )
        }

        // Mobile playback controls dock (scrubber + Play/Pause + Step ◀/▶ + speed chip)
        if (compiled.controls && (compiled.hasBeats || compiled.hasContinuousMotion)) {
            Spacer(Modifier.height(8.dp))
            MotionPlaybackDock(
                state = state,
                reducedMotion = reducedMotion,
                onHaptic = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
            )
        }
    }
}

@Composable
private fun CameraZoomBadge(
    state: MotionCanvasState,
    reducedMotion: Boolean,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_VARIABLE")
    val tick = state.frameVersion
    val curZoom = state.camera.effectiveZoom()
    if (kotlin.math.abs(curZoom - 1.0) <= 0.08) return
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = scheme.surfaceContainerHigh.copy(alpha = 0.88f),
        modifier = modifier.clickable {
            state.camera.resetUserOverride()
            state.refreshNow(reducedMotion)
            onReset()
        },
    ) {
        Text(
            text = String.format(java.util.Locale.US, "%.1f×", curZoom),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun MotionCaptionCard(
    beatIndex: Int,
    beatCount: Int,
    caption: String,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = scheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = scheme.primaryContainer,
            ) {
                Text(
                    text = "${beatIndex + 1}/$beatCount",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            AnimatedContent(
                targetState = caption,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "motionCaption",
                modifier = Modifier.weight(1f),
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun MotionPlaybackDock(
    state: MotionCanvasState,
    reducedMotion: Boolean,
    onHaptic: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val scene = state.scene

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Beat-notched interactive scrubber bar
            if (scene.hasBeats) {
                val totalMs = scene.totalDurationMs.coerceAtLeast(1L).toFloat()
                val beatNotches = remember(scene.beats) {
                    var acc = 0L
                    scene.beats.dropLast(1).map { b ->
                        acc += b.durationMs
                        (acc / totalMs).coerceIn(0.02f, 0.98f)
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .semantics { contentDescription = "Motion timeline scrubber" }
                        .pointerInput(scene, reducedMotion) {
                            detectTapGestures { off ->
                                val frac = (off.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                state.seekToFraction(frac, reducedMotion)
                                onHaptic()
                            }
                        }
                        .pointerInput(scene, reducedMotion) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val frac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                state.seekToFraction(frac, reducedMotion)
                            }
                        },
                ) {
                    val trackH = 5.dp.toPx()
                    val cy = size.height * 0.5f
                    val corner = CornerRadius(trackH * 0.5f)
                    drawRoundRect(
                        color = scheme.surfaceContainerHighest,
                        topLeft = Offset(0f, cy - trackH * 0.5f),
                        size = Size(size.width, trackH),
                        cornerRadius = corner,
                    )
                    val filledW = (size.width * state.totalProgress).coerceIn(0f, size.width)
                    if (filledW > 0f) {
                        drawRoundRect(
                            color = scheme.primary,
                            topLeft = Offset(0f, cy - trackH * 0.5f),
                            size = Size(filledW, trackH),
                            cornerRadius = corner,
                        )
                    }
                    for (notch in beatNotches) {
                        val nx = size.width * notch
                        drawCircle(scheme.surface, radius = 2.5.dp.toPx(), center = Offset(nx, cy))
                    }
                    // Scrubber thumb
                    drawCircle(scheme.primary, radius = 6.5.dp.toPx(), center = Offset(filledW, cy))
                    drawCircle(scheme.onPrimary, radius = 2.5.dp.toPx(), center = Offset(filledW, cy))
                }
            }

            // Dedicated horizontally scrollable beat chapter pills so transport controls never clip on narrow screens
            if (scene.hasBeats && scene.beats.size >= 2) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    scene.beats.forEachIndexed { idx, _ ->
                        val active = idx == state.activeBeatIndex
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) scheme.primary else scheme.surfaceContainerHighest,
                            modifier = Modifier
                                .height(22.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    state.stepBeat(idx - state.activeBeatIndex, reducedMotion)
                                    onHaptic()
                                },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = if (active) 10.dp else 8.dp),
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Transport controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.primary,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                state.togglePlay()
                                onHaptic()
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = scheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (scene.hasBeats) {
                        IconButton(
                            onClick = { state.stepBeat(-1, reducedMotion); onHaptic() },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous beat",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { state.stepBeat(1, reducedMotion); onHaptic() },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next beat",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (scene.interactiveCamera) {
                        IconButton(
                            onClick = {
                                state.camera.resetUserOverride()
                                state.refreshNow(reducedMotion)
                                onHaptic()
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CenterFocusStrong,
                                contentDescription = "Reset camera",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    // Speed chip: 0.5x / 1x / 2x
                    val speedText = when {
                        state.speedMultiplier < 0.75f -> "0.5×"
                        state.speedMultiplier > 1.5f -> "2×"
                        else -> "1×"
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.surfaceContainerHighest,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                state.cycleSpeed()
                                onHaptic()
                            },
                    ) {
                        Text(
                            text = speedText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun collectHandlePlaces(root: WNode): Map<Pair<Int?, String>, Place> {
    val out = LinkedHashMap<Pair<Int?, String>, Place>()
    var beatIdx = 0
    fun walk(n: WNode, beat: Int?) {
        if (n.type == "handle") {
            val id = (n.args["id"] as? com.echoflow.weave.core.eval.WStr)?.v ?: "handle"
            val place = n.places["value"] ?: n.places.values.firstOrNull()
            if (place != null) out[beat to id] = place
        }
        for (c in n.children) walk(c, beat)
    }
    for (c in root.children) {
        if (c.type == "beat") {
            val b = beatIdx++
            for (bc in c.children) walk(bc, b)
        } else {
            walk(c, null)
        }
    }
    return out
}

@Composable
private fun resolveAnimatedTree(node: WNode): WNode {
    val resolvedArgs = androidx.compose.runtime.key(node.key) {
        WeaveAnimValues.resolveAnimatedNumbers(node)
    }
    val nextChildren = if (node.children.isEmpty()) node.children else node.children.map { child ->
        androidx.compose.runtime.key(child.key) { resolveAnimatedTree(child) }
    }
    val childrenChanged = nextChildren.indices.any { nextChildren[it] !== node.children[it] }
    if (resolvedArgs.isEmpty() && !childrenChanged) return node
    val mergedArgs = if (resolvedArgs.isEmpty()) node.args else LinkedHashMap(node.args).apply {
        for ((k, v) in resolvedArgs) this[k] = WNum.of(v)
    }
    return WNode(
        type = node.type,
        args = mergedArgs,
        children = nextChildren,
        key = node.key,
        sourceStmt = node.sourceStmt,
        places = node.places,
        waiting = node.waiting,
        error = node.error,
        anims = node.anims,
    )
}

private data class MarkTapTarget(
    val beatIndex: Int?,
    val id: String?,
    val markIndexInScope: Int,
    val action: WValue,
)

private fun collectMarkTapHandlers(canvas: WNode): List<MarkTapTarget> {
    val out = ArrayList<MarkTapTarget>()
    var beatIdx = 0
    var topIdx = 0
    fun walk(n: WNode, beat: Int?, idx: Int) {
        val action = n.args["onTap"]
        if (action != null) {
            val id = (n.args["id"] as? com.echoflow.weave.core.eval.WStr)?.v
            out += MarkTapTarget(beatIndex = beat, id = id, markIndexInScope = idx, action = action)
        }
        n.children.forEachIndexed { ci, child -> walk(child, beat, ci) }
    }
    for (child in canvas.children) {
        if (child.type == "beat") {
            var bMarkIdx = 0
            for (m in child.children) {
                if (m.type != "camera") {
                    walk(m, beatIdx, bMarkIdx)
                    bMarkIdx++
                }
            }
            beatIdx++
        } else if (child.type != "camera") {
            walk(child, null, topIdx)
            topIdx++
        }
    }
    return out
}

private fun findTappedMarkAction(
    v: Vec2,
    minHalfView: Double,
    snapMarks: List<com.echoflow.weave.core.motion.MotionMark>,
    activeBeatIndex: Int,
    hasBeats: Boolean,
    handlers: List<MarkTapTarget>,
): WValue? {
    if (handlers.isEmpty()) return null
    val scopeHandlers = handlers.filter { it.beatIndex == (if (hasBeats) activeBeatIndex else null) }
    if (scopeHandlers.isEmpty()) return null
    val byId = scopeHandlers.filter { it.id != null }.associate { it.id!! to it.action }
    val byTopIndex = scopeHandlers.filter { it.id == null }.associate { it.markIndexInScope to it.action }

    val flat = MotionScene.flattenWithBounds(snapMarks)
    for (i in flat.indices.reversed()) {
        val (mark, bounds) = flat[i]
        if (bounds == null || mark.opacity <= 0.05) continue
        val action = mark.id?.let { byId[it] } ?: byTopIndex[i] ?: continue
        val padX = max(0.0, minHalfView - bounds.width * 0.5)
        val padY = max(0.0, minHalfView - bounds.height * 0.5)
        if (v.x in (bounds.left - padX)..(bounds.right + padX) && v.y in (bounds.top - padY)..(bounds.bottom + padY)) {
            return action
        }
    }
    return null
}
