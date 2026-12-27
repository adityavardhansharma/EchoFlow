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
import com.echoflow.weave.core.motion.PhysicsImpact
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
    val impacts: List<PhysicsImpact> = emptyList(),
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
class MotionCanvasState(
    initialScene: MotionScene,
    initialReducedMotion: Boolean = false,
) {
    var scene: MotionScene = initialScene
        private set

    val camera = MotionCamera(initialScene.view)
    val physics = MotionPhysicsWorld()
    val handles = MotionHandlesController()
    val particles = MotionParticlesEngine()

    /** Incremented each animation tick; read only inside Canvas DrawScope to avoid recomposition. */
    var frameVersion by mutableIntStateOf(0)
        private set

    private var lastDeclaredPlaying: Boolean = initialScene.playing

    var isPlaying by mutableStateOf(
        if (initialScene.controls || initialScene.hasBeats) initialScene.playing
        else initialScene.playing || initialScene.hasContinuousMotion,
    )
        private set

    var speedMultiplier by mutableFloatStateOf(1f)
        private set

    private var timelineMsExact: Double = 0.0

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

    /** Normalized 2D tilt gravity direction updated by [BindMotionTiltSensor] when `scene.tilt == true`. */
    var tiltGravityDir: Vec2 = Vec2(0.0, 1.0)

    /** User toggle to mute/unmute collision sonification when `scene.sound == true`. */
    var soundMuted by mutableStateOf(false)

    fun drainNewImpacts() = physics.drainNewImpacts()

    private var currentFrame: MagicMoveFrame = MagicMove.evaluate(initialScene, 0L, reducedMotion = initialReducedMotion)
    private var latestSnapshot: MotionRenderSnapshot = buildSnapshot(currentFrame)

    init {
        syncSubsystems(currentFrame.marks)
        camera.step(0.0, currentFrame.camera, initialScene.view, MotionScene.indexBounds(currentFrame.marks), reducedMotion = initialReducedMotion)
        latestSnapshot = buildSnapshot(currentFrame)
    }

    /** Updates the compiled [MotionScene] when Weave state changes without resetting live physics/clock. */
    fun updateScene(next: MotionScene, reducedMotion: Boolean = false) {
        val viewChanged = next.view != scene.view
        val beatCountChanged = next.beats.size != scene.beats.size
        val playingPropChanged = next.playing != lastDeclaredPlaying
        scene = next
        if (playingPropChanged) {
            lastDeclaredPlaying = next.playing
            isPlaying = next.playing
        }
        if (viewChanged) camera.reset(next.view)
        if (beatCountChanged) {
            timelineMsExact = 0.0
            timelineMs = 0L
            activeBeatIndex = 0
        }
        currentFrame = MagicMove.evaluate(scene, timelineMs, reducedMotion = reducedMotion)
        if (activeBeatIndex != currentFrame.beatIndex) activeBeatIndex = currentFrame.beatIndex
        if (activeCaption != currentFrame.caption) activeCaption = currentFrame.caption
        val nextProg = currentFrame.totalProgress.toFloat()
        if (kotlin.math.abs(totalProgress - nextProg) > 0.002f) totalProgress = nextProg
        syncSubsystems(currentFrame.marks)
        if (reducedMotion || !isPlaying) {
            camera.step(0.0, currentFrame.camera, scene.view, MotionScene.indexBounds(currentFrame.marks), reducedMotion = true)
        }
        latestSnapshot = buildSnapshot(currentFrame)
        frameVersion++
    }

    /** Rebuilds the render snapshot immediately (used after direct user drag/pan/zoom when paused or under reduced motion). */
    fun refreshNow(reducedMotion: Boolean = false) {
        latestSnapshot = buildSnapshot(currentFrame)
        frameVersion++
    }

    fun snapshot(): MotionRenderSnapshot = latestSnapshot

    fun setTouchPos(pos: Vec2?) {
        touchViewPos = pos
        latestSnapshot = latestSnapshot.copy(touchPos = pos)
        frameVersion++
    }

    fun togglePlay() {
        isPlaying = !isPlaying
        if (isPlaying && scene.hasBeats && !scene.loop && timelineMs >= scene.totalDurationMs) {
            timelineMsExact = 0.0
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
        timelineMsExact = fraction.coerceIn(0f, 1f).toDouble() * total
        timelineMs = timelineMsExact.toLong()
        evaluateAtCurrentTime(0.0, reducedMotion)
    }

    fun stepBeat(delta: Int, reducedMotion: Boolean = false) {
        if (!scene.hasBeats) return
        val nextIdx = (activeBeatIndex + delta).coerceIn(0, scene.beats.lastIndex)
        timelineMs = MagicMove.beatStartMs(scene, nextIdx)
        timelineMsExact = timelineMs.toDouble()
        evaluateAtCurrentTime(0.0, reducedMotion)
    }

    /**
     * Advances the entire motion runtime by [dtSec].
     * Returns any [HandleUpdate]s emitted by `autoSpin` so the host can sync bound Weave state.
     */
    fun stepFrame(dtSec: Double, reducedMotion: Boolean): List<HandleUpdate> {
        val dt = dtSec.coerceIn(0.0, 0.05)
        if (dt <= 0.0 || !isPlaying) return emptyList()

        val scaledDt = dt * speedMultiplier
        elapsedSec += scaledDt

        if (scene.hasBeats) {
            val total = scene.totalDurationMs.coerceAtLeast(1L).toDouble()
            val nextMs = timelineMsExact + scaledDt * 1000.0
            timelineMsExact = if (scene.loop) {
                nextMs % total
            } else {
                if (nextMs >= total) {
                    isPlaying = false
                    total
                } else nextMs
            }
            timelineMs = timelineMsExact.toLong()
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

        if (simDt > 0.0 && !reducedMotion && (scene.physics || collectMarks<BodyMark>(withHandles).isNotEmpty() || physics.activeImpacts().isNotEmpty())) {
            val anchorCenters = MotionScene.indexBounds(withHandles).mapValues { it.value.center }
            val gx = if (scene.tilt) tiltGravityDir.x * scene.gravity else 0.0
            val gy = if (scene.tilt) tiltGravityDir.y * scene.gravity else scene.gravity
            physics.step(
                dtSec = simDt,
                view = scene.view,
                gravity = gy,
                links = links,
                fields = fields,
                anchors = anchorCenters,
                touchPos = touchViewPos,
                gravityX = gx,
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
            reducedMotion = reducedMotion || (simDt == 0.0 && !isPlaying),
        )

        latestSnapshot = MotionRenderSnapshot(
            marks = finalMarks,
            boundsById = bounds,
            particles = particles.activeParticles().toList(),
            trails = particles.activeTrails(finalMarks),
            flows = particles.evaluateFlows(elapsedSec, finalMarks, bounds),
            impacts = physics.activeImpacts(),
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
            impacts = physics.activeImpacts(),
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
