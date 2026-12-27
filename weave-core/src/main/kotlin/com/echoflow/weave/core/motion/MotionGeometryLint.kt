package com.echoflow.weave.core.motion

import kotlin.math.max
import kotlin.math.min

enum class MotionLintSeverity { ERROR, WARNING }

data class MotionLintIssue(
    val code: String,
    val severity: MotionLintSeverity,
    val beatIndex: Int?,
    val viewportDp: Int,
    val message: String,
)

data class MotionLintReport(
    val issues: List<MotionLintIssue>,
) {
    val errors: List<MotionLintIssue> get() = issues.filter { it.severity == MotionLintSeverity.ERROR }
    val warnings: List<MotionLintIssue> get() = issues.filter { it.severity == MotionLintSeverity.WARNING }
    val passed: Boolean get() = errors.isEmpty()
}

/**
 * Automated mobile-screen (`360dp` compact and `412dp` standard Android portrait) geometry,
 * readability, anchor-integrity, and beat-liveness linter for [MotionScene]s.
 */
object MotionGeometryLint {

    val MOBILE_VIEWPORTS_DP = listOf(360, 412)

    fun lint(
        scene: MotionScene,
        viewportsDp: List<Int> = MOBILE_VIEWPORTS_DP,
    ): MotionLintReport {
        val issues = ArrayList<MotionLintIssue>()

        if (!scene.view.w.isFinite() || !scene.view.h.isFinite() || scene.view.w <= 0.0 || scene.view.h <= 0.0) {
            issues += MotionLintIssue(
                code = "INVALID_VIEWBOX",
                severity = MotionLintSeverity.ERROR,
                beatIndex = null,
                viewportDp = viewportsDp.firstOrNull() ?: 360,
                message = "Canvas viewBox has non-positive or non-finite dimensions: ${scene.view}",
            )
            return MotionLintReport(issues)
        }

        val framesToCheck = if (scene.hasBeats) {
            scene.beats.indices.map { idx ->
                val settledMs = MagicMove.beatStartMs(scene, idx) + (scene.beats[idx].durationMs * 0.85).toLong()
                idx to MagicMove.evaluate(scene, settledMs, reducedMotion = true)
            }
        } else {
            listOf(null to MagicMove.evaluate(scene, 0L, reducedMotion = true))
        }

        // Check dead consecutive beats
        if (scene.beats.size >= 2) {
            for (i in 1 until scene.beats.size) {
                val prev = scene.beats[i - 1]
                val curr = scene.beats[i]
                if (prev.marks == curr.marks && prev.camera == curr.camera) {
                    issues += MotionLintIssue(
                        code = "DEAD_BEAT",
                        severity = MotionLintSeverity.WARNING,
                        beatIndex = i,
                        viewportDp = 360,
                        message = "Beat $i has identical marks and camera to beat ${i - 1} (zero visual change).",
                    )
                }
            }
        }

        for (vpDp in viewportsDp) {
            // Effective canvas width in dp inside a standard EchoFlow card (24dp horizontal chrome)
            val canvasWidthDp = (vpDp - 24).coerceAtLeast(240).toDouble()
            val dpPerUnit = canvasWidthDp / scene.view.w

            for ((beatIdx, frame) in framesToCheck) {
                val flatWithBounds = MotionScene.flattenWithBounds(frame.marks)
                val boundsById = LinkedHashMap<String, Bounds>()
                for ((m, b) in flatWithBounds) {
                    if (m.id != null && b != null) boundsById[m.id!!] = b
                }
                val camZoom = MotionCamera(scene.view).resolveTarget(frame.camera, scene.view, boundsById).second.coerceAtLeast(0.1)
                val effectiveDpPerUnit = dpPerUnit * camZoom
                val knownIds = flatWithBounds.mapNotNull { it.first.id }.toSet()
                val allowed = scene.view.bounds.expand(2.5)

                // 1. Finite geometry & bounds clipping (using view-space transformed bounds)
                for ((m, b) in flatWithBounds) {
                    if (b != null) {
                        if (!b.left.isFinite() || !b.top.isFinite() || !b.right.isFinite() || !b.bottom.isFinite()) {
                            issues += MotionLintIssue(
                                code = "NAN_OR_INFINITE",
                                severity = MotionLintSeverity.ERROR,
                                beatIndex = beatIdx,
                                viewportDp = vpDp,
                                message = "Mark ${m.id ?: m::class.simpleName} has NaN or infinite coordinates.",
                            )
                            continue
                        }
                        if (b.left < allowed.left || b.right > allowed.right || b.top < allowed.top || b.bottom > allowed.bottom) {
                            issues += MotionLintIssue(
                                code = "OUT_OF_BOUNDS",
                                severity = MotionLintSeverity.WARNING,
                                beatIndex = beatIdx,
                                viewportDp = vpDp,
                                message = "Mark '${m.id ?: m::class.simpleName}' clips outside viewBox ${scene.view} (bounds=$b).",
                            )
                        }
                    }

                    // 2. Dangling anchor references
                    when (m) {
                        is ConnectMark -> {
                            checkAnchor(m.from, knownIds, "connect.from", beatIdx, vpDp, issues)
                            checkAnchor(m.to, knownIds, "connect.to", beatIdx, vpDp, issues)
                        }
                        is BracketMark -> {
                            checkAnchor(m.from, knownIds, "bracket.from", beatIdx, vpDp, issues)
                            checkAnchor(m.to, knownIds, "bracket.to", beatIdx, vpDp, issues)
                        }
                        is PointerMark -> checkAnchor(m.to, knownIds, "pointer.to", beatIdx, vpDp, issues)
                        is SpotlightMark -> checkAnchor(m.target, knownIds, "spotlight.target", beatIdx, vpDp, issues)
                        is SpringLinkMark -> {
                            checkAnchor(m.from, knownIds, "springLink.from", beatIdx, vpDp, issues)
                            checkAnchor(m.to, knownIds, "springLink.to", beatIdx, vpDp, issues)
                        }
                        is FlowMark -> {
                            m.from?.let { checkAnchor(it, knownIds, "flow.from", beatIdx, vpDp, issues) }
                            m.to?.let { checkAnchor(it, knownIds, "flow.to", beatIdx, vpDp, issues) }
                        }
                        else -> Unit
                    }

                    // 3. Mobile readability check for labeled boxes (using transformed dimensions & frame camera zoom)
                    if (m is BoxMark && !m.label.isNullOrBlank() && b != null) {
                        val boxWidthDp = b.width * effectiveDpPerUnit
                        val boxHeightDp = b.height * effectiveDpPerUnit
                        if (boxWidthDp < 24.0 || boxHeightDp < 18.0) {
                            issues += MotionLintIssue(
                                code = "TINY_BOX_TEXT",
                                severity = MotionLintSeverity.WARNING,
                                beatIndex = beatIdx,
                                viewportDp = vpDp,
                                message = "Box '${m.id ?: m.label}' renders at ${boxWidthDp.toInt()}×${boxHeightDp.toInt()}dp on ${vpDp}dp screen (too small for legible mobile text).",
                            )
                        }
                    }
                }

                // 4. Overlapping boxes (excluding clean nested containers), in view space
                val boxes = flatWithBounds.mapNotNull { (m, b) ->
                    if (m is BoxMark && m.opacity > 0.1 && b != null) m to b else null
                }
                for (i in boxes.indices) {
                    for (j in i + 1 until boxes.size) {
                        val (boxA, a) = boxes[i]
                        val (boxB, b) = boxes[j]
                        val overlapRatio = overlapFraction(a, b)
                        if (overlapRatio > 0.18 && overlapRatio < 0.95) {
                            issues += MotionLintIssue(
                                code = "OVERLAP_BOX",
                                severity = MotionLintSeverity.WARNING,
                                beatIndex = beatIdx,
                                viewportDp = vpDp,
                                message = "Boxes '${boxA.id ?: boxA.label}' and '${boxB.id ?: boxB.label}' partially overlap (${(overlapRatio * 100).toInt()}%).",
                            )
                        }
                    }
                }

                // 5. Overlapping labels on mobile width, in view space
                val labels = flatWithBounds.mapNotNull { (m, b) ->
                    if (m is LabelMark && m.opacity > 0.1 && m.content.isNotBlank() && b != null) m to b else null
                }
                for (i in labels.indices) {
                    for (j in i + 1 until labels.size) {
                        val (labA, a) = labels[i]
                        val (labB, b) = labels[j]
                        if (a.intersects(b, margin = 0.6)) {
                            issues += MotionLintIssue(
                                code = "OVERLAP_LABEL",
                                severity = MotionLintSeverity.WARNING,
                                beatIndex = beatIdx,
                                viewportDp = vpDp,
                                message = "Labels '${labA.content}' and '${labB.content}' overlap on ${vpDp}dp mobile viewport.",
                            )
                        }
                    }
                }
            }
        }

        // Deduplicate identical messages across viewports if needed while keeping viewport context
        return MotionLintReport(issues)
    }

