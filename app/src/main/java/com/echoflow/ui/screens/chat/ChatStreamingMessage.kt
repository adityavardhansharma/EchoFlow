
@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.echoflow.ui.screens.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.echoflow.data.ArtifactVersion
import com.echoflow.data.GeneratedVideo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.echoflow.ui.StreamRevealState
import com.echoflow.ui.StreamSegment
import com.echoflow.ui.components.AdvisorCard
import com.echoflow.ui.components.AgentDeployingCard
import com.echoflow.ui.components.ArtifactCard
import com.echoflow.ui.components.BrandMark
import com.echoflow.ui.components.DotLiveRow
import com.echoflow.ui.components.DotOrb
import com.echoflow.ui.components.DotState
import com.echoflow.ui.components.FusionCard
import com.echoflow.ui.components.MarkdownText
import com.echoflow.ui.components.RichMarkdown
import com.echoflow.ui.components.ActivityTrail
import com.echoflow.ui.components.ActivityStep
import com.echoflow.ui.components.ProvideCitationTitles
import com.echoflow.ui.components.SubagentCard
import com.echoflow.ui.theme.Spacing
import com.echoflow.ui.theme.rememberReducedMotion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first

/**
 * Shown while an on-device model is loaded into RAM (or a long chat is prefilled). This can take
 * from several seconds to a minute on first use, so it says why.
 */
@Composable
internal fun ModelLoadingRow(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        ReplyHeader()
        Spacer(Modifier.height(Spacing.s))
        DotLiveRow(DotState.Tool, "Loading model", "First use takes the longest")
    }
}

/**
 * The live assistant reply, rendered as an ordered timeline: reasoning traces, web search
 * steps and text blocks appear in the order the model produced them — so when the model
 * searches, writes, then searches again, the user sees exactly that.
 */
