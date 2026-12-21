package com.echoflow.data

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/** One source returned by a web search, normalized across providers. */
data class SearchSource(
    val title: String,
    val url: String,
    val snippet: String? = null,
    val publishedDate: String? = null
)

/** A piece of a streamed completion. The UI renders these in arrival order. */
sealed class StreamChunk {
    data class MemoryActivity(val id: String, val label: String, val active: Boolean) : StreamChunk()
    data class Reasoning(val text: String) : StreamChunk()
    data class Content(val text: String) : StreamChunk()

    /** The model decided to run a web search; the query is known but results are pending. */
    data class SearchStarted(val query: String) : StreamChunk()

    /** Results for a previously started search (may be empty if the search failed). */
    data class SearchSources(val query: String, val sources: List<SearchSource>) : StreamChunk()

    /** Transient status line, not persisted (e.g. "Search limit reached"). */
    data class StatusNote(val text: String) : StreamChunk()

    // ── Echo Adviser (openrouter:advisor) ──────────────────────────────────────────
    /** The answering model consulted its advisor; the question is known, advice pending. */
    data class AdvisorStarted(val advisorName: String, val advisorModel: String, val prompt: String) : StreamChunk()

    /** The advisor replied. [advice] may be blank if the result body could not be parsed. */
    data class AdvisorResolved(val advice: AdvisorAdvice) : StreamChunk()

    // ── Echo Fusion (openrouter:fusion) ────────────────────────────────────────────
    /** A fusion panel started deliberating; the roster is known, analysis pending. */
    data class FusionStarted(val panelName: String, val models: List<String>) : StreamChunk()

    /** The fusion judge returned its structured analysis (and per-model responses). */
    data class FusionResolved(val analysis: FusionAnalysis) : StreamChunk()

    // ── Echo Agent (openrouter:subagent) ───────────────────────────────────────────
    /** Echo Agents run kicked off — a branded "deploying agents" banner shows while the
     *  (non-streaming) request is in flight, before any delegation/reasoning/answer arrives. */
    object AgentRunStarted : StreamChunk()

    /** The orchestrator delegated a self-contained task to its worker; the brief is known,
     *  the worker's outcome is pending. Fires once per delegation (there may be several). */
    data class SubagentStarted(val taskName: String, val taskDescription: String, val workerModel: String) : StreamChunk()

    /** The worker finished a delegated task. [result] carries the outcome (or an error). */
    data class SubagentResolved(val result: SubagentResult) : StreamChunk()

    /**
     * One provider turn finished. [finishReason] is the provider's raw value ("stop", "length",
     * "tool_calls", …) and [toolCalls] every call the model made in that turn. Diagnostic only:
     * the timeline ignores it; the artifact parser uses it to salvage or explain a missing artifact.
     */
    data class TurnEnded(val finishReason: String?, val toolCalls: List<ToolCallSummary>) : StreamChunk()

    data class ToolCallSummary(val name: String, val arguments: String)

    // ── Artifacts (sentinel-delimited, extracted from the content stream) ────────────
    /** The model opened an artifact block; [title]/[artifactType] are known, body pending. */
    data class ArtifactStarted(val title: String, val artifactType: String) : StreamChunk()

    /** The artifact body is growing; [charCount] is how much has streamed so far (for the card). */
    data class ArtifactProgress(val charCount: Int) : StreamChunk()

    /**
     * The artifact block closed (or the stream ended mid-artifact). [content] is the full body.
     * [artifactId]/[version] are filled in by the ViewModel once the version is persisted, so the
     * resulting card and timeline segment can deep-link into the workspace.
     */
    data class ArtifactCompleted(
        val title: String,
        val artifactType: String,
        val content: String,
        val artifactId: String? = null,
        val version: Int = 0,
        val truncated: Boolean = false,
    ) : StreamChunk()

    // ── Image generation (OpenRouter multimodal output) ─────────────────────────────
    /**
     * An image-mode turn is in flight — the placeholder card shows immediately. [pattern] is
     * the dot animation chosen for this generation ("ripple" or "rain"); [previousImagePath]
     * is set on edit turns so the placeholder can show the version being reworked.
     */
    data class ImageGenStarted(
        val pattern: String,
        val editing: Boolean,
        val previousImagePath: String? = null,
    ) : StreamChunk()

    /**
     * The model returned an image. The transport emits it with only [dataUrl] (base64);
     * the ViewModel persists the file and re-emits with [filePath]/[imageId] filled in,
     * which is what resolves the pending placeholder segment.
     */
    data class ImageGenerated(
        val dataUrl: String,
        val filePath: String? = null,
        val imageId: String? = null,
    ) : StreamChunk()

