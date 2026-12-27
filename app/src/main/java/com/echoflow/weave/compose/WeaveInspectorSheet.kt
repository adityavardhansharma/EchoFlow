package com.echoflow.weave.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WDate
import com.echoflow.weave.core.eval.WDateTime
import com.echoflow.weave.core.eval.WDur
import com.echoflow.weave.core.eval.WImage
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.WTime
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.runtime.WeaveBlockController

/**
 * Pure summary entry for one live `$state` variable in [WeaveInspectorSheet].
 */
data class StateInspectorEntry(
    val name: String,
    val typeTag: String,
    val preview: String,
)

object WeaveStateInspector {
    fun summarize(state: Map<String, WValue>): List<StateInspectorEntry> =
        state.entries.sortedBy { it.key }.map { (k, v) ->
            StateInspectorEntry(
                name = k,
                typeTag = typeTag(v),
                preview = previewValue(v),
            )
        }

    fun typeTag(v: WValue): String = when (v) {
        is WNum -> "num"
        is WStr -> "str"
        is WBool -> "bool"
        is WSym -> "sym"
        is WDate -> "date"
        is WTime -> "time"
        is WDateTime -> "datetime"
        is WDur -> "dur"
        is WImage -> "image"
        is WList -> "list[${v.items.size}]"
        is WRec -> if ("loading" in v.fields && "text" in v.fields) "ai" else "rec{${v.fields.size}}"
        WNull -> "null"
        else -> "val"
    }

    fun previewValue(v: WValue, depth: Int = 0): String = when (v) {
        is WNum -> if (v.v % 1.0 == 0.0) v.v.toLong().toString() else String.format(java.util.Locale.US, "%.3f", v.v).trimEnd('0').trimEnd('.')
        is WStr -> "\"${v.v.replace('\n', ' ').take(80)}\""
        is WBool -> v.v.toString()
        is WSym -> v.name
        is WDate -> v.v.toString()
        is WTime -> v.v.toString()
        is WDateTime -> v.v.toString()
        is WDur -> "${v.ms}ms"
        is WImage -> "image(${v.uri.takeLast(28)})"
        WNull -> "null"
        is WList -> if (depth > 0) "[${v.items.size} items]" else "[" + v.items.take(4).joinToString(", ") { previewValue(it, depth + 1) } + (if (v.items.size > 4) ", …" else "") + "]"
        is WRec -> if (depth > 0) "{${v.fields.size} fields}" else "{" + v.fields.entries.take(4).joinToString(", ") { "${it.key}: ${previewValue(it.value, depth + 1)}" } + (if (v.fields.size > 4) ", …" else "") + "}"
        else -> v.toString().take(60)
    }
}

/**
 * Interactive X-Ray State Inspector & Time-Travel Undo/Redo modal sheet for any Weave block.
 * Lets users inspect every live `$state` variable, step backward/forward through state history,
 * reset individual variables or the entire block, and copy canonical Weave source.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeaveInspectorSheet(
    controller: WeaveBlockController,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // Observe controller.version so every Undo/Redo/Reset refreshes the sheet immediately
    @Suppress("UNUSED_VARIABLE")
    val rev = controller.version
    val entries = WeaveStateInspector.summarize(controller.session?.state ?: emptyMap())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = scheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live State Inspector",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "${controller.title ?: "Weave Block"} • ${entries.size} state vars",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = {
                        controller.hostEffect("copy", listOf(WStr(controller.source())))
                        controller.flashChip("Source copied")
                    },
                ) {
                    Text("Copy code")
                }
            }

            // Time-travel controls: Undo, Redo, Reset All
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { controller.undo() },
                    enabled = controller.canUndo,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(TokenResolver.icon("undo"), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(if (controller.undoSteps > 0) "Undo (${controller.undoSteps})" else "Undo", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { controller.redo() },
                    enabled = controller.canRedo,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(TokenResolver.icon("redo"), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(if (controller.redoSteps > 0) "Redo (${controller.redoSteps})" else "Redo", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { controller.resetAll() },
                ) {
                    Text("Reset")
                }
            }

            if (entries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "This block is stateless (no \$variables declared).",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "\$${entry.name}",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = scheme.primary,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = scheme.secondaryContainer,
                                        ) {
                                            Text(
                                                text = entry.typeTag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = scheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = entry.preview,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = scheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { controller.resetState(entry.name) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        TokenResolver.icon("restart_alt"),
                                        contentDescription = "Reset ${entry.name}",
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}