@Composable
internal fun StreamingAssistantBubble(
    segments: List<StreamSegment>,
    statusNote: String?,
    isStreaming: Boolean,
    revealState: StreamRevealState? = null,
    onArtifactOpen: (artifactId: String, version: Int) -> Unit = { _, _ -> },
    observeVideo: (String) -> Flow<GeneratedVideo?> = { flowOf(null) },
    observeArtifactVersions: (String) -> Flow<List<ArtifactVersion>> = { flowOf(emptyList()) },
    terminalText: List<String> = emptyList(),
    stopped: Boolean = false,
    onCopy: (() -> Unit)? = null,
) {
    val lastGeneratedMediaIndex = segments.indexOfLast {
        (it is StreamSegment.Image && it.filePath != null) || it is StreamSegment.Video
    }
    // Lets a long-pressed citation in the answer name the page this reply searched.
    val searchSources = remember(segments) { segments.filterIsInstance<StreamSegment.Search>().flatMap { it.sources } }
    ProvideCitationTitles(searchSources) {
        Column(Modifier.fillMaxWidth()) {
            ReplyHeader()
            Spacer(Modifier.height(Spacing.s))

            segments.forEachIndexed { index, segment ->
                val isLast = index == segments.lastIndex
                key(index) {
                    when (segment) {
                        is StreamSegment.Memory -> MemoryActivityLine(segment.label, segment.active)
                        is StreamSegment.Reasoning, is StreamSegment.Search -> {
                            // A run of reasoning and search steps renders once, as one trail, from
                            // its first segment; the rest of the run is drawn inside it.
                            if (index == 0 || !segments[index - 1].isActivity()) {
                                val run = activityRun(segments, index)
                                val steps = run.mapNotNull { i ->
                                    when (val step = segments[i]) {
                                        is StreamSegment.Reasoning -> ActivityStep.Thought(step.text, isStreaming && i == segments.lastIndex, step.timing)
                                            .takeIf { it.active || step.text.isNotBlank() }
                                        is StreamSegment.Search -> ActivityStep.Search(step.query, step.sources, step.active, step.timing)
                                        else -> null
                                    }
                                }
                                SkipFoldedReasoning(revealState, run.filter { segments[it] is StreamSegment.Reasoning })
                                if (steps.isNotEmpty()) {
                                    ActivityStart(revealState, index) { startedAt ->
                                        ActivityTrail(
                                            steps,
                                            // Nothing has followed the last step yet, so the model
                                            // is still on it even if the step itself has finished.
                                            working = isStreaming && run.last() == segments.lastIndex,
                                            startedAt = startedAt,
                                        )
                                    }
                                    Spacer(Modifier.height(Spacing.s))
                                }
                            }
                        }
                        is StreamSegment.Advisor -> {
                            AdvisorCard(
                                advisorName = segment.advisorName,
                                advisorModel = segment.advisorModel,
                                prompt = segment.prompt,
                                advice = segment.advice,
                                active = segment.active,
                            )
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.Fusion -> {
                            // Collapse the process shell once final answer text appears after this
                            // segment — same hierarchy as Reasoning (process yields to the answer).
                            val answerStarted = segments
                                .subList(index + 1, segments.size)
                                .any { it is StreamSegment.Text && it.text.isNotBlank() }
                            FusionCard(
                                panelName = segment.panelName,
                                models = segment.models,
                                analysis = segment.analysis,
                                active = segment.active,
                                isStreaming = isStreaming,
                                answerStarted = answerStarted,
                            )
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.AgentRun -> {
                            AgentDeployingCard()
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.Subagent -> {
                            SubagentCard(
                                taskName = segment.taskName,
                                taskDescription = segment.taskDescription,
                                workerModel = segment.workerModel,
                                outcome = segment.outcome,
                                error = segment.error,
                                active = segment.active,
                            )
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.Artifact -> {
                            ArtifactCard(
                                artifactId = segment.artifactId,
                                title = segment.title,
                                artifactType = segment.artifactType,
                                version = segment.version,
                                building = segment.building,
                                charCount = segment.charCount,
                                truncated = segment.truncated,
                                observeVersions = observeArtifactVersions,
                                onOpen = onArtifactOpen,
                            )
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.Image -> {
                            // One composable through generating → stretch → reveal → settled, so the
                            // dot field animates INTO the image instead of hard-swapping components.
                            com.echoflow.ui.components.GeneratedImageSegment(
                                filePath = segment.filePath,
                                pattern = segment.pattern,
                                previousImagePath = segment.previousImagePath,
                                animate = true,
                                onCopy = onCopy.takeIf { index == lastGeneratedMediaIndex },
                            )
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.Video -> {
                            val durable by remember(segment.videoId) { observeVideo(segment.videoId) }
                                .collectAsState(initial = null)
                            com.echoflow.ui.components.GeneratedVideoSegment(
                                videoId = segment.videoId,
                                filePath = durable?.filePath ?: segment.filePath,
                                pattern = segment.pattern,
                                aspectRatio = durable?.aspectRatio ?: segment.aspectRatio,
                                status = durable?.status ?: segment.status,
                                animate = segment.filePath == null,
                                errorMessage = durable?.error ?: segment.error,
                                onCopy = onCopy.takeIf { index == lastGeneratedMediaIndex },
                            )
                            Spacer(Modifier.height(Spacing.s))
                        }
                        is StreamSegment.Text -> {
                            SmoothStreamingText(
                                segment.text, Modifier.fillMaxWidth(),
                                revealState = revealState, segmentIndex = index,
                            )
                            if (!isLast) Spacer(Modifier.height(Spacing.s))
                        }
                    }
                }
            }

            // The answer is still arriving: the dots flatten into a wave under the last line.
            if (isStreaming && (segments.lastOrNull() as? StreamSegment.Text)?.text?.isNotBlank() == true) {
                DotOrb(DotState.Write, size = 40.dp)
            }

            terminalText.forEach { text ->
                if (text.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.s))
                    RichMarkdown(text, Modifier.fillMaxWidth())
                }
            }
            if (stopped) {
                Spacer(Modifier.height(Spacing.s))
                StoppedNotice()
            }

            statusNote?.let { note ->
                Spacer(Modifier.height(Spacing.s))
                Text(
                    note,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun StreamSegment.isActivity() = this is StreamSegment.Reasoning || this is StreamSegment.Search

/**
 * The time the activity run was first drawn, recorded once its composition commits. A discarded
 * composition never reaches [onCommit], so its timestamp can't become the timer's start.
 */
@Composable
private fun ActivityStart(revealState: StreamRevealState?, segmentIndex: Int, content: @Composable (startedAt: Long?) -> Unit) {
    var startedAt by remember { mutableStateOf(revealState?.activityStartedAt(segmentIndex)) }
    if (startedAt == null && revealState != null) {
        SideEffect { startedAt = revealState.activityStartedAt(segmentIndex, android.os.SystemClock.elapsedRealtime()) }
    }
    content(startedAt)
}

/** Indices of the unbroken run of reasoning / search segments starting at [start]. */
private fun activityRun(segments: List<StreamSegment>, start: Int): List<Int> {
    var end = start
    while (end + 1 < segments.size && segments[end + 1].isActivity()) end++
    return (start..end).toList()
}

/**
 * The trail never reveals reasoning through [SmoothStreamingText], so each folded reasoning segment
 * reports itself skipped — otherwise the producer would wait on a reader that never comes.
 */
@Composable
private fun SkipFoldedReasoning(revealState: StreamRevealState?, indices: List<Int>) {
    if (revealState == null) return
    val lifecycleOwner = LocalLifecycleOwner.current
    indices.forEach { segmentIndex ->
        key(segmentIndex) {
            val reader = remember { Any() }
            LaunchedEffect(revealState, segmentIndex, lifecycleOwner) {
                try {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        revealState.reportSkipped(reader, segmentIndex)
                    }
                } finally {
                    revealState.detach(reader)
                }
            }
        }
    }
}

/** Buffered, frame-synced text reveal shared by answers and live reasoning. */
@Composable
internal fun SmoothStreamingText(
    text: String,
    modifier: Modifier = Modifier,
    markdown: Boolean = true,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = MaterialTheme.colorScheme.onSurface,
    revealState: StreamRevealState? = null,
    segmentIndex: Int = -1,
) {
    val target by rememberUpdatedState(text)
    val reader = remember { Any() }
    // Coming back to a reply already on screen once picks up where it is, instead of typing
    // the whole answer out again.
    var shown by remember { mutableIntStateOf(revealState?.resumePoint(segmentIndex, text.length) ?: 0) }
    val pacer = remember { StreamingTextPacer().apply { startAt(shown) } }
    val reducedMotion = rememberReducedMotion()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(revealState, segmentIndex, lifecycleOwner, reducedMotion) {
        var firstStart = true
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                // Back from the background with the row still composed: text that arrived
                // meanwhile shows at once rather than being typed out.
                if (!firstStart) {
                    // resumePoint stays at 0 here: stopping the activity never abandons the
                    // viewport, so it can't tell a first viewing from a return.
                    val resume = revealState?.catchUpPoint(segmentIndex, target.length) ?: shown
                    if (resume > shown) {
                        shown = resume
                        pacer.startAt(resume)
                    }
                }
                firstStart = false
                revealState?.report(reader, segmentIndex, if (reducedMotion) target.length else shown)
                if (reducedMotion) {
                    snapshotFlow { target }.collect {
                        shown = it.length
                        revealState?.report(reader, segmentIndex, shown)
                    }
                } else {
                    while (true) {
                        // Completed blocks sleep instead of waking on every display frame.
                        snapshotFlow { target }.first { it.length != shown }
                        pacer.resume()
                        do {
                            val next = withFrameNanos { frame -> pacer.advance(target, frame) }
                            if (next != shown) {
                                shown = next
                                revealState?.report(reader, segmentIndex, shown)
                            }
                        } while (shown != target.length)
                    }
                }
            } finally {
                revealState?.detach(reader)
            }
        }
    }
    val revealed = if (reducedMotion) target else target.take(shown)
    if (markdown) {
        MarkdownText(text = revealed, modifier = modifier, textColor = color, style = style, streaming = true)
    } else {
        com.echoflow.ui.components.QuotableSelectionContainer { Text(text = revealed, style = style, color = color, modifier = modifier) }
    }
}

/** Shown from sending until the first event, laid out like the reply so nothing jumps when it lands. */
@Composable
internal fun ThinkingRow(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        ReplyHeader()
        Spacer(Modifier.height(Spacing.s))
        DotLiveRow(DotState.Wait, "Connecting", detail = null)
    }
}

/** The name above a reply. It never moves: while EchoFlow works, the orb is the moving part. */
@Composable
internal fun ReplyHeader() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BrandMark(size = 26.dp)
        Spacer(Modifier.width(Spacing.s))
        Text("EchoFlow", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** Red "Message stopped" line shown under a reply the user cancelled with the Stop button. */
@Composable
internal fun StoppedNotice(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Default.Stop,
            null,
            Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            "Message stopped",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
