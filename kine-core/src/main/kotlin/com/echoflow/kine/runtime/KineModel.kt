package com.echoflow.kine.runtime

import com.echoflow.kine.core.BeatGrid
import com.echoflow.kine.core.ColorTrack
import com.echoflow.kine.core.KineColor
import com.echoflow.kine.core.KineContour
import com.echoflow.kine.core.KineRoute
import com.echoflow.kine.core.KineSpring
import com.echoflow.kine.core.MorphTrack
import com.echoflow.kine.core.ScalarTrack
import com.echoflow.kine.core.SegmentCurve
import com.echoflow.kine.core.Vec2
import com.echoflow.kine.lang.ChoreoStmt
import com.echoflow.kine.lang.InteractionHandler
import com.echoflow.kine.lang.KineDiagnostic

enum class ActorKind {
    MORPH,
    SURFACE,
    TYPE,
    ODOMETER,
    BEAM,
    INKWATER,
    AURORA,
    GRID,
    ROUTE_LINE,
    RING_GAUGE,
    CHART_BAR,
    CHART_SPARK,
    PARTICLES,
    CURSOR,
    GROUP,
    ;

    companion object {
        fun parse(raw: String): ActorKind = when (raw.trim().lowercase()) {
            "morph", "shape", "vector", "path", "circle", "rect", "star", "orb" -> MORPH
            "surface", "card", "panel", "tray", "pill", "glass" -> SURFACE
            "type", "text", "headline", "title", "label" -> TYPE
            "odometer", "counter", "digits", "metric" -> ODOMETER
            "beam", "light", "ray", "shaft", "optical_beam" -> BEAM
            "inkwater", "water", "ripple", "fluid" -> INKWATER
            "aurora", "mesh", "plasma", "backdrop" -> AURORA
            "grid", "blueprint", "stage_grid" -> GRID
            "route_line", "routeline", "trail", "connector", "wire" -> ROUTE_LINE
            "ring_gauge", "gauge", "ring", "dial", "arc" -> RING_GAUGE
            "chart_bar", "bars", "barchart" -> CHART_BAR
            "chart_spark", "sparkline", "spark" -> CHART_SPARK
            "particles", "field", "sparks", "stars" -> PARTICLES
            "cursor", "pointer" -> CURSOR
            "group", "layer", "container" -> GROUP
            else -> MORPH
        }
    }
}

enum class TextRevealKind {
    INSTANT,
    ROLL_UP,
    INK_SWEEP,
    LETTER_RISE,
    KERNING_SNAP,
    WORD_WAVE,
    TYPEWRITER,
    SPLIT_MASK,
    ;

    companion object {
        fun parse(raw: String): TextRevealKind = when (raw.trim().lowercase()) {
            "roll_up", "rollup", "roll" -> ROLL_UP
            "ink_sweep", "inksweep", "sweep", "wipe" -> INK_SWEEP
            "letter_rise", "letterrise", "letters" -> LETTER_RISE
            "kerning_snap", "kerningsnap", "kerning", "snap" -> KERNING_SNAP
            "word_wave", "wordwave", "words" -> WORD_WAVE
            "typewriter", "type", "typing" -> TYPEWRITER
            "split_mask", "splitmask", "split", "slit" -> SPLIT_MASK
            else -> INSTANT
        }
    }
}

enum class BlendKind {
    NORMAL,
    ADD,
    SCREEN,
    MULTIPLY,
    OVERLAY,
    ;

    companion object {
        fun parse(raw: String): BlendKind = when (raw.trim().lowercase()) {
            "add", "plus", "linear_dodge" -> ADD
            "screen" -> SCREEN
            "multiply", "mul" -> MULTIPLY
            "overlay" -> OVERLAY
            else -> NORMAL
        }
    }
}

enum class AnchorKind { CENTER, LEFT, RIGHT, TOP_LEFT }

sealed interface ParamValue {
    data class Number(val value: Double) : ParamValue
    data class Color(val color: KineColor) : ParamValue
    data class Text(val text: String) : ParamValue
}

data class KineParamDef(
    val name: String,
    val label: String,
    val defaultValue: ParamValue,
    val min: Double? = null,
    val max: Double? = null,
)

