package com.echoflow.kine.compose

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.echoflow.kine.core.BeatGrid
import com.echoflow.kine.core.KineColor
import com.echoflow.kine.core.ScalarTrack
import com.echoflow.kine.lang.KineDiagnostic
import com.echoflow.kine.runtime.CameraRigCompiled
import com.echoflow.kine.runtime.KineCompiler
import com.echoflow.kine.runtime.KineEvaluator
import com.echoflow.kine.runtime.KineFrame
import com.echoflow.kine.runtime.KineInteractiveState
import com.echoflow.kine.runtime.KineProgram
import com.echoflow.kine.runtime.KineStageConfig
import com.echoflow.kine.runtime.ParamValue
import com.echoflow.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared playback & interactive state for one KINE stage.
 * Shared seamlessly between the inline card and the fullscreen Cinema Stage modal so
 * expanding never resets playhead, speed, params, or active touch springs.
 */
@Stable
class KinePlayerState(
    initialProgram: KineProgram,
    initialPlaying: Boolean = true,
    initialTimeSec: Double = 0.0,
) {
    var program: KineProgram by mutableStateOf(initialProgram)
    var timeSec: Double by mutableDoubleStateOf(initialTimeSec)
    var interactiveClockSec: Double = 0.0
    var playing: Boolean by mutableStateOf(initialPlaying)
    var soundEnabled: Boolean by mutableStateOf(false)
    var speed: Double by mutableDoubleStateOf(1.0)
    var touchActive: Boolean by mutableStateOf(false)
    var frameTick: Int by mutableIntStateOf(0)
    val interactive = KineInteractiveState()
    val paramOverrides = mutableStateMapOf<String, ParamValue>()
    val foleySession = KineFoleyEngine.createSession()

    @Volatile
    var latestFrame: KineFrame = KineEvaluator.evaluate(initialProgram, initialTimeSec)
        private set

    fun updateProgram(newProgram: KineProgram, resetTime: Boolean = false) {
        program = newProgram
        if (resetTime) {
            timeSec = 0.0
            interactive.clear()
            touchActive = false
        } else {
            val dur = newProgram.stage.durationSec.coerceAtLeast(0.01)
            if (timeSec > dur) timeSec = timeSec % dur
        }
        evaluateNow()
    }

    fun evaluateNow(): KineFrame {
        val f = KineEvaluator.evaluate(program, timeSec, interactive, interactiveClockSec)
        latestFrame = f
        frameTick++
        return f
    }

    fun dispatchTouch(event: String, sx: Double, sy: Double): Boolean {
        val cues = KineEvaluator.dispatchInteraction(
            program, event, sx, sy, timeSec, interactive, interactiveClockSec
        )
        if (soundEnabled) cues.forEach { foleySession.play(it) }
        touchActive = interactive.hasActiveMotion(interactiveClockSec)
        evaluateNow()
        return cues.isNotEmpty() || touchActive
    }

    fun setSound(enabled: Boolean) {
        soundEnabled = enabled
        if (!enabled) foleySession.stopAll()
    }

    fun setPlayingState(play: Boolean) {
        playing = play
        if (!play) foleySession.stopAll()
    }

    fun step(dtSec: Double) {
        val clampedDt = dtSec.coerceIn(0.0, 0.05)
        interactiveClockSec += clampedDt
        if (playing) {
            val prev = timeSec
            val dur = program.stage.durationSec.coerceAtLeast(0.01)
            val nextRaw = prev + clampedDt * speed
            val next = if (program.stage.loop) {
                nextRaw % dur
            } else {
                if (nextRaw >= dur) {
                    playing = false
                    dur
                } else {
                    nextRaw
                }
            }
            timeSec = next
            if (soundEnabled && clampedDt > 0.0) {
                val cues = KineEvaluator.collectFoleyBetween(program, prev, next)
                for (c in cues) foleySession.play(c)
            }
        }
        if (touchActive) {
            interactive.pruneExpiredPulses(interactiveClockSec)
            touchActive = interactive.hasActiveMotion(interactiveClockSec)
        }
        evaluateNow()
    }

    fun seekToFraction(fraction: Float) {
        val dur = program.stage.durationSec.coerceAtLeast(0.01)
        timeSec = (fraction.coerceIn(0f, 1f) * dur)
        evaluateNow()
    }

    fun restart() {
        foleySession.stopAll()
        timeSec = 0.0
        interactive.clear()
        touchActive = false
        playing = true
        if (soundEnabled) {
            for (c in program.foleyCues) {
                if (c.timeSec == 0.0) foleySession.play(c)
            }
        }
        evaluateNow()
    }

    fun cycleSpeed() {
        speed = when {
            speed < 0.75 -> 1.0
            speed < 1.25 -> 1.5
            speed < 1.75 -> 2.0
            else -> 0.5
        }
    }
}