    // ── Video generation (OpenRouter async job API) ──────────────────────────────────
    /**
     * A video-mode turn is in flight — the placeholder card shows immediately. [videoId] is
     * the durable job row, known before the provider is even called, so the card survives a
     * process death and can pick the run back up. [aspectRatio] is what the placeholder
     * expands to once the clip lands.
     */
    data class VideoGenStarted(
        val videoId: String,
        val pattern: String,
        val aspectRatio: String,
    ) : StreamChunk()

    /**
     * The job changed state. Mostly non-terminal progress ("in_progress", "downloading"), but
     * a failure is also delivered here — with the provider's [error] — so the card can settle
     * into its failed form instead of dancing on forever behind an error banner.
     */
    data class VideoGenProgress(
        val videoId: String,
        val status: String,
        val error: String? = null,
    ) : StreamChunk()

    /** The clip finished and the MP4 is on disk at [filePath]. */
    data class VideoGenerated(
        val videoId: String,
        val filePath: String,
    ) : StreamChunk()
}

// ── Echo Adviser / Echo Fusion result records ──────────────────────────────────────

/** One advisor consultation: what the model asked and what the advisor (a stronger model) said. */
data class AdvisorAdvice(
    val advisorName: String, // the profile name, e.g. "Coding"
    val advisorModel: String, // the OpenRouter model id that served as advisor
    val prompt: String, // the question the answering model asked
    val advice: String, // the advice text (may be blank if not captured from the stream)
)

/** One Echo Agent delegation: the task the orchestrator handed off and what the worker returned. */
data class SubagentResult(
    val taskName: String, // the orchestrator's short label for the task
    val taskDescription: String = "", // the full brief the worker was given (worker sees only this)
    val workerModel: String, // the OpenRouter model id that did the work
    val outcome: String, // the worker's result text (blank on error)
    val error: String? = null, // present when the delegation failed
)

/** One panel model's full answer in a fusion deliberation. */
data class FusionResponse(val model: String, val content: String)

/** A point where the panel models disagreed, with each model's stance. */
data class FusionContradiction(val topic: String, val stances: List<String>)

/** An observation only one model made. */
data class FusionInsight(val model: String, val insight: String)

/** The fusion judge's structured comparison of the panel plus the raw per-model answers. */
data class FusionAnalysis(
    val panelName: String,
    val judgeModel: String?,
    val models: List<String>, // the panel roster (OpenRouter ids)
    val consensus: List<String> = emptyList(),
    val contradictions: List<FusionContradiction> = emptyList(),
    val partialCoverage: List<String> = emptyList(),
    val uniqueInsights: List<FusionInsight> = emptyList(),
    val blindSpots: List<String> = emptyList(),
    val responses: List<FusionResponse> = emptyList(),
    val failedModels: List<String> = emptyList(),
    /**
     * False when the HTTP response finished but we never located a fusion tool payload.
     * Defaults to true so older persisted rows keep previous behavior.
     */
    val toolResultFound: Boolean = true,
    /**
     * True when Echo Fusion was required (user opted in) but the outer model never produced a
     * fusion tool payload after the forced call. The UI must disclose this — a plain answer
     * without deliberation is not a successful fuse.
     */
    val deliberationSkipped: Boolean = false,
) {
    /** True when the judge produced no structured analysis (only raw panel responses, or nothing). */
    val isEmpty: Boolean
        get() = consensus.isEmpty() && contradictions.isEmpty() && partialCoverage.isEmpty() &&
            uniqueInsights.isEmpty() && blindSpots.isEmpty()

    /** Any structured or raw panel signal we can show in the process shell. */
    val hasUsableDetail: Boolean
        get() = !isEmpty || responses.isNotEmpty()

    /**
     * Hard panel failure: we found a tool result and it has no usable content, with explicit
     * failed models. Unparsed / skipped results are handled separately in the UI.
     */
    val isHardFailure: Boolean
        get() = toolResultFound && !hasUsableDetail && failedModels.isNotEmpty()

    /**
     * True only when deliberation was never invoked (not merely unparsed).
     * Unparsed payloads keep [deliberationSkipped] false so the UI does not claim "panel did not run".
     */
    val panelDidNotRun: Boolean
        get() = deliberationSkipped

    /**
     * Fusion tool was used (or we expect it was) but we could not decode structured panel detail.
     * Distinct from [panelDidNotRun].
     */
    val detailUnparsed: Boolean
        get() = !toolResultFound && !deliberationSkipped
}

/**
 * Numbered result block fed back to a model after a search. The numbering matches the
 * `[n](url)` citation format that SystemPrompts instructs models to use.
 */
fun formatSearchResultsForModel(sources: List<SearchSource>): String {
    if (sources.isEmpty()) return "No results found for this search."
    return sources.mapIndexed { i, s ->
        buildString {
            append("[${i + 1}] ${s.title} — ${s.url}")
            s.publishedDate?.let { append(" (published $it)") }
            s.snippet?.takeIf { it.isNotBlank() }?.let { append("\n").append(it.trim()) }
        }
    }.joinToString("\n\n")
}

