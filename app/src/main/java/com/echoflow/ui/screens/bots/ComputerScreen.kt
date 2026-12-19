@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.echoflow.ui.screens.bots

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.echoflow.bots.computer.ComputerSetup
import com.echoflow.bots.computer.ComputerState
import com.echoflow.bots.computer.NirvanaApi
import com.echoflow.ui.screens.settings.ConnectedToggleRow
import com.echoflow.ui.theme.Spacing
import java.util.Locale

/**
 * The bot computer: connect a Nirvana key, watch it set itself up, and keep an eye on what it
 * costs. Everything a person needs to trust a cloud machine running on their own bill.
 */
@Composable
internal fun ComputerScreen(vm: BotsViewModel, onBack: () -> Unit) {
    val state by vm.computerState.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshComputer() }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        icon = { Icon(Icons.Default.DeleteOutline, null) },
        title = { Text("Delete your computer?") },
        text = { Text("Nirvana deletes the machine and its disk, including browser logins and files your bots saved. Your bots and their chats stay. You can set up a new computer any time.") },
        confirmButton = {
            TextButton(onClick = { confirmDelete = false; vm.disconnect(deleteComputer = true) }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )

    if (confirmDisconnect) AlertDialog(
        onDismissRequest = { confirmDisconnect = false },
        icon = { Icon(Icons.Default.Key, null) },
        title = { Text("Disconnect your key?") },
        text = {
            Text("EchoFlow pauses the computer and forgets your key, so it stops managing the machine. " +
                "It stays in your Nirvana account, where its disk still costs about $0.005 an hour until you delete it there. " +
                "Connect the same key again to pick it back up.")
        },
        confirmButton = { TextButton(onClick = { confirmDisconnect = false; vm.disconnect(deleteComputer = false) }) { Text("Pause and disconnect") } },
        dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Cancel") } },
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Computer") },
                navigationIcon = { FilledTonalIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.base).padding(bottom = Spacing.huge),
        ) {
            AnimatedContent(
                targetState = state.pageKey(vm.computer.store.isConnected),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "computer-page",
            ) { key ->
                when (key) {
                    "connect" -> ConnectComputer(error = (state as? ComputerState.Failed)?.message, onConnect = vm::connect)
                    "working" -> SetupProgress(state as? ComputerState.Working ?: ComputerState.Working("…"))
                    else -> ComputerStatus(
                        state = state, vm = vm,
                        onDelete = { confirmDelete = true },
                        onDisconnect = { confirmDisconnect = true },
                    )
                }
            }
        }
    }
}

private fun ComputerState.pageKey(connected: Boolean) = when (this) {
    ComputerState.NotConnected -> "connect"
    // A rejected key was never saved: show the form again (with the reason) rather than a retry
    // button that has nothing to retry.
    is ComputerState.Failed -> if (connected) "status" else "connect"
    is ComputerState.Working -> if (pausing) "status" else "working"
    else -> "status"
}