private fun safeCompileKine(source: String, params: Map<String, ParamValue>): KineProgram =
    runCatching { KineCompiler.compile(source, params) }.getOrElse { err ->
        val stage = KineStageConfig(
            width = 960.0,
            height = 540.0,
            grid = BeatGrid(),
            durationSec = 4.0,
            background = KineColor.INK_GROUND,
            loop = true,
            grain = 0.0,
            vignette = 0.0,
            shutterDeg = 0.0,
            contrast = 1.0,
            saturation = 1.0,
            letterbox = 0.0,
        )
        KineProgram(
            stage = stage,
            params = emptyList(),
            routes = emptyMap(),
            actors = emptyList(),
            camera = CameraRigCompiled(
                x = ScalarTrack.constant(480.0),
                y = ScalarTrack.constant(270.0),
                zoom = ScalarTrack.constant(1.0),
                rollDeg = ScalarTrack.constant(0.0),
                shakes = emptyList(),
            ),
            foleyCues = emptyList(),
            inkPulses = emptyList(),
            handlers = emptyList(),
            diagnostics = listOf(
                KineDiagnostic(
                    KineDiagnostic.Severity.ERROR,
                    "compile_exception",
                    err.message ?: "Failed to compile KINE source",
                )
            ),
            source = source,
        )
    }

private fun reducedMotionStillSec(program: KineProgram): Double {
    val dur = program.stage.durationSec.coerceAtLeast(0.1)
    return kotlin.math.min(dur * 0.65, kotlin.math.max(0.0, dur - 0.5))
}

private val STUDIO_SWATCHES = listOf(
    KineColor(0xFFFF4D2E.toInt()),
    KineColor(0xFFC8FF3D.toInt()),
    KineColor(0xFF38BDF8.toInt()),
    KineColor(0xFFA78BFA.toInt()),
    KineColor(0xFFFBBF24.toInt()),
    KineColor(0xFF34D399.toInt()),
    KineColor(0xFFFB7185.toInt()),
)

/**
 * Interactive 120fps KINE Cinema Studio Player.
 *
 * Hosts the live hardware-accelerated canvas, touch interactivity, BeatGrid timeline scrubber,
 * live `FilmParams` drawer, Source & Motion Quality Lint inspector, HD PNG share, and fullscreen modal.
 */
