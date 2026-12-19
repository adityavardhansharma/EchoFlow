@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package com.echoflow.ui.screens.bots

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.echoflow.bots.Bot
import com.echoflow.bots.BotTemplates
import com.echoflow.bots.computer.ComputerState
import com.echoflow.data.DefaultChatModels
import com.echoflow.ui.SettingsViewModel
import com.echoflow.ui.theme.Spacing
import java.util.UUID

/** Where the Bots overlay is. Plain values, so the open page survives recreation. */
sealed interface BotRoute {
    data object Home : BotRoute
    data object Computer : BotRoute
    data class Chat(val chatId: String) : BotRoute
}

/**
 * Bots: teammates with their own job, memory and screen on a shared cloud computer. This is the
 * overlay the drawer opens, hosting the hub and the computer page.
 */
@Composable
fun BotsScreen(
    settingsViewModel: SettingsViewModel,
    route: BotRoute,
    onRouteChange: (BotRoute?) -> Unit,
    onManageModels: () -> Unit,
) {
    val application = LocalContext.current.applicationContext as Application
    val vm: BotsViewModel = viewModel(key = "bots", factory = androidx.lifecycle.viewmodel.viewModelFactory {
        addInitializer(BotsViewModel::class) { BotsViewModel(application) }
    })
    val models = rememberBotModels(settingsViewModel)
    val selectedModel by settingsViewModel.selectedModel.collectAsState()
    var editingFromChat by remember { mutableStateOf<Bot?>(null) }
    editingFromChat?.let { bot ->
        BotEditorSheet(
            initial = bot, defaultModel = selectedModel,
            models = models.cloud, localModels = models.local, onManageModels = onManageModels,
            onSave = { vm.save(it); editingFromChat = null },
            onDelete = { vm.delete(it.id); editingFromChat = null; onRouteChange(BotRoute.Home) },
            onDismiss = { editingFromChat = null },
        )
    }

    val back = {
        when (route) {
            BotRoute.Home -> onRouteChange(null)
            else -> onRouteChange(BotRoute.Home)
        }
    }
    BackHandler { back() }

    AnimatedContent(
        targetState = route,
        transitionSpec = {
            val forward = targetState != BotRoute.Home
            (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
        },
        label = "bots-route",
    ) { current ->
        when (current) {
            BotRoute.Home -> BotsHome(
                vm = vm, settingsViewModel = settingsViewModel, models = models, defaultModel = selectedModel,
                onBack = back, onManageModels = onManageModels,
                onOpenComputer = { onRouteChange(BotRoute.Computer) },
                onOpenChat = { onRouteChange(BotRoute.Chat(it)) },
            )
            BotRoute.Computer -> ComputerScreen(vm = vm, onBack = back)
            is BotRoute.Chat -> BotChatScreen(chatId = current.chatId, onBack = back, onEditBot = { editingFromChat = it })
        }
    }
}

/** Cloud and on-device models in the picker's (id, label) form, the same lists chat offers. */
data class BotModelLists(val cloud: List<Pair<String, String>>, val local: List<Pair<String, String>>)

@Composable
internal fun rememberBotModels(settingsViewModel: SettingsViewModel): BotModelLists {
    val customModels by settingsViewModel.customModels.collectAsState()
    val customProviderModels by settingsViewModel.customProviderModels.collectAsState()
    val localModels by settingsViewModel.localModels.collectAsState()
    val localEnabled by settingsViewModel.localModelsEnabled.collectAsState()
    return remember(customModels, customProviderModels, localModels, localEnabled) {
        BotModelLists(
            cloud = (DefaultChatModels.BUILT_IN + customModels.map { it.id to it.name } +
                customProviderModels.filterNot { it.isLocalLike }.map { it.id to "${it.group}: ${it.name}" })
                .distinctBy { it.first },
            local = ((if (localEnabled) localModels.map { it.id to it.name } else emptyList()) +
                customProviderModels.filter { it.isLocalLike }.map { it.id to "${it.group}: ${it.name}" })
                .distinctBy { it.first },
        )
    }
}

@Composable
private fun BotsHome(
    vm: BotsViewModel,
    settingsViewModel: SettingsViewModel,
    models: BotModelLists,
    defaultModel: String,
    onBack: () -> Unit,
    onManageModels: () -> Unit,
    onOpenComputer: () -> Unit,
    onOpenChat: (String) -> Unit,
) {
    val bots by vm.bots.collectAsState()
    val chats by vm.chats.collectAsState()
    val working by vm.working.collectAsState()
    val takeovers by vm.takeovers.collectAsState()
    val computer by vm.computerState.collectAsState()
    val notice by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    // Saveable, so rotating the phone reopens the editor (its fields keep their own saved drafts).
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val editing = editingId?.let { id -> bots?.firstOrNull { it.id == id } }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var grouping by rememberSaveable { mutableStateOf(false) }
    var deletingGroup by remember { mutableStateOf<com.echoflow.bots.BotChat?>(null) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    LaunchedEffect(notice) { notice?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }

    if (creating || editing != null) key(editingId) {
        BotEditorSheet(
            initial = editing, defaultModel = defaultModel,
            models = models.cloud, localModels = models.local, onManageModels = onManageModels,
            onSave = { bot ->
                if (creating) vm.createAndOpen(bot, onOpenChat) else vm.save(bot)
                creating = false; editingId = null
            },
            onDelete = { bot -> vm.delete(bot.id); editingId = null },
            onDismiss = { creating = false; editingId = null },
        )
    }

    if (grouping) BotGroupSheet(
        bots = bots.orEmpty(),
        onCreate = { title, ids -> grouping = false; vm.createGroup(title, ids, onOpenChat) },
        onDismiss = { grouping = false },
    )
    deletingGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("Delete “${group.title}”?") },
            text = { Text("The conversation is deleted. The bots stay, with their own chats and memory.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteChat(group.id); deletingGroup = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deletingGroup = null }) { Text("Cancel") } },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Bots") },
                subtitle = { Text(homeSubtitle(bots, computer)) },
                navigationIcon = { FilledTonalIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        floatingActionButton = {
            if (!bots.isNullOrEmpty()) ExtendedFloatingActionButton(
                onClick = { creating = true },
                expanded = fabExpanded,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New bot") },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("bots_new"),
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = Spacing.base, end = Spacing.base, top = Spacing.s, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            item(key = "web") {
                WebCard(vm, settingsViewModel, Modifier.animateItem())
            }
            item(key = "computer") {
                ComputerCard(computer, vm, onOpenComputer, Modifier.padding(bottom = Spacing.base).animateItem())
            }
            val list = bots
            if (list != null && list.isEmpty()) {
                item(key = "first") {
                    FirstBots(onTemplate = { template ->
                        vm.createAndOpen(Bot(
                            id = UUID.randomUUID().toString(), name = template.name, job = template.job,
                            shape = template.shape.name, tone = template.tone.name, modelId = defaultModel,
                            useComputer = template.useComputer, useBrowser = template.useBrowser, approval = template.approval.name,
                        ), onOpenChat)
                    }, onBlank = { creating = true })
                }
            }
            val groups = chats.filter { it.isGroup }
            if (groups.isNotEmpty() || (list?.size ?: 0) >= 2) {
                item(key = "groups-label") { SectionLabel("Groups") }
                items(groups, key = { "group-${it.id}" }) { group ->
                    val members = group.botIds.mapNotNull { id -> list?.firstOrNull { it.id == id } }
                    GroupRow(
                        chat = group, members = members,
                        working = working.values.any { it == group.id },
                        onOpen = { onOpenChat(group.id) },
                        onLongPress = { deletingGroup = group },
                        modifier = Modifier.animateItem(),
                    )
                }
                if ((list?.size ?: 0) >= 2) item(key = "new-group") {
                    NewGroupRow(onClick = { grouping = true }, modifier = Modifier.padding(bottom = Spacing.base).animateItem())
                }
            }
            if (!list.isNullOrEmpty()) {
                item(key = "bots-label") { SectionLabel("Your bots") }
                items(list, key = { it.id }) { bot ->
                    val direct = chats.firstOrNull { !it.isGroup && it.botIds == listOf(bot.id) }
                    val busy = working.containsKey(bot.id)
                    BotRow(
                        bot = bot,
                        onOpen = { vm.openDirect(bot, onOpenChat) },
                        onLongPress = { menuFor = bot.id },
                        subtitle = when {
                            takeovers[bot.id] != null -> "Needs you"
                            busy -> "Working…"
                            direct != null && direct.preview.isNotBlank() -> direct.preview
                            else -> null
                        },
                        working = busy,
                        attention = takeovers.containsKey(bot.id) || direct?.unread == true,
                        menu = {
                            DropdownMenu(expanded = menuFor == bot.id, onDismissRequest = { menuFor = null }) {
                                DropdownMenuItem(
                                    text = { Text("Edit bot") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                    onClick = { menuFor = null; editingId = bot.id },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (bot.pinned) "Unpin" else "Pin to top") },
                                    leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                                    onClick = { menuFor = null; vm.togglePin(bot) },
                                )
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

private fun homeSubtitle(bots: List<Bot>?, computer: ComputerState): String {
    val count = bots?.size ?: return ""
    val machine = when (computer) {
        ComputerState.Ready -> "computer running"
        is ComputerState.Paused -> "computer paused"
        is ComputerState.Working -> "computer starting"
        ComputerState.NotConnected -> "no computer yet"
        else -> ""
    }
    val who = if (count == 0) "Teammates that use a computer for you" else "$count bot${if (count == 1) "" else "s"}"
    return if (count == 0 || machine.isBlank()) who else "$who · $machine"
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.xs, top = Spacing.s, bottom = Spacing.xs),
    )
}

@Composable
private fun ComputerCard(state: ComputerState, vm: BotsViewModel, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val (title, subtitle) = when (state) {
        ComputerState.NotConnected -> "Add a computer" to "For downloads, files and code. Bots already browse the web without one."
        ComputerState.Unknown -> "Computer" to "Checking…"
        ComputerState.Ready -> "Computer running" to "Pauses itself when your bots are idle"
        is ComputerState.Paused -> "Computer paused" to "Wakes up when a bot needs it"
        is ComputerState.Working -> "Computer" to state.label
        is ComputerState.Failed -> "Computer needs attention" to state.message
    }
    val container = when (state) {
        ComputerState.NotConnected -> cs.primaryContainer
        is ComputerState.Failed -> cs.errorContainer
        else -> cs.surfaceContainerHigh
    }
    val content = when (state) {
        ComputerState.NotConnected -> cs.onPrimaryContainer
        is ComputerState.Failed -> cs.onErrorContainer
        else -> cs.onSurface
    }
    Surface(onClick = onOpen, shape = RoundedCornerShape(28.dp), color = container, modifier = modifier.fillMaxWidth().testTag("bots_computer_card")) {
        Row(Modifier.padding(Spacing.base), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(cs.surface.copy(alpha = 0.35f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                if (state is ComputerState.Working || state is ComputerState.Unknown) LoadingIndicator(Modifier.size(36.dp), color = content)
                else Icon(Icons.Outlined.Computer, null, tint = content)
            }
            Spacer(Modifier.width(Spacing.base))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = content, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(Spacing.s))
            when (state) {
                ComputerState.Ready -> FilledTonalButton(onClick = vm::pause) { Text("Pause") }
                is ComputerState.Paused -> FilledTonalButton(onClick = vm::resume) { Text("Start") }
                else -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = content)
            }
        }
    }
}

@Composable
internal fun BotRow(
    bot: Bot,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    working: Boolean = false,
    attention: Boolean = false,
    longPressLabel: String = "More options",
    menu: @Composable () -> Unit = {},
) = Box(modifier) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress, onLongClickLabel = longPressLabel)
            .padding(horizontal = Spacing.s, vertical = Spacing.m)
            .testTag("bot_row_${bot.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotAvatar(bot, size = 48.dp, working = working, attention = attention)
        Spacer(Modifier.width(Spacing.base))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(bot.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (bot.pinned) {
                    Spacer(Modifier.width(Spacing.xs))
                    Icon(Icons.Default.PushPin, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                subtitle ?: bot.job.lineSequence().firstOrNull().orEmpty().ifBlank { "No job yet" },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    menu()
}

@Composable
private fun FirstBots(onTemplate: (com.echoflow.bots.BotTemplate) -> Unit, onBlank: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = Spacing.base), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Text("Meet your first bot", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "A bot is a teammate with a job. It remembers what matters, uses its own screen on your computer, " +
                "and works with other bots in group chats. Pick one to start; you can change everything later.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BotTemplates.all.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                pair.forEach { template ->
                    Surface(
                        onClick = { onTemplate(template) },
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f).testTag("first_bot_${template.name}"),
                    ) {
                        Column(Modifier.padding(Spacing.base)) {
                            BotAvatar(template.name, template.shape.name, template.tone.name, size = 40.dp)
                            Spacer(Modifier.height(Spacing.m))
                            Text(template.name, style = MaterialTheme.typography.titleMedium)
                            Text(template.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        OutlinedButton(onClick = onBlank, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(Spacing.s)); Text("Start from scratch")
        }
    }
}

/**
 * Reading and browsing work out of the box on Firecrawl's free allowance; this card says so and
 * takes a key (the same one as Settings → Web search) when the person wants more.
 */
@Composable
private fun WebCard(vm: BotsViewModel, settingsViewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val firecrawlKey by settingsViewModel.firecrawlApiKey.collectAsState()
    val hasKey = firecrawlKey.isNotBlank()
    var adding by remember { mutableStateOf(false) }
    if (adding) FirecrawlKeyDialog(
        vm = vm,
        onSaveKey = { settingsViewModel.saveSearchApiKey("firecrawl", it) },
        onDismiss = { adding = false; vm.resetKeyCheck() },
    )
    Surface(shape = RoundedCornerShape(28.dp), color = cs.surfaceContainerHigh, modifier = modifier.fillMaxWidth().testTag("bots_web_card")) {
        Row(Modifier.padding(Spacing.base), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(cs.secondaryContainer, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.TravelExplore, null, tint = cs.onSecondaryContainer)
            }
            Spacer(Modifier.width(Spacing.base))
            Column(Modifier.weight(1f)) {
                Text("Web and browser", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (hasKey) "Your Firecrawl key is set. Bots read and browse at full speed."
                    else "Bots read pages and browse on Firecrawl's free allowance. Add a key for more.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Spacing.s))
            if (hasKey) TextButton(onClick = { adding = true }) { Text("Change") }
            else FilledTonalButton(onClick = { adding = true }, modifier = Modifier.testTag("bots_add_firecrawl")) { Text("Add key") }
        }
    }
}

@Composable
private fun FirecrawlKeyDialog(vm: BotsViewModel, onSaveKey: (String) -> Unit, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val check by vm.keyCheck.collectAsState()
    // Plain remember: a saveable key would be written into the Activity's saved state unencrypted.
    var key by remember { mutableStateOf("") }
    LaunchedEffect(check) { if (check is BotsViewModel.KeyCheck.Saved) onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.TravelExplore, null) },
        title = { Text("Firecrawl key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(
                    "Firecrawl runs your bots' page reading and cloud browser. The free plan includes 1,000 credits a month; " +
                        "browsing uses about 2 a minute. The key is also used for Web search in Settings.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = key, onValueChange = { key = it.trim() },
                    label = { Text("API key") }, placeholder = { Text("fc-…") }, singleLine = true,
                    isError = check is BotsViewModel.KeyCheck.Rejected,
                    supportingText = (check as? BotsViewModel.KeyCheck.Rejected)?.let { { Text(it.message) } },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("bots_firecrawl_key"),
                )
                TextButton(onClick = {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.firecrawl.dev/app/api-keys"))) }
                }) { Text("Get a free key at firecrawl.dev") }
            }
        },
        confirmButton = {
            Button(onClick = { vm.saveFirecrawlKey(key, onSaveKey) }, enabled = key.length >= 10 && check !is BotsViewModel.KeyCheck.Checking) {
                if (check is BotsViewModel.KeyCheck.Checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
