package com.echoflow.ui.screens.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.echoflow.data.AppDatabase
import com.echoflow.weave.core.widget.WidgetStyle
import com.echoflow.weave.runtime.WeaveStudioTemplates
import com.echoflow.weave.runtime.storage.WeaveLibraryRow
import com.echoflow.weave.widget.WeaveWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.echoflow.ui.components.MarkdownExtensionBlock
import com.echoflow.ui.theme.Spacing
import com.echoflow.weave.compose.LocalWeaveRuntime
import com.echoflow.weave.compose.WeaveBlock
import com.echoflow.weave.compose.WeaveHostLayer
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.runtime.WeaveRuntime

/** "Made for you" (01 §23.5): kept blocks, each running standalone with live AI, tools and saved state. */
@Composable
internal fun WeaveLibraryPage(scripts: Boolean, onBack: () -> Unit) {
    val hostContext = LocalContext.current
    val appAi = remember(hostContext) { com.echoflow.weave.runtime.WeaveAppAi(hostContext) }
    val hiddenModel = remember(appAi) { appAi.asHiddenModel() }
    val tools = remember(hostContext) { com.echoflow.weave.runtime.WeaveTools.defaultTools(hostContext) }
    WeaveHostLayer(
        onSay = {},
        hiddenModel = hiddenModel,
        tools = tools,
        scripts = scripts,
        modelTier = { 4 },
    ) {
        val runtime = LocalWeaveRuntime.current ?: return@WeaveHostLayer
        val rows by remember(runtime) { runtime.observeLibrary() }.collectAsState(initial = emptyList())
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        // a widget tap asked for this block (05 §16.6): open it, then let the request go
        val request by WeaveWidgets.openRequest.collectAsState()
        val styleRev by WeaveWidgets.styleVersion.collectAsState()
        // each tap is its own request object, so a second tap for the same block opens it again
        var opening by remember { mutableStateOf<WeaveWidgets.OpenRequest?>(null) }
        LaunchedEffect(request) {
            val r = request ?: return@LaunchedEffect
            if (r.libraryId.isNotEmpty()) opening = r
            WeaveWidgets.openRequest.value = null
        }
        // Modern 1-tap Widget Studio preview & style sheet for any kept Library block
        var studioRow by remember { mutableStateOf<WeaveLibraryRow?>(null) }
        val pin: (WeaveLibraryRow) -> Unit = { row -> studioRow = row }
        studioRow?.let { row ->
            val headerHint = remember(row.source) {
                runCatching {
                    com.echoflow.weave.core.program.Compiler.compile(row.source, com.echoflow.weave.core.catalog.BuiltinCatalog).header.widgetStyle
                }.getOrNull()
            }
            val currentStyle = WeaveWidgets.styleFor(context, row.id, headerHint)
            com.echoflow.weave.widget.WidgetPinPreviewSheet(
                title = row.title,
                iconName = row.icon,
                source = row.source,
                stateJson = row.stateJson,
                initialStyle = currentStyle,
                onDismiss = { studioRow = null },
                onConfirmPin = { chosenStyle, allowRefresh ->
                    WeaveWidgets.setStyle(context, row.id, chosenStyle)
                    scope.launch {
                        val tools = withContext(Dispatchers.Default) {
                            WeaveWidgets.requestedBackgroundTools(row.source) + WeaveWidgets.queryTools(row)
                        }
                        WeaveWidgets.setConsent(context, row.id, if (allowRefresh) tools else emptySet())
                        WeaveWidgets.requestPin(context, row.id)
                    }
                    studioRow = null
                },
            )
        }
        SettingsPageScaffold(title = "Made for you", subtitle = "Self-contained apps, motion labs & widgets", onBack = onBack) {
            // Curated 1-tap flagship templates (motion labs, physics, !ai apps, modern widgets)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    "Explore Studio templates",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    val existingIds = rows.map { it.id }.toSet()
                    WeaveStudioTemplates.all.forEach { tpl ->
                        val added = tpl.id in existingIds
                        OutlinedCard(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
                                    val now = System.currentTimeMillis()
                                    if (dao.get(tpl.id) == null) {
                                        dao.upsert(
                                            WeaveLibraryRow(
                                                id = tpl.id,
                                                title = tpl.title,
                                                icon = tpl.icon,
                                                source = tpl.source,
                                                stateJson = "{}",
                                                lazyJson = "{}",
                                                createdAt = now,
                                                updatedAt = now,
                                                pinnedWidgetId = null,
                                            ),
                                        )
                                        WeaveWidgets.setStyle(context, tpl.id, tpl.defaultWidgetStyle)
                                    }
                                    withContext(Dispatchers.Main) {
                                        opening = WeaveWidgets.OpenRequest(tpl.id)
                                    }
                                }
                            },
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            modifier = Modifier.width(204.dp),
                        ) {
                            Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(TokenResolver.icon(tpl.icon), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(tpl.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                }
                                Text(tpl.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                Spacer(Modifier.height(2.dp))
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = if (added) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        if (added) "Open" else "Try & Add",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (added) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.s))
            if (rows.isEmpty()) {
                Text("Keep a block from chat or tap any Studio template above to launch it here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                rows.forEach { row ->
                    var open by remember(row.id) { mutableStateOf(false) }
                    val rowHeaderHint = remember(row.source) {
                        runCatching {
                            com.echoflow.weave.core.program.Compiler.compile(row.source, com.echoflow.weave.core.catalog.BuiltinCatalog).header.widgetStyle
                        }.getOrNull()
                    }
                    val activeStyle = remember(row.id, rowHeaderHint, styleRev) {
                        WeaveWidgets.styleFor(context, row.id, rowHeaderHint)
                    }
                    val inView = remember(row.id) { BringIntoViewRequester() }
                    LaunchedEffect(opening) {
                        if (opening?.libraryId != row.id) return@LaunchedEffect
                        open = true
                        // after the expanded block has laid out, scroll the card into view
                        withFrameNanos { }
                        withFrameNanos { }
                        inView.bringIntoView()
                    }
                    OutlinedCard(Modifier.fillMaxWidth().bringIntoViewRequester(inView), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Row(Modifier.fillMaxWidth().padding(start = Spacing.base, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(TokenResolver.icon(row.icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(row.title, Modifier.weight(1f).padding(start = Spacing.s), style = MaterialTheme.typography.titleSmall)
                            IconButton({ pin(row) }) { Icon(TokenResolver.icon("widgets"), "Pin as widget") }
                            IconButton({ open = !open }) { Icon(TokenResolver.icon(if (open) "expand_less" else "expand_more"), if (open) "Close" else "Open") }
                            IconButton({ runtime.deleteFromLibrary(row.id) }) { Icon(TokenResolver.icon("delete"), "Remove") }
                        }
                        if (open) Column(Modifier.padding(horizontal = Spacing.base).padding(bottom = Spacing.base), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Widget style:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                WidgetStyle.entries.forEach { st ->
                                    FilterChip(
                                        selected = activeStyle == st,
                                        onClick = {
                                            WeaveWidgets.setStyle(context, row.id, st)
                                        },
                                        label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                                    )
                                }
                            }
                            val key = WeaveRuntime.LIBRARY + row.id
                            WeaveBlock(runtime.controller(key, null, 0), MarkdownExtensionBlock(0, "weave", "weave", row.source, true))
                        }
                    }
                }
            }
        }
    }
}