/** A persisted record of one search the model ran while producing an answer. */
data class ToolEvent(
    val type: String = "search",
    val query: String,
    val sources: List<SearchSource>,
    val orderIndex: Int
)

/** A deduplicated source citation attached to a finished answer. */
data class Citation(
    val title: String,
    val url: String
)

/**
 * A reference to a persisted [com.echoflow.data.Artifact] version, embedded in a reply's timeline.
 *
 * [uiVersion] quarantines card chrome the same way [ResearchRun.uiVersion] does for research:
 * every row written before the card redesign omits the field and deserializes to
 * [UI_VERSION_LEGACY], so [usesLegacyUi] is true and ChatMessages draws the frozen
 * `ui/legacy/LegacyArtifactCard`. New rows write [UI_VERSION_CURRENT] and get the redesigned
 * `ArtifactCard`. Because the default is the legacy value, no existing conversation can ever be
 * reclassified as current.
 */
data class ArtifactRef(
    val artifactId: String,
    val title: String,
    val type: String, // Artifact.TYPE_* — selects the render view
    val version: Int,
    val uiVersion: Int = UI_VERSION_LEGACY,
) {
    val usesLegacyUi: Boolean get() = uiVersion < UI_VERSION_CURRENT

    companion object {
        /** Pre-redesign card: tertiary surface + Open button, drawn by ui/legacy. */
        const val UI_VERSION_LEGACY = 1

        /** Version-diff chips + optional HTML preview, drawn by ui/components.ArtifactCard. */
        const val UI_VERSION_CURRENT = 2
    }
}

/** A reference to a persisted [com.echoflow.data.GeneratedImage], embedded in a reply's timeline. */
data class ImageRef(
    val imageId: String,
    val filePath: String,
)

/**
 * A reference to a persisted [com.echoflow.data.GeneratedVideo], embedded in a reply's
 * timeline. Unlike [ImageRef] this stores the row id rather than only a path: a video row can
 * still be mid-render when the message is written, so the renderer resolves the current state
 * (and file) from the database rather than trusting a snapshot.
 */
data class VideoRef(
    val videoId: String,
    val filePath: String? = null,
)

/**
 * A finished Deep Research run, embedded in a reply's timeline.
 *
 * This carries the report text itself rather than only [runId] so the card and workspace still
 * work if the `research_runs` row is ever pruned — the run row is consulted only for the richer
 * extras (step timeline, full source records). Existing pre-redesign reports were persisted as a
 * plain `"report"` segment and are deliberately left in that shape; the segment type is what
 * routes a message to the legacy renderer, so old chats can never be mistaken for new ones.
 */
data class ResearchRef(
    val runId: String,
    val topic: String,
    val report: String,
    val engineLabel: String,
    /** True when the payload is Data Agent JSON rather than report markdown. */
    val structured: Boolean = false,
    val sourceCount: Int = 0,
    val stepCount: Int = 0,
    val durationMs: Long = 0L,
    val costInfo: String? = null,
    /** Set when the run ended badly — the card renders its error variant and offers a retry. */
    val error: String? = null,
)

/**
 * When a reasoning or search step ran, in milliseconds from the start of its reply. Kept as a
 * span rather than a length so overlapping searches aren't counted twice.
 */
data class StepTiming(val startMs: Long, val endMs: Long)

/** Wall-clock length of a run of steps, or null when none of them were timed. */
fun List<StepTiming?>.spanMs(): Long? {
    val timed = filterNotNull()
    if (timed.isEmpty()) return null
    return (timed.maxOf { it.endMs } - timed.minOf { it.startMs }).coerceAtLeast(0L)
}

/**
 * One block of a finished reply, persisted in arrival order so the rendered timeline
 * (reason → search → reason → search → answer) survives exactly as it streamed instead
 * of being merged into "all reasoning, then all searches, then text".
 */
data class PersistedSegment(
    val type: String, // "text" | "reasoning" | "search" | "advisor" | "fusion" | "subagent" | "artifact" | "image" | "video" | "research" | "stopped"
    val text: String? = null,
    val query: String? = null,
    val sources: List<SearchSource>? = null,
    val advisor: AdvisorAdvice? = null, // present when type == "advisor"
    val fusion: FusionAnalysis? = null, // present when type == "fusion"
    val subagent: SubagentResult? = null, // present when type == "subagent"
    val artifact: ArtifactRef? = null, // present when type == "artifact"
    val image: ImageRef? = null, // present when type == "image"
    val video: VideoRef? = null, // present when type == "video"
    val research: ResearchRef? = null, // present when type == "research"
    val timing: StepTiming? = null, // "reasoning" | "search"; absent on replies saved before it existed
)