@Composable
fun KinePlayer(
    source: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    externalParams: Map<String, ParamValue> = emptyMap(),
    streaming: Boolean = false,
    showControls: Boolean = true,
    isVisible: Boolean = true,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var resumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val reducedMotion = rememberReducedMotion()
    val initialProgram = remember { safeCompileKine(source, externalParams) }
    val state = remember {
        KinePlayerState(
            initialProgram = initialProgram,
            initialPlaying = !reducedMotion,
            initialTimeSec = if (reducedMotion) reducedMotionStillSec(initialProgram) else 0.0,
        )
    }

    // Stop active foley voices whenever the player is disposed, backgrounded, or scrolled off-screen
    DisposableEffect(state) {
        onDispose { state.foleySession.stopAll() }
    }
    LaunchedEffect(resumed, isVisible) {
        if (!resumed || !isVisible) state.foleySession.stopAll()
    }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            state.setPlayingState(false)
            state.timeSec = reducedMotionStillSec(state.program)
            state.evaluateNow()
        }
    }

    // Recompile whenever source, externalParams, or user paramOverrides change
    val overrideSnapshot = state.paramOverrides.toMap()
    LaunchedEffect(source, externalParams, overrideSnapshot) {
        val merged = externalParams + overrideSnapshot
        val compiled = safeCompileKine(source, merged)
        state.updateProgram(compiled, resetTime = false)
        if (reducedMotion && !state.playing) {
            state.timeSec = reducedMotionStillSec(compiled)
            state.evaluateNow()
        }
    }

    // Zero-recomposition 120fps frame loop (reduced motion starts paused on a hero still frame; manual Play still works)
    val shouldRun = resumed && isVisible && (state.playing || state.touchActive)
    LaunchedEffect(shouldRun) {
        if (!shouldRun) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = (now - lastNanos) / 1_000_000_000.0
                    state.step(dt)
                }
                lastNanos = now
            }
        }
    }

    var showParams by remember { mutableStateOf(false) }
    var showInspector by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    val program = state.program
    val aspect = (program.stage.width / program.stage.height.coerceAtLeast(1.0)).toFloat().coerceIn(0.6f, 2.4f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0A0A12))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp)),
    ) {
        // Optional subtle studio header bar
        if (title != null || streaming) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF10101C))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (streaming) Color(0xFFFBBF24) else Color(0xFFC8FF3D)),
                    )
                    Text(
                        text = title ?: "KINE MOTION",
                        color = Color(0xFFF5F2EB),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${program.stage.grid.safeBpm.roundToInt()} BPM · ${"%.1f".format(program.stage.durationSec)}s",
                    color = Color(0xFF8E8D9E),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        // Live 120fps Interactive Stage Canvas
        KineStageCanvas(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect),
            onHaptic = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
        )

        // Cinema Dock Controls
        if (showControls) {
            KineCinemaDock(
                state = state,
                showParams = showParams,
                showInspector = showInspector,
                onToggleParams = { showParams = !showParams; if (showParams) showInspector = false },
                onToggleInspector = { showInspector = !showInspector; if (showInspector) showParams = false },
                onExpand = { expanded = true },
                onShare = {
                    scope.launch {
                        KineFrameExporter.shareFrame(context, state.latestFrame, title ?: "KINE Frame")
                    }
                },
            )
        }

        // Live FilmParams Drawer
        AnimatedVisibility(visible = showParams && program.params.isNotEmpty()) {
            KineParamsDrawer(state = state)
        }

        // Source & Motion Quality Linter Drawer
        AnimatedVisibility(visible = showInspector) {
            KineInspectorDrawer(program = program)
        }
    }

    // Fullscreen Cinema Stage Modal (shares exact `state` — zero lost progress!)
    if (expanded) {
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF06060B))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title ?: "KINE Cinema Stage",
                        color = Color(0xFFF5F2EB),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x22FFFFFF))
                            .clickable { expanded = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                KineStageCanvas(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(16.dp)),
                    onHaptic = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                )

                KineCinemaDock(
                    state = state,
                    showParams = showParams,
                    showInspector = showInspector,
                    onToggleParams = { showParams = !showParams; if (showParams) showInspector = false },
                    onToggleInspector = { showInspector = !showInspector; if (showInspector) showParams = false },
                    onExpand = null,
                    onShare = {
                        scope.launch {
                            KineFrameExporter.shareFrame(context, state.latestFrame, title ?: "KINE Frame")
                        }
                    },
                )

                if (showParams && program.params.isNotEmpty()) {
                    KineParamsDrawer(state = state)
                }
                if (showInspector) {
                    KineInspectorDrawer(program = program)
                }
            }
        }
    }
}

