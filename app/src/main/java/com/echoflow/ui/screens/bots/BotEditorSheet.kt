@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.echoflow.ui.screens.bots

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.echoflow.bots.Bot
import com.echoflow.bots.BotApproval
import com.echoflow.bots.BotShape
import com.echoflow.bots.BotTemplates
import com.echoflow.bots.BotTone
import com.echoflow.ui.components.ModelPill
import com.echoflow.ui.screens.chat.ModelPickerSheet
import com.echoflow.ui.theme.Spacing
import java.util.UUID

/**
 * Create or edit a bot. A new bot starts from a template row (or blank); every field stays
 * editable later. The job is a real field — the bot's standing brief — rather than something
 * buried in the first message, so it's always visible and editable.
 */
@Composable
internal fun BotEditorSheet(
    initial: Bot?,
    defaultModel: String,
    models: List<Pair<String, String>>,
    localModels: List<Pair<String, String>>,
    onManageModels: () -> Unit,
    onSave: (Bot) -> Unit,
    onDelete: (Bot) -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = initial == null
    val seedId = remember { initial?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var job by rememberSaveable { mutableStateOf(initial?.job.orEmpty()) }
    var shape by rememberSaveable { mutableStateOf(initial?.shape ?: BotShape.entries.random().name) }
    var tone by rememberSaveable { mutableStateOf(initial?.tone ?: BotTone.Primary.name) }
    var modelId by rememberSaveable { mutableStateOf(initial?.modelId ?: defaultModel) }
    var useComputer by rememberSaveable { mutableStateOf(initial?.useComputer ?: true) }
    var useWeb by rememberSaveable { mutableStateOf(initial?.useWeb ?: true) }
    var useBrowser by rememberSaveable { mutableStateOf(initial?.useBrowser ?: true) }
    var approval by rememberSaveable { mutableStateOf(initial?.approval ?: BotApproval.Risky.name) }
    var pickingModel by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val modelLabel = (models + localModels).firstOrNull { it.first == modelId }?.second
        ?: modelId.substringAfterLast('/').ifBlank { "Choose a model" }

    if (pickingModel) ModelPickerSheet(
        models = models, localModels = localModels, selectedId = modelId,
        onSelect = { modelId = it; pickingModel = false },
        onManage = { pickingModel = false; onManageModels() },
        onDismiss = { pickingModel = false },
    )
    if (confirmDelete && initial != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        icon = { Icon(Icons.Default.DeleteOutline, null) },
        title = { Text("Delete ${initial.name}?") },
        text = { Text("Its chat and memory are deleted, and it leaves every group. Files it saved on the computer stay.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(initial) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.base),
        ) {
            Row(Modifier.padding(horizontal = Spacing.l), verticalAlignment = Alignment.CenterVertically) {
                BotAvatar(name.ifBlank { "?" }, shape, tone, size = 56.dp)
                Spacer(Modifier.width(Spacing.base))
                Column(Modifier.weight(1f)) {
                    Text(if (isNew) "New bot" else "Edit bot", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (isNew) "A teammate with its own job, memory and screen." else "Changes apply from its next reply.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isNew) {
                Text("Start from", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.l))
                LazyRow(contentPadding = PaddingValues(horizontal = Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    items(BotTemplates.all, key = { it.name }) { template ->
                        val selected = name == template.name && job == template.job
                        Surface(
                            onClick = {
                                name = template.name; job = template.job; shape = template.shape.name; tone = template.tone.name
                                useComputer = template.useComputer; useBrowser = template.useBrowser; approval = template.approval.name
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.secondary) else null,
                            modifier = Modifier.width(148.dp).testTag("bot_template_${template.name}"),
                        ) {
                            Column(Modifier.padding(Spacing.m)) {
                                BotAvatar(template.name, template.shape.name, template.tone.name, size = 32.dp)
                                Spacer(Modifier.height(Spacing.s))
                                Text(template.name, style = MaterialTheme.typography.titleSmall)
                                Text(template.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Column(Modifier.padding(horizontal = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.base)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(32) },
                    label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("bot_name_field"),
                )
                OutlinedTextField(
                    value = job, onValueChange = { job = it.take(4000) },
                    label = { Text("Job") },
                    placeholder = { Text("What it's for, how it should work, what it must never do") },
                    minLines = 3, maxLines = 8, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("bot_job_field"),
                )

                Text("Look", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                    modifier = Modifier.selectableGroup(),
                ) {
                    BotShape.entries.forEach { option ->
                        val selected = option.name == shape
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .selectable(selected = selected, role = Role.RadioButton) { shape = option.name }
                                .semantics { contentDescription = "${option.name} shape" },
                            contentAlignment = Alignment.Center,
                        ) {
                            BotAvatar(name.ifBlank { "?" }, option.name, tone, size = if (selected) 40.dp else 30.dp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.selectableGroup()) {
                    BotTone.entries.forEachIndexed { index, option ->
                        val colors = botColors(option.name)
                        val selected = option.name == tone
                        Surface(
                            selected = selected, onClick = { tone = option.name }, shape = CircleShape, color = colors.container,
                            border = if (selected) BorderStroke(3.dp, colors.solid) else null,
                            modifier = Modifier.size(36.dp).semantics {
                                role = Role.RadioButton
                                contentDescription = "Colour ${index + 1} of ${BotTone.entries.size}"
                            },
                        ) {}
                    }
                }

                Text("Brain", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ModelPill(modelId = modelId, label = modelLabel, onClick = { pickingModel = true })
                Text(
                    "Using the computer works best with a model that can see images (Claude, GPT, Gemini, Grok, Qwen-VL…).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text("Tools", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ToolSwitch(Icons.Outlined.Public, "Web", "Search and read pages in seconds", useWeb) { useWeb = it }
                ToolSwitch(Icons.Outlined.TravelExplore, "Browser", "Clicks through websites in a cloud Chrome. No computer needed", useBrowser) { useBrowser = it }
                ToolSwitch(Icons.Outlined.Computer, "Computer", "A full Linux desktop and terminal, for files, downloads and code", useComputer) { useComputer = it }

                Text("Permission", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    BotApproval.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { approval = option.name }
                                .padding(vertical = Spacing.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = approval == option.name, onClick = { approval = option.name })
                            Column {
                                Text(option.label, style = MaterialTheme.typography.bodyLarge)
                                Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    if (initial != null) {
                        TextButton(onClick = { confirmDelete = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("Delete")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        enabled = name.isNotBlank(),
                        onClick = {
                            onSave(
                                (initial ?: Bot(id = seedId, name = "", job = "", modelId = modelId)).copy(
                                    name = name.trim(), job = job.trim(), shape = shape, tone = tone, modelId = modelId,
                                    useComputer = useComputer, useWeb = useWeb, useBrowser = useBrowser, approval = approval,
                                )
                            )
                        },
                        modifier = Modifier.testTag("bot_save"),
                    ) { Text(if (isNew) "Create" else "Save", fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun ToolSwitch(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onChange(!checked) }.padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
