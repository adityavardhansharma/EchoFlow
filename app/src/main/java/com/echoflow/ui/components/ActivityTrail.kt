package com.echoflow.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.echoflow.data.SearchSource
import com.echoflow.data.StepTiming
import com.echoflow.data.spanMs
import com.echoflow.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/** One reasoning or web-search step inside an [ActivityTrail], in the order the model took it. */
sealed interface ActivityStep {
    val active: Boolean
    val timing: StepTiming?

    data class Thought(
        val text: String,
        override val active: Boolean,
        override val timing: StepTiming? = null,
    ) : ActivityStep

    data class Search(
        val query: String,
        val sources: List<SearchSource>,
        override val active: Boolean,
        override val timing: StepTiming? = null,
    ) : ActivityStep
}

/**
 * Every consecutive reasoning and web-search step of a reply, folded into one line of work.
 *
 * Live, an orb and two lines say what the model is doing now. Done, it becomes one quiet line
 * ("Worked for 14s · 8 sources"). Tapping opens a timeline where each step expands on its own.
 *
 * [working] keeps the trail live between steps, such as while the model reads search results and
 * no single step is active.
 */
@Composable
fun ActivityTrail(
    steps: List<ActivityStep>,
    modifier: Modifier = Modifier,
    working: Boolean = false,
    /** When the live run began, if known; otherwise the time this trail was first drawn. */
    startedAt: Long? = null,
) {
    if (steps.isEmpty()) return
    val live = working || steps.any { it.active }
    val current = steps.lastOrNull { it.active } ?: steps.last()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var openStep by rememberSaveable { mutableIntStateOf(-1) }

    val firstDrawn = remember { SystemClock.elapsedRealtime() }
    val since = startedAt ?: firstDrawn
    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(live, since) {
        while (live) {
            elapsedMs = SystemClock.elapsedRealtime() - since
            delay(1000)
        }
    }

    val summary = remember(steps, live) { if (live) null else TrailSummary.of(steps) }
    val note = remember(current) {
        when (current) {
            is ActivityStep.Thought -> ActivityText.liveNote(current.text)
            is ActivityStep.Search -> current.query
        }
    }
    DotDisclosure(
        live = live,
        state = if (current is ActivityStep.Search && current.active) DotState.Search else DotState.Think,
        title = summary?.title ?: when {
            current is ActivityStep.Search && current.active -> "Searching"
            current is ActivityStep.Search && current.sources.isNotEmpty() ->
                "Reading ${countOf(current.sources.size, "source")}"
            else -> "Thinking"
        },
        detail = note,
        liveMeta = if (elapsedMs >= 1000L) formatResearchDuration(elapsedMs) else null,
        settledMeta = summary?.meta,
        marks = remember(steps) { steps.map(::stateOf).distinct() },
        expanded = expanded,
        onToggle = { expanded = !expanded },
        modifier = modifier,
    ) {
        steps.forEachIndexed { index, step ->
            StepRow(
                step = step,
                isLast = index == steps.lastIndex,
                open = openStep == index && !step.active,
                onToggle = { openStep = if (openStep == index) -1 else index },
            )
        }
    }
}

/** The one line a finished trail settles into. */
internal data class TrailSummary(val title: String, val meta: String?) {
    companion object {
        fun of(steps: List<ActivityStep>): TrailSummary {
            val searches = steps.filterIsInstance<ActivityStep.Search>()
            val sources = searches.flatMap { it.sources }.distinctBy { it.url }.size
            // Replies saved before steps were timed, and ones too quick to be worth a number,
            // say what happened instead.
            val time = steps.map { it.timing }.spanMs()?.takeIf { it >= 1000L }?.let(::formatResearchDuration)
            val title = when {
                time != null && searches.isEmpty() -> "Thought for $time"
                time != null -> "Worked for $time"
                searches.size > 1 -> "Searched ${searches.size} times"
                searches.size == 1 -> "Searched the web"
                else -> "Thought it through"
            }
            return TrailSummary(title, if (searches.isEmpty()) null else countOf(sources, "source"))
        }
    }
}

private fun countOf(n: Int, noun: String) = if (n == 1) "1 $noun" else "$n ${noun}s"

