package com.echoflow.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.echoflow.ui.theme.rememberReducedMotion

/** Smaller orb for rows that can appear several at a time. */
internal val SubagentOrbSize = 44.dp

internal val DotEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

internal fun dotRevealEnter(reducedMotion: Boolean): EnterTransition =
    if (reducedMotion) fadeIn(snap()) + expandVertically(snap())
    else expandVertically(tween(360, easing = DotEasing), expandFrom = Alignment.Top) + fadeIn(tween(220))

internal fun dotRevealExit(reducedMotion: Boolean): ExitTransition =
    if (reducedMotion) fadeOut(snap()) + shrinkVertically(snap())
    else shrinkVertically(tween(260, easing = DotEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(140))

/**
 * One piece of work in the reply, with no container of its own: a [DotOrb] and two lines while it
 * is [live], a single quiet line with [marks] once it is done. [content] opens underneath.
 */
@Composable
internal fun DotDisclosure(
    live: Boolean,
    state: DotState,
    title: String,
    detail: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    canToggle: Boolean = true,
    /** Sits after the live title, for a running time. */
    liveMeta: String? = null,
    /** Follows the settled title on the same line. */
    settledMeta: String? = null,
    marks: List<DotState> = listOf(state),
    orbSize: Dp = DotOrbSize,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    Column(modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = live,
            transitionSpec = {
                if (reducedMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                else fadeIn(tween(260, delayMillis = 80)) togetherWith fadeOut(tween(140))
            },
            label = "dot-disclosure",
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(
                    enabled = canToggle,
                    onClickLabel = if (expanded) "Hide steps" else "Show steps",
                    onClick = onToggle,
                )
                .semantics(mergeDescendants = true) {
                    if (canToggle) stateDescription = if (expanded) "Expanded" else "Collapsed"
                },
        ) { isLive ->
            if (isLive) {
                DotLiveRow(state, title, detail, meta = liveMeta, orbSize = orbSize)
            } else {
                SettledRow(marks, title, settledMeta, expanded, canToggle, reducedMotion)
            }
        }
        AnimatedVisibility(
            visible = expanded && canToggle,
            enter = dotRevealEnter(reducedMotion),
            exit = dotRevealExit(reducedMotion),
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), content = content)
        }
    }
}

/** The live line: orb, what is happening, and the one detail worth reading right now. */
@Composable
internal fun DotLiveRow(
    state: DotState,
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    meta: String? = null,
    orbSize: Dp = DotOrbSize,
    trailing: @Composable () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DotOrb(state, size = orbSize)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (meta != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (!detail.isNullOrBlank()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
private fun SettledRow(
    marks: List<DotState>,
    title: String,
    meta: String?,
    expanded: Boolean,
    canToggle: Boolean,
    reducedMotion: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val chevron by animateFloatAsState(
        if (expanded) 180f else 0f,
        if (reducedMotion) snap() else tween(300, easing = DotEasing),
        label = "dot-disclosure-chevron",
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            marks.forEach { DotMark(it) }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!meta.isNullOrBlank()) {
            Text(
                " · $meta",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (canToggle) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp).rotate(chevron),
                tint = cs.onSurfaceVariant,
            )
        }
    }
}

/** A dotted line at [x], from [top] to the bottom of the element less [bottomGap]. */
internal fun Modifier.dottedRail(color: Color, x: Dp, top: Dp, bottomGap: Dp = 0.dp): Modifier = drawBehind {
    val step = 6.dp.toPx()
    val radius = 1.dp.toPx()
    var y = top.toPx()
    val end = size.height - bottomGap.toPx()
    while (y <= end) {
        drawCircle(color, radius, Offset(x.toPx(), y))
        y += step
    }
}

/** A titled passage inside an opened [DotDisclosure], tied to the next one by the dotted rail. */
@Composable
internal fun DotNote(title: String, isLast: Boolean, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (isLast) Modifier else Modifier.dottedRail(cs.outlineVariant, x = 9.dp, top = 24.dp)),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DotMark(DotState.Wait, Modifier.padding(top = 1.dp))
        Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}
