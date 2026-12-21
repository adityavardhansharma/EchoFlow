package com.echoflow.ui.legacy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import com.echoflow.data.ChatMessage
import com.echoflow.data.Citation
import com.echoflow.data.PersistedSegment
import com.echoflow.data.ToolEventJson
import com.echoflow.ui.components.SearchActivityCard
import com.echoflow.ui.components.MarkdownText
import com.echoflow.ui.theme.Spacing
import androidx.compose.ui.unit.dp

/**
 * The parts of an assistant message that only old rows ever reach. `ChatMessageBubble` dispatches
 * here and nowhere else decides it; like the rest of `ui/legacy`, composition is frozen so old chats
 * keep looking the way they were written.
 */

/** Segment types that research wrote before the timeline redesign. New research writes `"research"`. */
internal val LEGACY_RESEARCH_SEGMENT_TYPES = setOf("plan", "report", "data")

/**
 * Pre-redesign research: a `"report"` or `"data"` segment, with the run's plan (its own `"plan"`
 * segment) folded into the report card as a disclosure. The `"plan"` segment draws nothing itself.
 */
@Composable
internal fun LegacyResearchSegment(
    segment: PersistedSegment,
    segments: List<PersistedSegment>,
    citations: List<Citation>,
    isLast: Boolean,
    onCopy: () -> Unit,
) {
    when (segment.type) {
        "report" -> {
            val planSteps = remember(segments) {
                segments.firstOrNull { it.type == "plan" }?.text
                    ?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
            }
            LegacyReportCard(
                report = segment.text.orEmpty(),
                citations = citations,
                planSteps = planSteps,
                onCopy = onCopy,
            )
        }
        "data" -> LegacyDataResultCard(
            json = segment.text.orEmpty(),
            citations = citations,
            onCopy = onCopy,
        )
        else -> return
    }
    if (!isLast) Spacer(Modifier.height(Spacing.s))
}

/**
 * Messages saved before the `segmentsJson` timeline column existed keep their reasoning and
 * searches in the flat `reasoning` / `toolEventsJson` columns, so their order is lost: all the
 * reasoning draws as one block, then every search, then (drawn by the caller) the answer.
 */
@Composable
internal fun LegacyFlatReplyPrelude(message: ChatMessage, messageKey: String) {
    val reasoningText = message.reasoning
    if (!reasoningText.isNullOrBlank()) {
        LegacyReasoningSection(reasoningText)
        Spacer(Modifier.height(Spacing.s))
    }
    val toolEvents = remember(messageKey, message.toolEventsJson) {
        ToolEventJson.toolEventsFromJson(message.toolEventsJson)
    }
    toolEvents.forEach { event ->
        SearchActivityCard(query = event.query, sources = event.sources, active = false)
        Spacer(Modifier.height(Spacing.s))
    }
}

/** The tinted reasoning box replies had before the activity trail, always finished and collapsed. */
@Composable
private fun LegacyReasoningSection(reasoning: String) {
    var expanded by remember { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "reasoning-chevron")
    val toggleInteraction = remember { MutableInteractionSource() }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = toggleInteraction, indication = null, onClick = { expanded = !expanded }),
    ) {
        Column(Modifier.padding(horizontal = Spacing.base, vertical = Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Psychology, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(Spacing.s))
                Text(
                    "Reasoning",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Default.KeyboardArrowDown, if (expanded) "Collapse" else "Expand",
                    Modifier.size(20.dp).rotate(chevron),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                MarkdownText(
                    reasoning,
                    Modifier.fillMaxWidth().padding(top = Spacing.s),
                    textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