    private fun checkAnchor(
        ref: String,
        knownIds: Set<String>,
        role: String,
        beatIndex: Int?,
        viewportDp: Int,
        out: MutableList<MotionLintIssue>,
    ) {
        if (ref.isBlank() || ref !in knownIds) {
            out += MotionLintIssue(
                code = "DANGLING_ANCHOR",
                severity = MotionLintSeverity.ERROR,
                beatIndex = beatIndex,
                viewportDp = viewportDp,
                message = "$role references missing id '$ref'.",
            )
        }
    }

    private fun flatten(marks: List<MotionMark>): List<MotionMark> {
        val out = ArrayList<MotionMark>(marks.size)
        fun walk(list: List<MotionMark>) {
            for (m in list) {
                out += m
                if (m is GroupMark) walk(m.children)
            }
        }
        walk(marks)
        return out
    }

    private fun overlapFraction(a: Bounds, b: Bounds): Double {
        val ix = max(0.0, min(a.right, b.right) - max(a.left, b.left))
        val iy = max(0.0, min(a.bottom, b.bottom) - max(a.top, b.top))
        val inter = ix * iy
        if (inter <= 0.0) return 0.0
        val minArea = min(a.width * a.height, b.width * b.height).coerceAtLeast(1e-6)
        return inter / minArea
    }
}
