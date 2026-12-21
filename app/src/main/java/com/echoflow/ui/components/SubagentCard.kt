package com.echoflow.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * One Echo Agent delegation in the reply. While [active] it shows the task handed off; once
 * resolved it settles to one line that opens to the brief and the result. A failed delegation
 * stays open so the error is never hidden. One answer may hold several of these.
 */
@Composable
fun SubagentCard(
    taskName: String,
    taskDescription: String,
    workerModel: String,
    outcome: String?,
    error: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val hasOutcome = !outcome.isNullOrBlank()
    val hasError = !error.isNullOrBlank()
    var userToggled by remember { mutableStateOf<Boolean?>(null) }
    val expanded = userToggled ?: hasError
    DotDisclosure(
        live = active,
        state = DotState.Delegate,
        title = taskName.ifBlank { if (active) "Delegating" else "Delegated task" },
        detail = taskDescription.ifBlank { shortModel(workerModel) },
        settledMeta = if (hasError) "failed" else shortModel(workerModel).takeIf { it.isNotBlank() },
        expanded = expanded,
        onToggle = { userToggled = !expanded },
        canToggle = !active || taskDescription.isNotBlank(),
        // Several can run at once, so each one takes less room than a lone step.
        orbSize = SubagentOrbSize,
        modifier = modifier,
    ) {
        if (taskDescription.isNotBlank()) {
            DotNote("Task brief", isLast = active) { NoteText(taskDescription) }
        }
        when {
            hasError -> DotNote("Error", isLast = true) {
                Text(
                    error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            hasOutcome -> DotNote("Result", isLast = true) {
                RichMarkdown(outcome.orEmpty(), Modifier.fillMaxWidth())
            }
            !active -> DotNote("Result", isLast = true) {
                NoteText("The Echo Agent ran; no result text was returned separately.")
            }
        }
    }
}

/**
 * Waiting state for an Echo Agents run. The request is non-streaming, so this covers the whole
 * wait until the delegations, reasoning and answer arrive together.
 */
@Composable
fun AgentDeployingCard(modifier: Modifier = Modifier) {
    DotLiveRow(
        DotState.Delegate,
        "Deploying agents",
        "Planning, delegating and gathering results",
        modifier,
    )
}
