package com.echoflow.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.echoflow.ui.SettingsViewModel
import com.echoflow.ui.theme.Spacing
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.prompt.IntelligentUiLevel

/** The short description of a level (01 §20.5); also the settings row summary. */
internal fun IntelligentUiLevel.summary(): String = when (this) {
    IntelligentUiLevel.OFF -> "Replies stay as text."
    IntelligentUiLevel.BALANCED -> "Adds interactive UI when it clearly helps."
    IntelligentUiLevel.IMMERSIVE -> "Leans into rich, interactive answers."
}

internal fun IntelligentUiLevel.title(): String = when (this) {
    IntelligentUiLevel.OFF -> "Off"
    IntelligentUiLevel.BALANCED -> "Balanced"
    IntelligentUiLevel.IMMERSIVE -> "Immersive"
}

/** Settings → Intelligent UI (05 §11.1). */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun IntelligentUiPage(viewModel: SettingsViewModel, onOpenLibrary: () -> Unit = {}, onBack: () -> Unit) {
    val level by viewModel.intelligentUiLevel.collectAsState()
    val autoFix by viewModel.echoUiAutoFix.collectAsState()
    val scripts by viewModel.echoUiScripts.collectAsState()
    val uiModel by viewModel.echoUiModel.collectAsState()
    val appEngine by viewModel.echoUiAppEngine.collectAsState()
    val localModelId by viewModel.echoUiLocalModel.collectAsState()
    val cloudModels by viewModel.echoUiCloudModels.collectAsState()
    val localModels by viewModel.echoUiLocalModels.collectAsState()
    var explainer by remember { mutableStateOf(false) }
    SettingsPageScaffold(title = "Intelligent UI", subtitle = "Powered by Echo UI", onBack = onBack) {
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            IntelligentUiLevel.entries.forEach { l ->
                val selected = l == level
                OutlinedCard(
                    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { viewModel.setIntelligentUiLevel(l) },
                    colors = CardDefaults.outlinedCardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.padding(Spacing.base), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected, null)
                        Spacer(Modifier.size(Spacing.m))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                Text(l.title(), style = MaterialTheme.typography.titleMedium)
                                if (l == IntelligentUiLevel.OFF) Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
                                    Text("Default", Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                                }
                            }
                            Text(l.summary(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Text(
            "Creating new Intelligent UI uses cloud models. Apps and widgets you create can run their built-in AI on either cloud or on-device local models.",
            Modifier.padding(top = Spacing.s),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val model by viewModel.selectedModel.collectAsState()
        if (!model.startsWith("local/")) {
            PageSection("Live UI capability", "For ${model.substringAfterLast('/')} — what this model is trusted to build.")
            var override by remember(model) { mutableStateOf(viewModel.echoUiTierOverride(model)) }
            val auto = com.echoflow.weave.runtime.tiers.EchoUiModelTiers.tierFor(model, false, null)
            val names = listOf("Off", "Display", "Interactive", "Agentic", "Extreme")
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                (listOf(null to "Automatic (${names[auto]})") + names.mapIndexed { i, n -> i to n }).forEach { (t, label) ->
                    androidx.compose.material3.FilterChip(override == t, { override = t; viewModel.setEchoUiTierOverride(model, t) }, { Text(label) })
                }
            }
        }

        PageSection("App & widget AI engine", "Where self-contained !ai calls run inside mini-apps and widgets.")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            listOf(
                "auto" to "Auto (Cloud + Local fallback)",
                "cloud" to "Cloud only",
                "local" to "On-device (Free & Offline)",
            ).forEach { (key, label) ->
                androidx.compose.material3.FilterChip(
                    selected = appEngine == key,
                    onClick = { viewModel.setEchoUiAppEngine(key) },
                    label = { Text(label) },
                )
            }
        }
        if (localModels.isNotEmpty() && appEngine != "cloud") {
            var showAllLocal by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            val visibleLocal = if (showAllLocal) localModels else localModels.take(6)
            Text("Preferred on-device model", Modifier.padding(top = Spacing.s), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                androidx.compose.material3.FilterChip(
                    selected = localModelId == null,
                    onClick = { viewModel.setEchoUiLocalModel(null) },
                    label = { Text("First installed") },
                )
                visibleLocal.forEach { lm ->
                    androidx.compose.material3.FilterChip(
                        selected = localModelId == lm.id,
                        onClick = { viewModel.setEchoUiLocalModel(lm.id) },
                        label = { Text(lm.name) },
                    )
                }
                if (localModels.size > 6) {
                    androidx.compose.material3.FilterChip(
                        selected = showAllLocal,
                        onClick = { showAllLocal = !showAllLocal },
                        label = { Text(if (showAllLocal) "Show fewer" else "Show all (${localModels.size})") },
                    )
                }
            }
        }

        PageSection("Live updates")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            androidx.compose.material3.FilterChip(
                selected = uiModel.isNullOrBlank(),
                onClick = { viewModel.setEchoUiModel(null) },
                label = { Text("Same as chat") },
            )
            cloudModels.filter { !it.id.startsWith("local/") }.take(6).forEach { cm ->
                androidx.compose.material3.FilterChip(
                    selected = uiModel == cm.id,
                    onClick = { viewModel.setEchoUiModel(cm.id) },
                    label = { Text(cm.name.ifBlank { cm.id.substringAfterLast('/') }) },
                )
            }
        }
        OutlinedTextField(
            uiModel ?: "", { viewModel.setEchoUiModel(it.trim().ifEmpty { null }) },
            Modifier.fillMaxWidth().padding(top = Spacing.xs),
            label = { Text("Custom model ID (optional)") },
            placeholder = { Text("Same as the chat") },
            supportingText = { Text("Used when a block updates itself or runs cloud !ai calls.") },
            singleLine = true,
        )
        // the whole row is the switch, so a screen reader announces it with its label
        Row(Modifier.fillMaxWidth().toggleable(autoFix, role = Role.Switch) { viewModel.setEchoUiAutoFix(it) }.padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Auto-fix broken blocks", style = MaterialTheme.typography.bodyLarge)
                Text("Sends one hidden request to repair a block the model got wrong.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(autoFix, null)
        }
        // the whole row is the switch, so a screen reader announces it with its label
        Row(Modifier.fillMaxWidth().toggleable(scripts, role = Role.Switch) { viewModel.setEchoUiScripts(it) }.padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Script functions", style = MaterialTheme.typography.bodyLarge)
                Text("Lets the most capable models add small JavaScript functions to a block. They run on your phone with no network or file access.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(scripts, null)
        }
        TextButton(onOpenLibrary) {
            Icon(TokenResolver.icon("bookmarks"), null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Made for you")
        }
        TextButton({ explainer = true }) {
            Icon(TokenResolver.icon("help"), null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("What is Intelligent UI?")
        }
    }
    if (explainer) ModalBottomSheet({ explainer = false }) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("What is Intelligent UI?", style = MaterialTheme.typography.titleLarge)
            Text("When an answer is easier to use than to read — a calculator, a chart, a checklist, a quiz — the model can reply with a small interactive block right in the chat. You can drag, tap and type in it; it remembers what you did.", style = MaterialTheme.typography.bodyMedium)
            Text("Blocks only do things inside the block. Anything that leaves the app, like opening a link or adding a calendar event, always asks you first.", style = MaterialTheme.typography.bodyMedium)
            Text("Off keeps replies as text. You can still ask for UI, or tap “Make interactive” on any reply. Each chat can have its own level from the + menu.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
