package com.echoflow.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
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
        // each tap is its own request object, so a second tap for the same block opens it again
        var opening by remember { mutableStateOf<WeaveWidgets.OpenRequest?>(null) }
        LaunchedEffect(request) {
            val r = request ?: return@LaunchedEffect
            if (r.libraryId.isNotEmpty()) opening = r
            WeaveWidgets.openRequest.value = null
        }
        // pinning a block whose queries use tools asks first whether its widget may run them (05 §16.3)
        var askPin by remember { mutableStateOf<Pair<WeaveLibraryRow, Set<String>>?>(null) }
        val pin: (WeaveLibraryRow) -> Unit = { row ->
            scope.launch {
                val tools = withContext(Dispatchers.Default) { WeaveWidgets.queryTools(row) }
                if (tools.isEmpty()) WeaveWidgets.requestPin(context, row.id) else askPin = row to tools
            }
        }
        askPin?.let { (row, tools) ->
            AlertDialog(
                onDismissRequest = { askPin = null },
                title = { Text("Keep it up to date?") },
                text = {
                    Text(
                        "This widget can refresh itself about every 15 minutes: " +
                            tools.sorted().joinToString(" and ") { if (it == "web.search") "search the web" else "read the web pages it links to" } +
                            ". It only does this while the widget is on your home screen.",
                    )
                },
                confirmButton = {
                    TextButton({ WeaveWidgets.setConsent(context, row.id, tools); WeaveWidgets.requestPin(context, row.id); askPin = null }) { Text("Allow") }
                },
                dismissButton = {
                    TextButton({ WeaveWidgets.setConsent(context, row.id, emptySet()); WeaveWidgets.requestPin(context, row.id); askPin = null }) { Text("Don't refresh") }
                },
            )
        }
        SettingsPageScaffold(title = "Made for you", subtitle = "Blocks you kept from chats", onBack = onBack) {
            if (rows.isEmpty()) {
                Text("Keep a block from its ⋯ menu to find it here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                rows.forEach { row ->
                    var open by remember(row.id) { mutableStateOf(false) }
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
                        if (open) Column(Modifier.padding(horizontal = Spacing.base).padding(bottom = Spacing.base)) {
                            val key = WeaveRuntime.LIBRARY + row.id
                            WeaveBlock(runtime.controller(key, null, 0), MarkdownExtensionBlock(0, "weave", "weave", row.source, true))
                        }
                    }
                }
            }
        }
    }
}