private fun stateOf(step: ActivityStep): DotState = when (step) {
    is ActivityStep.Thought -> DotState.Think
    is ActivityStep.Search -> DotState.Search
}

// ── Timeline ───────────────────────────────────────────────────────────────────────────────

@Composable
private fun StepRow(
    step: ActivityStep,
    isLast: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val chevron by animateFloatAsState(
        if (open) 180f else 0f,
        if (reducedMotion) snap() else tween(300, easing = DotEasing),
        label = "step-chevron",
    )
    val thought = remember(step) { (step as? ActivityStep.Thought)?.let { ActivityText.thought(it.text) } }
    val title = when (step) {
        is ActivityStep.Thought -> if (step.active) "Thinking" else thought?.title.orEmpty()
        is ActivityStep.Search -> step.query.ifBlank { "Web search" }
    }
    val meta = remember(step, thought) {
        when (step) {
            is ActivityStep.Thought ->
                if (step.active) ActivityText.liveNote(step.text) else thoughtPreview(thought)
            is ActivityStep.Search -> searchMeta(step)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            // The rail runs from under this mark to the next one, through any open body.
            .then(if (isLast) Modifier else Modifier.dottedRail(cs.outlineVariant, x = 10.dp, top = 38.dp)),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Still, even for the step in progress: the orb above is the only thing that moves.
        DotMark(
            stateOf(step),
            Modifier.padding(top = 12.dp),
            size = 20.dp,
            color = if (step.active) cs.primary else cs.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !step.active, onClickLabel = if (open) "Collapse" else "Expand", onClick = onToggle)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.onSurface,
                        maxLines = if (open) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meta.isNotBlank() && !(open && step is ActivityStep.Thought)) {
                        Text(
                            meta,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (step is ActivityStep.Search && !step.active && !open && step.sources.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    FaviconStack(step.sources, 16.dp, cs.surface)
                }
                if (!step.active) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).rotate(chevron),
                        tint = cs.onSurfaceVariant,
                    )
                }
            }
            AnimatedVisibility(
                visible = open,
                enter = dotRevealEnter(reducedMotion),
                exit = dotRevealExit(reducedMotion),
            ) {
                when (step) {
                    is ActivityStep.Thought -> MarkdownText(
                        thought?.body?.ifBlank { step.text } ?: step.text,
                        Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, bottom = 12.dp),
                        textColor = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    is ActivityStep.Search -> SourceList(step.sources)
                }
            }
        }
    }
}

/** The text after the title, so the second line doesn't repeat the first. */
private fun thoughtPreview(thought: ActivityText.Thought?): String {
    if (thought == null) return ""
    val body = ActivityText.plain(thought.body.take(400))
    return body.removePrefix(thought.title.removeSuffix("…")).trimStart('.', ':', '!', '?', ' ')
}

private fun searchMeta(step: ActivityStep.Search): String {
    val sites = step.sources.map { hostOf(it.url) }.distinct()
    return when {
        step.active -> "Searching…"
        step.sources.isEmpty() -> "No results"
        else -> buildString {
            append(countOf(step.sources.size, "source"))
            append(" · ")
            append(sites.take(2).joinToString(", "))
            if (sites.size > 2) append(" +${sites.size - 2}")
        }
    }
}

@Composable
private fun SourceList(sources: List<SearchSource>) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(
        Modifier.padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        sources.forEachIndexed { index, source ->
            Surface(
                onClick = { openUrl(context, source.url) },
                shape = groupedItemShape(index, sources.size, large = 16.dp, small = 4.dp),
                color = cs.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = faviconUrl(source.url),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp).clip(CircleShape),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            source.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            hostOf(source.url),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Up to three favicons, one per site, overlapping with a ring in the surface colour. */
@Composable
private fun FaviconStack(sources: List<SearchSource>, diameter: Dp, ring: Color) {
    val sites = remember(sources) { sources.distinctBy { hostOf(it.url) }.take(3) }
    Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
        sites.forEach { source ->
            Box(Modifier.size(diameter).background(ring, CircleShape).padding(2.dp)) {
                AsyncImage(
                    model = faviconUrl(source.url),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            }
        }
    }
}