@Composable
private fun KineStageCanvas(
    state: KinePlayerState,
    modifier: Modifier = Modifier,
    onHaptic: () -> Unit,
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val hasTap = state.program.handlers.any { it.event.equals("tap", true) }
    val hasDrag = state.program.handlers.any { it.event.equals("drag", true) }

    Box(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .pointerInput(state, hasTap) {
                detectTapGestures { offset ->
                    val frame = state.latestFrame
                    val vp = KineDrawRenderer.computeViewport(
                        canvasSize.width.toFloat(),
                        canvasSize.height.toFloat(),
                        frame.stage.width.toFloat(),
                        frame.stage.height.toFloat(),
                    )
                    val (sx, sy) = vp.screenToStage(
                        offset.x, offset.y,
                        frame.camera.x, frame.camera.y, frame.camera.zoom, frame.camera.rollDeg,
                    )
                    if (hasTap) {
                        state.dispatchTouch("tap", sx, sy)
                        onHaptic()
                    } else {
                        state.setPlayingState(!state.playing)
                    }
                }
            }
            .then(
                if (hasDrag) {
                    Modifier.pointerInput(state) {
                        detectDragGestures { change, _ ->
                            val offset = change.position
                            val frame = state.latestFrame
                            val vp = KineDrawRenderer.computeViewport(
                                canvasSize.width.toFloat(),
                                canvasSize.height.toFloat(),
                                frame.stage.width.toFloat(),
                                frame.stage.height.toFloat(),
                            )
                            val (sx, sy) = vp.screenToStage(
                                offset.x, offset.y,
                                frame.camera.x, frame.camera.y, frame.camera.zoom, frame.camera.rollDeg,
                            )
                            state.dispatchTouch("drag", sx, sy)
                        }
                    }
                } else {
                    Modifier
                }
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read frameTick so ONLY this draw scope invalidates at 120fps
            @Suppress("UNUSED_VARIABLE")
            val tick = state.frameTick
            val frame = state.latestFrame
            drawIntoCanvas { composeCanvas ->
                KineDrawRenderer.render(composeCanvas.nativeCanvas, size.width, size.height, frame)
            }
        }

        // Subtle interactive hint pill when composition supports tap/drag
        if (hasTap || hasDrag) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x6609090F))
                    .border(0.75.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (hasDrag) "Touch & Drag" else "Tap Stage",
                    color = Color(0xCCFFFFFF),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun KineCinemaDock(
    state: KinePlayerState,
    showParams: Boolean,
    showInspector: Boolean,
    onToggleParams: () -> Unit,
    onToggleInspector: () -> Unit,
    onExpand: (() -> Unit)?,
    onShare: () -> Unit,
) {
    val program = state.program
    val dur = program.stage.durationSec.coerceAtLeast(0.01)
    val frac = (state.timeSec / dur).toFloat().coerceIn(0f, 1f)
    val hasSound = program.foleyCues.isNotEmpty() || program.handlers.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0E0E18))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // BeatGrid Scrubber with beat ticks & cue diamonds
        var barW by remember { mutableIntStateOf(1) }
        val beats = remember(program) { program.stage.grid.beatMarkers(dur) }
        val cues = program.cueMarkersSec

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .onSizeChanged { barW = it.width.coerceAtLeast(1) }
                .pointerInput(program) {
                    detectTapGestures { pos ->
                        state.seekToFraction(pos.x / barW.toFloat())
                    }
                }
                .pointerInput(program) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        state.seekToFraction(change.position.x / barW.toFloat())
                    }
                },
        ) {
            val cy = size.height * 0.52f
            // Track background
            drawLine(
                color = Color(0x28FFFFFF),
                start = Offset(0f, cy),
                end = Offset(size.width, cy),
                strokeWidth = 3f,
            )
            // Beat ticks
            beats.forEachIndexed { idx, bSec ->
                val bx = ((bSec / dur) * size.width).toFloat().coerceIn(0f, size.width)
                val isBar = idx % program.stage.grid.beatsPerBar == 0
                val halfH = if (isBar) 6.5f else 3.5f
                drawLine(
                    color = if (isBar) Color(0x55FFFFFF) else Color(0x24FFFFFF),
                    start = Offset(bx, cy - halfH),
                    end = Offset(bx, cy + halfH),
                    strokeWidth = if (isBar) 1.5f else 1f,
                )
            }
            // Active progress bar
            val px = frac * size.width
            drawLine(
                color = Color(0xFFFF4D2E),
                start = Offset(0f, cy),
                end = Offset(px, cy),
                strokeWidth = 3.5f,
            )
            // Foley / pulse cue diamonds
            for (cSec in cues) {
                val cx = ((cSec / dur) * size.width).toFloat().coerceIn(2f, size.width - 2f)
                val diamond = Path().apply {
                    moveTo(cx, cy - 5f)
                    lineTo(cx + 4f, cy)
                    lineTo(cx, cy + 5f)
                    lineTo(cx - 4f, cy)
                    close()
                }
                drawPath(diamond, color = Color(0xFFC8FF3D))
            }
            // Playhead thumb
            drawCircle(color = Color.White, radius = 6f, center = Offset(px, cy))
            drawCircle(color = Color(0xFFFF4D2E), radius = 3f, center = Offset(px, cy))
        }

        // Control Pill Row (horizontally scrollable so narrow phones never clip!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DockIconButton(
                icon = if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                desc = if (state.playing) "Pause" else "Play",
                active = state.playing,
                onClick = { state.setPlayingState(!state.playing) },
            )
            DockIconButton(
                icon = Icons.Default.Replay,
                desc = "Restart",
                onClick = { state.restart() },
            )
            // Timecode + Beat readout
            Text(
                text = "${"%.2f".format(state.timeSec)}s · b${"%.1f".format(program.stage.grid.secToBeat(state.timeSec))}",
                color = Color(0xFFB4B3C4),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            // Speed pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x18FFFFFF))
                    .clickable { state.cycleSpeed() }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "${if (state.speed == state.speed.toInt().toDouble()) "${state.speed.toInt()}" else "${state.speed}"}x",
                    color = Color(0xFFE2E1EE),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                )
            }
            if (hasSound) {
                DockIconButton(
                    icon = if (state.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    desc = "Foley Sound",
                    active = state.soundEnabled,
                    onClick = { state.setSound(!state.soundEnabled) },
                )
            }
            if (program.params.isNotEmpty()) {
                DockIconButton(
                    icon = Icons.Default.Tune,
                    desc = "Film Params",
                    active = showParams,
                    onClick = onToggleParams,
                )
            }
            DockIconButton(
                icon = Icons.Default.Code,
                desc = "Inspect Source & Lint",
                active = showInspector,
                onClick = onToggleInspector,
            )
            DockIconButton(
                icon = Icons.Default.Share,
                desc = "Share HD Frame",
                onClick = onShare,
            )
            if (onExpand != null) {
                DockIconButton(
                    icon = Icons.Default.Fullscreen,
                    desc = "Fullscreen Cinema Stage",
                    onClick = onExpand,
                )
            }
        }
    }
}