@Composable
private fun ConnectComputer(error: String?, onConnect: (String, String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // Plain remember: a saveable key would be written into the Activity's saved state unencrypted.
    var key by remember { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(NirvanaApi.REGIONS.first()) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.base)) {
        ComputerHero(Icons.Outlined.Computer, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        Text("Give your bots a computer", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Bots use a Linux desktop in the cloud, with a real Chrome browser and a terminal, to get things done " +
                "for you. It runs on your own Nirvana Labs account, so Nirvana bills you directly and nothing goes " +
                "through EchoFlow's servers.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FactRow(Icons.Outlined.Savings, "About $0.09 an hour while bots work, about $0.005 an hour while paused. EchoFlow pauses it when your bots are idle.")
        FactRow(Icons.Outlined.Lock, "Your key stays on this phone, encrypted. Give it access to one project, with Agent Sandbox and VPC permissions.")

        OutlinedTextField(
            value = key, onValueChange = { key = it.trim() },
            label = { Text("Nirvana API key") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            leadingIcon = { Icon(Icons.Default.Key, null) },
            trailingIcon = {
                IconButton(onClick = { clipboard.getText()?.text?.trim()?.let { key = it } }) { Icon(Icons.Default.ContentPaste, "Paste") }
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("computer_key_field"),
        )
        Text("Region", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ConnectedToggleRow(
            options = listOf(NirvanaApi.REGIONS[0] to "US West", NirvanaApi.REGIONS[1] to "US East"),
            selected = region, onSelect = { region = it },
        )
        Button(
            onClick = { onConnect(key, region) },
            enabled = key.length >= 20,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("computer_connect"),
            shape = RoundedCornerShape(20.dp),
        ) { Text("Set up computer") }
        TextButton(
            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KEY_HELP_URL))) } },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("How to create a Nirvana key")
            Spacer(Modifier.width(Spacing.xs))
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SetupProgress(state: ComputerState.Working) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.base)) {
        Box(Modifier.fillMaxWidth().padding(top = Spacing.xl), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.size(96.dp))
        }
        Text(state.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(
            "First-time setup takes two or three minutes. You can leave this page: it keeps going, and your bots can start chatting meanwhile.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(Spacing.base), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                ComputerSetup.STEPS.dropLast(1).forEachIndexed { index, label ->
                    val done = index < state.step
                    val current = index == state.step
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(28.dp).background(
                                when {
                                    done -> MaterialTheme.colorScheme.primary
                                    current -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                CircleShape,
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                done -> Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                                current -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                else -> Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.width(Spacing.m))
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (done || current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComputerStatus(state: ComputerState, vm: BotsViewModel, onDelete: () -> Unit, onDisconnect: () -> Unit) {
    val store = vm.computer.store
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.base)) {
        val (title, body, container, content) = when (state) {
            ComputerState.Ready -> Quad("Running", "Ready for your bots.", cs.primaryContainer, cs.onPrimaryContainer)
            is ComputerState.Paused -> Quad(
                "Paused", if (state.poweredOff) "Powered off. It boots when a bot needs it — about a minute." else "It wakes in seconds when a bot needs it.",
                cs.secondaryContainer, cs.onSecondaryContainer,
            )
            is ComputerState.Working -> Quad(state.label, "One moment…", cs.surfaceContainerHigh, cs.onSurface)
            is ComputerState.Failed -> Quad("Needs attention", state.message, cs.errorContainer, cs.onErrorContainer)
            else -> Quad("Checking…", "Reading your computer's state from Nirvana.", cs.surfaceContainerHigh, cs.onSurface)
        }
        ComputerHero(
            if (state is ComputerState.Failed) Icons.Default.ErrorOutline else Icons.Outlined.Computer,
            container, content, working = state is ComputerState.Working || state is ComputerState.Unknown,
        )
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            when (state) {
                ComputerState.Ready -> FilledTonalButton(onClick = vm::pause, modifier = Modifier.testTag("computer_pause")) {
                    Icon(Icons.Default.Pause, null); Spacer(Modifier.width(Spacing.s)); Text("Pause now")
                }
                is ComputerState.Paused -> Button(onClick = vm::resume, modifier = Modifier.testTag("computer_resume")) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(Spacing.s)); Text("Start")
                }
                is ComputerState.Failed -> Button(onClick = vm::resume) {
                    Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(Spacing.s)); Text("Try again")
                }
                else -> {}
            }
        }

        if (store.runningPerHour > 0f) {
            Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(Spacing.base), horizontalArrangement = Arrangement.SpaceEvenly) {
                    CostColumn("While working", money(store.runningPerHour))
                    CostColumn("While paused", money(store.pausedPerHour))
                    CostColumn("Full month on", money(store.runningPerHour * 730), small = true)
                }
            }
        }

        Text("Pause when idle", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = Spacing.s))
        Text("After this long without bot activity, the computer pauses so it only bills for its disk.",
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        var autoPause by remember { mutableIntStateOf(store.autoPauseMinutes) }
        ConnectedToggleRow(
            options = listOf("5" to "5m", "15" to "15m", "60" to "1h", "0" to "Never"),
            selected = autoPause.toString(),
            onSelect = { autoPause = it.toInt(); vm.setAutoPause(autoPause) },
        )

        HorizontalDivider(Modifier.padding(vertical = Spacing.s), color = cs.outlineVariant)
        Text("Machine", style = MaterialTheme.typography.titleMedium)
        Text(
            "Ubuntu 24.04 · 2 vCPU · 4 GB · 30 GB disk · ${if (store.region == NirvanaApi.REGIONS[1]) "US East" else "US West"}",
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = onDelete,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
            modifier = Modifier.padding(top = Spacing.s),
        ) {
            Icon(Icons.Default.DeleteOutline, null); Spacer(Modifier.width(Spacing.s)); Text("Delete computer")
        }
        TextButton(onClick = onDisconnect) { Text("Disconnect key, keep the computer") }
    }
}

private data class Quad(val title: String, val body: String, val container: androidx.compose.ui.graphics.Color, val content: androidx.compose.ui.graphics.Color)

@Composable
private fun CostColumn(label: String, value: String, small: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = if (small) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun money(value: Float): String = when {
    value >= 10f -> String.format(Locale.US, "$%.0f", value)
    value >= 0.1f -> String.format(Locale.US, "$%.2f", value)
    else -> String.format(Locale.US, "$%.4f", value)
} + if (value < 10f) "/h" else ""

@Composable
private fun ComputerHero(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    working: Boolean = false,
) {
    Box(
        Modifier.padding(top = Spacing.l).size(88.dp).background(container, RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (working) LoadingIndicator(Modifier.size(56.dp), color = content)
        else Icon(icon, null, Modifier.size(44.dp), tint = content)
    }
}

@Composable
private fun FactRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(Spacing.m))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val KEY_HELP_URL = "https://docs.nirvanalabs.io/authentication/"