data class KineStageConfig(
    val width: Double,
    val height: Double,
    val grid: BeatGrid,
    val durationSec: Double,
    val background: KineColor,
    val loop: Boolean,
    val grain: Double,
    val vignette: Double,
    val shutterDeg: Double,
    val contrast: Double,
    val saturation: Double,
    val letterbox: Double,
)

data class FoleyCue(
    val timeSec: Double,
    val sound: String,
    val gain: Double,
    val pitch: Double,
)

data class InkPulseCue(
    val actorId: String,
    val timeSec: Double,
    val x: Double,
    val y: Double,
    val strength: Double,
)

data class CameraShakeCue(
    val startSec: Double,
    val durationSec: Double,
    val intensity: Double,
    val seed: Int,
)

data class CameraRigCompiled(
    val x: ScalarTrack,
    val y: ScalarTrack,
    val zoom: ScalarTrack,
    val rollDeg: ScalarTrack,
    val shakes: List<CameraShakeCue>,
)

data class RouteFollowSegment(
    val startSec: Double,
    val endSec: Double,
    val routeName: String,
    val fromU: Double,
    val toU: Double,
    val curve: SegmentCurve,
    val orientAuto: Boolean,
)

data class CompiledActor(
    val id: String,
    val kind: ActorKind,
    val parentId: String?,
    val zIndex: Int,
    // Animated core transforms
    val x: ScalarTrack,
    val y: ScalarTrack,
    val scale: ScalarTrack,
    val scaleX: ScalarTrack,
    val scaleY: ScalarTrack,
    val rotationDeg: ScalarTrack,
    val opacity: ScalarTrack,
    // Geometry / dimensions
    val width: ScalarTrack,
    val height: ScalarTrack,
    val radius: ScalarTrack,
    val morph: MorphTrack?,
    val trimStart: ScalarTrack,
    val trimEnd: ScalarTrack,
    // Visual styling
    val fill: ColorTrack,
    val stroke: ColorTrack,
    val strokeWidth: ScalarTrack,
    val glowRadius: ScalarTrack,
    val glowColor: ColorTrack,
    val shadowBlur: Double,
    val shadowDx: Double,
    val shadowDy: Double,
    val shadowColor: KineColor,
    val blend: BlendKind,
    val anchor: AnchorKind,
    // Type / Odometer / Surface / Gauge / Beam / Chart / Particles specifics
    val text: String,
    val subtitle: String,
    val format: String,
    val fontSize: ScalarTrack,
    val fontWeight: Int, // 300..900
    val tracking: ScalarTrack,
    val reveal: TextRevealKind,
    val progress: ScalarTrack,
    val value: ScalarTrack,
    val secondaryColor: ColorTrack,
    val toX: ScalarTrack,
    val toY: ScalarTrack,
    val intensity: ScalarTrack,
    val routeRef: String?,
    val dataValues: List<Double>,
    val dataLabels: List<String>,
    val particleCount: Int,
    val particleSeed: Int,
    val particleSpeed: Double,
    val press: ScalarTrack,
    val routeFollows: List<RouteFollowSegment>,
)

/** Immutable compiled KINE composition ready for 120fps deterministic evaluation. */
data class KineProgram(
    val stage: KineStageConfig,
    val params: List<KineParamDef>,
    val routes: Map<String, KineRoute>,
    val actors: List<CompiledActor>,
    val camera: CameraRigCompiled,
    val foleyCues: List<FoleyCue>,
    val inkPulses: List<InkPulseCue>,
    val handlers: List<InteractionHandler>,
    val diagnostics: List<KineDiagnostic>,
    val source: String,
    val resolvedEnv: Map<String, Any> = emptyMap(),
) {
    val hasErrors: Boolean get() = diagnostics.any { it.severity == KineDiagnostic.Severity.ERROR }
    val cueMarkersSec: List<Double> = (
        foleyCues.map { it.timeSec } +
            inkPulses.map { it.timeSec } +
            camera.shakes.map { it.startSec }
        ).distinct().sorted()
}

// ── Evaluated Frame Output (consumed directly by the 120fps Compose DrawRenderer) ──

data class CameraPose(
    val x: Double,
    val y: Double,
    val zoom: Double,
    val rollDeg: Double,
    val vx: Double,
    val vy: Double,
)

