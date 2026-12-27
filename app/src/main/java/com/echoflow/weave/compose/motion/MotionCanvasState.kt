package com.echoflow.weave.compose.motion

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.Bounds
import com.echoflow.weave.core.motion.FieldMark
import com.echoflow.weave.core.motion.FlowDot
import com.echoflow.weave.core.motion.GroupMark
import com.echoflow.weave.core.motion.HandleUpdate
import com.echoflow.weave.core.motion.MagicMove
import com.echoflow.weave.core.motion.MagicMoveFrame
import com.echoflow.weave.core.motion.MotionCamera
import com.echoflow.weave.core.motion.MotionHandlesController
import com.echoflow.weave.core.motion.MotionMark
import com.echoflow.weave.core.motion.MotionParticlesEngine
import com.echoflow.weave.core.motion.MotionPhysicsWorld
import com.echoflow.weave.core.motion.MotionScene
import com.echoflow.weave.core.motion.ParticleDot
import com.echoflow.weave.core.motion.SpringLinkMark
import com.echoflow.weave.core.motion.TrailRibbon
import com.echoflow.weave.core.motion.Vec2

/**
 * Snapshot of one 120fps draw frame computed without triggering Compose recomposition of parent nodes.
 */
data class MotionRenderSnapshot(
    val marks: List<MotionMark>,
    val boundsById: Map<String, Bounds>,
    val particles: List<ParticleDot>,
    val trails: List<TrailRibbon>,
    val flows: List<FlowDot>,
    val elapsedSec: Double,
    val beatIndex: Int,
    val beatCount: Int,
    val caption: String,
    val touchPos: Vec2?,
)

/**
 * Dedicated per-Canvas motion state driving [MagicMove], [MotionCamera], [MotionPhysicsWorld],
 * [MotionHandlesController], and [MotionParticlesEngine] on `withFrameNanos`.
 *
 * Only [frameVersion] is bumped every frame and read strictly inside `DrawScope`, keeping parent
 * composables at zero recompositions during 60–120fps motion.
 */
@Stable
class MotionCanvasState(initialScene: MotionScene) {
    var scene: MotionScene = initialScene
        private set

    val camera = MotionCamera(initialScene.view)
    val physics = MotionPhysicsWorld()
    val handles = MotionHandlesController()
    val particles = MotionParticlesEngine()

    /** Incremented each animation tick; read only inside Canvas DrawScope to avoid recomposition. */
    var frameVersion by mutableIntStateOf(0)
        private set

    var isPlaying by mutableStateOf(initialScene.playing)
        private set

    var speedMultiplier by mutableFloatStateOf(1f)
        private set

    var timelineMs by mutableLongStateOf(0L)
        private set

    var activeBeatIndex by mutableIntStateOf(0)
        private set

    var activeCaption by mutableStateOf(initialScene.beats.firstOrNull()?.caption.orEmpty())
        private set

    var totalProgress by mutableFloatStateOf(0f)
        private set

    var elapsedSec by mutableDoubleStateOf(0.0)
        private set

    var touchViewPos: Vec2? = null
        private set

    private var currentFrame: MagicMoveFrame = MagicMove.evaluate(initialScene, 0L, reducedMotion = false)
    private var latestSnapshot: MotionRenderSnapshot = buildSnapshot(currentFrame)

    init {
        syncSubsystems(currentFrame.marks)
        latestSnapshot = buildSnapshot(currentFrame)
    }

    /** Updates the compiled [MotionScene] when Weave state changes without resetting live physics/clock. */
    fun updateScene(next: MotionScene) {
        val viewChanged = next.view != scene.view
        val beatCountChanged = next.beats.size != scene.beats.size
        scene = next
        if (viewChanged) camera.reset(next.view)
        if (beatCountChanged) {
            timelineMs = 0L
            activeBeatIndex = 0
        }
        currentFrame = MagicMove.evaluate(scene, timelineMs, reducedMotion = false)
        syncSubsystems(currentFrame.marks)
        latestSnapshot = buildSnapshot(currentFrame)
        frameVersion++
    }

    fun snapshot(): MotionRenderSnapshot = latestSnapshot

    fun setTouchPos(pos: Vec2?) {
        touchViewPos = pos
        frameVersion++
    }

    fun togglePlay() {
        isPlaying = !isPlaying
        if (isPlaying && scene.hasBeats && !scene.loop && timelineMs >= scene.totalDurationMs) {
            timelineMs = 0L
        }
        frameVersion++
    }

    fun updatePlaying(playing: Boolean) {
        isPlaying = playing
        frameVersion++
    }

    fun cycleSpeed() {
        speedMultiplier = when {
            speedMultiplier < 0.75f -> 1f
            speedMultiplier < 1.5f -> 2f
            else -> 0.5f
        }
        frameVersion++
    }

    fun seekToFraction(fraction: Float, reducedMotion: Boolean = false) {
        if (!scene.hasBeats) return
        val total = scene.totalDurationMs.coerceAtLeast(1L)
        timelineMs = (fraction.coerceIn(0f, 1f) * total).toLong()
        evaluateAtCurrentTime(0.0, reducedMotion)
    }

