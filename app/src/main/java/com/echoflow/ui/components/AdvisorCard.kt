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
 * One Echo Adviser consultation in the reply. While [active] it shows who is being asked and the
 * question; once answered it settles to one line that opens to the question and the full advice,
 * so a model leaning on a stronger one is always visible without crowding the answer.
 */
@Composable
fun AdvisorCard(
    advisorName: String,
    advisorModel: String,
    prompt: String,
    advice: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val hasAdvice = !advice.isNullOrBlank()
    var expanded by remember { mutableStateOf(false) }
    DotDisclosure(
        live = active,
        state = DotState.Delegate,
        title = if (active) "Asking $advisorName" else "$advisorName advised",
        detail = prompt.ifBlank { shortModel(advisorModel) },
        settledMeta = shortModel(advisorModel).takeIf { it.isNotBlank() },
        expanded = expanded,
        onToggle = { expanded = !expanded },
        canToggle = !active || prompt.isNotBlank(),
        modifier = modifier,
    ) {
        if (prompt.isNotBlank()) {
            DotNote("What the model asked", isLast = active) { NoteText(prompt) }
        }
        if (hasAdvice) {
            DotNote("Advice", isLast = true) { RichMarkdown(advice.orEmpty(), Modifier.fillMaxWidth()) }
        } else if (!active) {
            DotNote("Advice", isLast = true) {
                NoteText("The advisor was consulted; its written advice wasn't returned separately.")
            }
        }
    }
}

@Composable
internal fun NoteText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