data class ActivePulse(
    val x: Double,
    val y: Double,
    val ageSec: Double,
    val strength: Double,
)

data class EvaluatedActor(
    val id: String,
    val kind: ActorKind,
    val worldX: Double,
    val worldY: Double,
    val vx: Double,
    val vy: Double,
    val scaleX: Double,
    val scaleY: Double,
    val rotationDeg: Double,
    val opacity: Double,
    val width: Double,
    val height: Double,
    val radius: Double,
    val contour: KineContour?,
    val trimStart: Double,
    val trimEnd: Double,
    val fill: KineColor,
    val stroke: KineColor,
    val strokeWidth: Double,
    val glowRadius: Double,
    val glowColor: KineColor,
    val shadowBlur: Double,
    val shadowDx: Double,
    val shadowDy: Double,
    val shadowColor: KineColor,
    val blend: BlendKind,
    val anchor: AnchorKind,
    val text: String,
    val subtitle: String,
    val format: String,
    val fontSize: Double,
    val fontWeight: Int,
    val tracking: Double,
    val reveal: TextRevealKind,
    val progress: Double,
    val value: Double,
    val valueVelocity: Double,
    val secondaryColor: KineColor,
    val toX: Double,
    val toY: Double,
    val intensity: Double,
    val routePolyline: List<Vec2>,
    val dataValues: List<Double>,
    val dataLabels: List<String>,
    val particleCount: Int,
    val particleSeed: Int,
    val particleSpeed: Double,
    val press: Double,
    val activePulses: List<ActivePulse>,
)

data class KineFrame(
    val timeSec: Double,
    val beat: Double,
    val stage: KineStageConfig,
    val camera: CameraPose,
    val actors: List<EvaluatedActor>,
)

/**
 * Live interactive overlay state (touch springs & user-triggered pulses) layered cleanly
 * on top of the deterministic timeline without mutating [KineProgram].
 */
class KineInteractiveState {
    data class LiveSpringOverride(
        val startClockSec: Double,
        val from: Double,
        val to: Double,
        val v0: Double,
        val spring: KineSpring,
    ) {
        fun sample(clockSec: Double): KineSpring.Sample =
            spring.evaluate(from, to, v0, (clockSec - startClockSec).coerceAtLeast(0.0))
    }

    data class LivePulse(
        val actorId: String,
        val startClockSec: Double,
        val x: Double,
        val y: Double,
        val strength: Double,
    )

    // Key: "actorId.prop"
    val overrides: MutableMap<String, LiveSpringOverride> = HashMap()
    val pulses: MutableList<LivePulse> = ArrayList()
    var lastTapFoley: MutableList<FoleyCue> = ArrayList()

    fun setOverride(key: String, clockSec: Double, currentVal: Double, currentVel: Double, target: Double, spring: KineSpring) {
        val existing = overrides[key]
        val (from, v0) = if (existing != null) {
            val s = existing.sample(clockSec)
            s.value to s.velocity
        } else {
            currentVal to currentVel
        }
        overrides[key] = LiveSpringOverride(clockSec, from, target, v0, spring)
    }

    fun addPulse(actorId: String, clockSec: Double, x: Double, y: Double, strength: Double) {
        pulses += LivePulse(actorId, clockSec, x, y, strength)
        if (pulses.size > 16) pulses.removeAt(0)
    }

    /** Prune expired ink-water pulses while keeping settled spring overrides at their held targets. */
    fun pruneExpiredPulses(clockSec: Double) {
        pulses.removeAll { lp ->
            val age = clockSec - lp.startClockSec
            age < 0.0 || age > 2.85
        }
    }

    /** True only while at least one interactive spring is still settling or a pulse is still expanding. */
    fun hasActiveMotion(clockSec: Double): Boolean {
        for (lp in pulses) {
            val age = clockSec - lp.startClockSec
            if (age in 0.0..2.8) return true
        }
        for (ov in overrides.values) {
            val elapsed = (clockSec - ov.startClockSec).coerceAtLeast(0.0)
            if (elapsed < ov.spring.settlingTimeSec(0.0005)) return true
        }
        return false
    }

    fun clear() {
        overrides.clear()
        pulses.clear()
        lastTapFoley.clear()
    }
}