@Composable
private fun DockIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color(0x33FF4D2E) else Color(0x16FFFFFF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) Color(0xFFFF7A5C) else Color(0xFFE0DFEC),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun KineParamsDrawer(state: KinePlayerState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121220))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "LIVE FILM PARAMS",
            color = Color(0xFF8E8D9E),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
        for (p in state.program.params) {
            val current = state.paramOverrides[p.name] ?: p.defaultValue
            when (current) {
                is ParamValue.Number -> {
                    val minV = (p.min ?: 0.0).toFloat()
                    val maxV = (p.max ?: (current.value * 2.0).coerceAtLeast(1.0)).toFloat()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(p.label, color = Color(0xFFE8E7F2), fontSize = 12.sp)
                        Text(
                            "%.2f".format(current.value),
                            color = Color(0xFFC8FF3D),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Slider(
                        value = current.value.toFloat().coerceIn(minV, maxV),
                        onValueChange = { v -> state.paramOverrides[p.name] = ParamValue.Number(v.toDouble()) },
                        valueRange = minV..maxV,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFFF4D2E),
                            activeTrackColor = Color(0xFFFF4D2E),
                            inactiveTrackColor = Color(0x33FFFFFF),
                        ),
                        modifier = Modifier.height(26.dp),
                    )
                }
                is ParamValue.Color -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(p.label, color = Color(0xFFE8E7F2), fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (sw in STUDIO_SWATCHES) {
                                val selected = sw.argb == current.color.argb
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(sw.argb))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) Color.White else Color(0x33FFFFFF),
                                            shape = CircleShape,
                                        )
                                        .clickable { state.paramOverrides[p.name] = ParamValue.Color(sw) },
                                )
                            }
                        }
                    }
                }
                is ParamValue.Text -> Unit
            }
        }
    }
}

@Composable
private fun KineInspectorDrawer(program: KineProgram) {
    val warnings = program.diagnostics
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0C0C16))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "KINE INSPECTOR · ${program.actors.size} actors · ${program.routes.size} routes · ${program.foleyCues.size} foley",
                color = Color(0xFF9C9BAE),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            val clean = warnings.isEmpty()
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (clean) Color(0x2634D399) else Color(0x26FBBF24))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (clean) "LINT CLEAN" else "${warnings.size} LINT",
                    color = if (clean) Color(0xFF34D399) else Color(0xFFFBBF24),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (warnings.isNotEmpty()) {
            for (d in warnings.take(6)) {
                val badgeCol = when (d.severity) {
                    KineDiagnostic.Severity.ERROR -> Color(0xFFFF4D2E)
                    KineDiagnostic.Severity.WARNING -> Color(0xFFFBBF24)
                    KineDiagnostic.Severity.INFO -> Color(0xFF38BDF8)
                }
                Text(
                    text = "[${d.code}] ${d.message}",
                    color = badgeCol,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF07070D))
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
        ) {
            Text(
                text = program.source.trim(),
                color = Color(0xFFD6D5E4),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