    fun stepBeat(delta: Int, reducedMotion: Boolean = false) {
        if (!scene.hasBeats) return
        val nextIdx = (activeBeatIndex + delta).coerceIn(0, scene.beats.lastIndex)
        timelineMs = MagicMove.beatStartMs(scene, nextIdx)
        evaluateAtCurrentTime(0.0, reducedMotion)
    }

    /**
     * Advances the entire motion runtime by [dtSec].
     * Returns any [HandleUpdate]s emitted by `autoSpin` so the host can sync bound Weave state.
     */
    fun stepFrame(dtSec: Double, reducedMotion: Boolean): List<HandleUpdate> {
        val dt = dtSec.coerceIn(0.0, 0.05)
        if (dt <= 0.0) return emptyList()

        val scaledDt = dt * speedMultiplier
        if (isPlaying || !scene.hasBeats) {
            elapsedSec += scaledDt
        }

        if (scene.hasBeats && isPlaying) {
            val total = scene.totalDurationMs.coerceAtLeast(1L)
            val nextMs = timelineMs + (scaledDt * 1000.0).toLong()
            timelineMs = if (scene.loop) {
                nextMs % total
            } else {
                if (nextMs >= total) {
                    isPlaying = false
                    total
                } else nextMs
            }
        }

        val handleUpdates = evaluateAtCurrentTime(if (reducedMotion) 0.0 else scaledDt, reducedMotion)
        return handleUpdates
    }

    private fun evaluateAtCurrentTime(simDt: Double, reducedMotion: Boolean): List<HandleUpdate> {
        val frame = MagicMove.evaluate(scene, timelineMs, reducedMotion = reducedMotion)
        currentFrame = frame

        // Only update observable Compose UI state when caption/beat actually changes (zero extra recomps)
        if (activeBeatIndex != frame.beatIndex) activeBeatIndex = frame.beatIndex
        if (activeCaption != frame.caption) activeCaption = frame.caption
        val nextProg = frame.totalProgress.toFloat()
        if (kotlin.math.abs(totalProgress - nextProg) > 0.002f) totalProgress = nextProg

        syncSubsystems(frame.marks)

        val autoSpinUpdates = if (simDt > 0.0 && !reducedMotion) {
            handles.stepAutoSpin(simDt, frame.marks, scene.view)
        } else emptyList()

        val withHandles = handles.applyToMarks(frame.marks)
        val fields = collectMarks<FieldMark>(withHandles)
        val links = collectMarks<SpringLinkMark>(withHandles)

        if (simDt > 0.0 && !reducedMotion && (scene.physics || collectMarks<BodyMark>(withHandles).isNotEmpty())) {
            val anchorCenters = MotionScene.indexBounds(withHandles).mapValues { it.value.center }
            physics.step(
                dtSec = simDt,
                view = scene.view,
                gravity = scene.gravity,
                links = links,
                fields = fields,
                anchors = anchorCenters,
                touchPos = touchViewPos,
            )
        }

        val finalMarks = physics.applyToMarks(withHandles)
        if (simDt > 0.0 && !reducedMotion) {
            particles.step(simDt, finalMarks, fields, touchPos = touchViewPos)
        }

        val bounds = MotionScene.indexBounds(finalMarks)
        camera.step(
            dtSec = if (simDt > 0.0) simDt else 0.016,
            target = frame.camera,
            view = scene.view,
            boundsById = bounds,
            reducedMotion = reducedMotion,
        )

        latestSnapshot = MotionRenderSnapshot(
            marks = finalMarks,
            boundsById = bounds,
            particles = particles.activeParticles().toList(),
            trails = particles.activeTrails(finalMarks),
            flows = particles.evaluateFlows(elapsedSec, finalMarks, bounds),
            elapsedSec = elapsedSec,
            beatIndex = frame.beatIndex,
            beatCount = frame.beatCount,
            caption = frame.caption,
            touchPos = touchViewPos,
        )
        frameVersion++
        return autoSpinUpdates
    }

    private fun syncSubsystems(marks: List<MotionMark>) {
        handles.sync(marks, scene.view)
        physics.sync(marks)
    }

    private fun buildSnapshot(frame: MagicMoveFrame): MotionRenderSnapshot {
        val finalMarks = physics.applyToMarks(handles.applyToMarks(frame.marks))
        val bounds = MotionScene.indexBounds(finalMarks)
        return MotionRenderSnapshot(
            marks = finalMarks,
            boundsById = bounds,
            particles = particles.activeParticles().toList(),
            trails = particles.activeTrails(finalMarks),
            flows = particles.evaluateFlows(elapsedSec, finalMarks, bounds),
            elapsedSec = elapsedSec,
            beatIndex = frame.beatIndex,
            beatCount = frame.beatCount,
            caption = frame.caption,
            touchPos = touchViewPos,
        )
    }

    private inline fun <reified T : MotionMark> collectMarks(marks: List<MotionMark>): List<T> {
        val out = ArrayList<T>()
        val stack = ArrayDeque<MotionMark>()
        stack.addAll(marks)
        while (stack.isNotEmpty()) {
            val m = stack.removeFirst()
            if (m is T) out += m
            if (m is GroupMark) stack.addAll(m.children)
        }
        return out
    }
}