/** One archived assistant answer kept when a prompt is edited and the reply is regenerated. */
data class ReplyVersion(
    val content: String,
    val reasoning: String? = null,
    val toolEventsJson: String? = null,
    val citationsJson: String? = null,
    val segmentsJson: String? = null,
)

/** Shared Moshi adapters for the ChatMessage.toolEventsJson / citationsJson columns. */
object ToolEventJson {
    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val toolEventsAdapter: JsonAdapter<List<ToolEvent>> = moshi.adapter(
        Types.newParameterizedType(List::class.java, ToolEvent::class.java)
    )

    private val citationsAdapter: JsonAdapter<List<Citation>> = moshi.adapter(
        Types.newParameterizedType(List::class.java, Citation::class.java)
    )

    private val segmentsAdapter: JsonAdapter<List<PersistedSegment>> = moshi.adapter(
        Types.newParameterizedType(List::class.java, PersistedSegment::class.java)
    )

    private val replyVersionsAdapter: JsonAdapter<List<ReplyVersion>> = moshi.adapter(
        Types.newParameterizedType(List::class.java, ReplyVersion::class.java)
    )

    private val attachmentsAdapter: JsonAdapter<List<MessageAttachment>> = moshi.adapter(
        Types.newParameterizedType(List::class.java, MessageAttachment::class.java)
    )

    fun toolEventsToJson(events: List<ToolEvent>): String? =
        if (events.isEmpty()) null else toolEventsAdapter.toJson(events)

    fun toolEventsFromJson(json: String?): List<ToolEvent> =
        json?.let { runCatching { toolEventsAdapter.fromJson(it) }.getOrNull() } ?: emptyList()

    fun citationsToJson(citations: List<Citation>): String? =
        if (citations.isEmpty()) null else citationsAdapter.toJson(citations)

    fun citationsFromJson(json: String?): List<Citation> =
        json?.let { runCatching { citationsAdapter.fromJson(it) }.getOrNull() } ?: emptyList()

    fun segmentsToJson(segments: List<PersistedSegment>): String? =
        if (segments.isEmpty()) null else segmentsAdapter.toJson(segments)

    fun segmentsFromJson(json: String?): List<PersistedSegment> =
        json?.let { runCatching { segmentsAdapter.fromJson(it) }.getOrNull() } ?: emptyList()

    fun replyVersionsToJson(versions: List<ReplyVersion>): String? =
        if (versions.isEmpty()) null else replyVersionsAdapter.toJson(versions)

    fun replyVersionsFromJson(json: String?): List<ReplyVersion> =
        json?.let { runCatching { replyVersionsAdapter.fromJson(it) }.getOrNull() } ?: emptyList()

    fun attachmentsToJson(attachments: List<MessageAttachment>): String? =
        if (attachments.isEmpty()) null else attachmentsAdapter.toJson(attachments)

    fun attachmentsFromJson(json: String?): List<MessageAttachment> =
        json?.let { runCatching { attachmentsAdapter.fromJson(it) }.getOrNull() } ?: emptyList()
}

/**
 * Browse archived + current assistant answers on a [ChatMessage].
 * Index 0 is the oldest archived reply; the last index is the live row (latest).
 */
object ReplyVersions {
    fun archived(message: ChatMessage): List<ReplyVersion> =
        ToolEventJson.replyVersionsFromJson(message.replyVersionsJson)

    fun count(message: ChatMessage): Int = archived(message).size + 1

    fun display(message: ChatMessage, index: Int): ChatMessage {
        val prior = archived(message)
        val latest = prior.size
        val i = index.coerceIn(0, latest)
        if (i >= latest) return message
        val snap = prior[i]
        return message.copy(
            content = snap.content,
            reasoning = snap.reasoning,
            toolEventsJson = snap.toolEventsJson,
            citationsJson = snap.citationsJson,
            segmentsJson = snap.segmentsJson,
        )
    }

    fun textFromSegments(segmentsJson: String?): String {
        val segments = ToolEventJson.segmentsFromJson(segmentsJson)
        if (segments.isEmpty()) return ""
        return segments.mapNotNull { segment ->
            when (segment.type) {
                "text", "report", "data" -> segment.text
                else -> null
            }
        }.filter { !it.isNullOrBlank() }.joinToString("\n\n")
    }

    /** Snapshot the live assistant row into a [ReplyVersion] (for archiving on edit). */
    fun snapshot(message: ChatMessage): ReplyVersion = ReplyVersion(
        content = message.content,
        reasoning = message.reasoning,
        toolEventsJson = message.toolEventsJson,
        citationsJson = message.citationsJson,
        segmentsJson = message.segmentsJson,
    )

    /** Append the current answer to its existing history before replacing the row. */
    fun archiveCurrent(message: ChatMessage): String? =
        ToolEventJson.replyVersionsToJson(archived(message) + snapshot(message))
}
