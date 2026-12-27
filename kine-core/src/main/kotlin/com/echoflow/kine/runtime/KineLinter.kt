package com.echoflow.kine.runtime

import com.echoflow.kine.core.SegmentCurve
import com.echoflow.kine.lang.KineDiagnostic
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Bloodshot-inspired Cinema Motion Quality Linter for KINE.
 *
 * Inspects compiled choreography to catch real craft mistakes that make motion feel amateur:
 * - `floaty_spatial_ease`: using `smoothstep`/`smoother` on spatial moves or camera glides
 * - `jelly_on_readable_type`: applying high-overshoot `jelly` springs to readable type or camera
 * - `simultaneous_wall`: moving 4+ sibling actors at the exact same millisecond without staggering
 * - `short_reading_hold`: revealing copy without enough hold time (`max(0.6, words / 3.5)s`)
 * - `empty_stage`: stage has no visual actors
 */
object KineLinter {

    data class RecordedEvent(
        val actorId: String,
        val actorKind: ActorKind,
        val property: String,
        val startSec: Double,
        val durationSec: Double,
        val curve: SegmentCurve,
    )

    private val SPATIAL_PROPS = setOf("x", "y", "at", "pos", "position", "scale", "scalex", "scaley", "rotate", "rotation", "camera")

    fun lint(program: KineProgram, events: List<RecordedEvent>): List<KineDiagnostic> {
        val out = ArrayList<KineDiagnostic>()

        if (program.actors.none { it.kind != ActorKind.GROUP }) {
            out += KineDiagnostic(
                KineDiagnostic.Severity.WARNING,
                "empty_stage",
                "Stage has no drawable actors.",
            )
        }

        // 1. Floaty spatial ease & jelly on readable type / camera
        val warnedFloaty = HashSet<String>()
        val warnedJelly = HashSet<String>()
        for (ev in events) {
            val c = ev.curve
            if (c is SegmentCurve.Ease && c.ease.isFloatyOnSpatial && ev.property in SPATIAL_PROPS) {
                val key = "${ev.actorId}.${ev.property}"
                if (warnedFloaty.add(key)) {
                    out += KineDiagnostic(
                        KineDiagnostic.Severity.WARNING,
                        "floaty_spatial_ease",
                        "'$key' uses '${c.ease.name}' on spatial motion. Prefer 'ease snap', 'ease whip', or 'spring snappy/camera' — reserve smoothstep for opacity, glow, and color.",
                    )
                }
            }
            if (c is SegmentCurve.Spring && c.spring.isPlayfulAccent &&
                (ev.actorId == "camera" || ev.actorKind == ActorKind.TYPE || ev.actorKind == ActorKind.ODOMETER)
            ) {
                if (warnedJelly.add(ev.actorId)) {
                    out += KineDiagnostic(
                        KineDiagnostic.Severity.WARNING,
                        "jelly_on_readable_type",
                        "'${ev.actorId}' uses playful bounce spring '${c.spring.name}'. Reserve 'jelly' for small accents — use 'settle', 'snappy', or 'camera' on type and camera.",
                    )
                }
            }
        }

        // 2. Simultaneous wall of motion (4+ distinct spatial actors launching at the exact same ms)
        val byTimestampMs = events
            .filter { it.property in SPATIAL_PROPS && it.actorId != "camera" }
            .groupBy { (it.startSec * 1000.0).roundToLong() }
        for ((ms, group) in byTimestampMs) {
            val distinctActors = group.map { it.actorId }.distinct()
            if (distinctActors.size >= 4) {
                out += KineDiagnostic(
                    KineDiagnostic.Severity.INFO,
                    "simultaneous_wall",
                    "${distinctActors.size} actors start spatial motion at the exact same instant (${ms}ms). Consider 'stagger \"...\" by 60ms..90ms' for overlapping choreography.",
                )
            }
        }

        // 3. Reading hold check for kinetic typography
        for (actor in program.actors) {
            if (actor.kind == ActorKind.TYPE && actor.text.isNotBlank()) {
                val words = actor.text.trim().split(Regex("\\s+")).size
                val requiredHold = max(0.6, words / 3.5)
                val settledAt = actor.progress.endSec
                val remaining = program.stage.durationSec - settledAt
                if (settledAt > 0.0 && remaining < requiredHold * 0.7) {
                    out += KineDiagnostic(
                        KineDiagnostic.Severity.INFO,
                        "short_reading_hold",
                        "Headline '${actor.id}' finishes revealing at ${"%.2f".format(settledAt)}s leaving only ${"%.2f".format(remaining.coerceAtLeast(0.0))}s to read (recommended >= ${"%.2f".format(requiredHold)}s).",
                    )
                }
            }
        }

        return out
    }
}
