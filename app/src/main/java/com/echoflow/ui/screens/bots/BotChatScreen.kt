@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.echoflow.ui.screens.bots

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.echoflow.bots.Bot
import com.echoflow.bots.BotApprovalRequest
import com.echoflow.bots.BotMessage
import com.echoflow.bots.BotStep
import com.echoflow.bots.agent.ApprovalDecision
import com.echoflow.ui.components.RichMarkdown
import com.echoflow.ui.theme.Spacing
import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/**
 * A conversation with a bot, or a group of them. The transcript shows the
 * work — every click, command and search as a compact step — and the bot's screen docks above
 * the conversation while it uses the computer, one tap from full screen and take-over.
 */
@Composable
internal fun BotChatScreen(
    chatId: String,
    onBack: () -> Unit,
    onEditBot: (Bot) -> Unit,
) {
    val application = LocalContext.current.applicationContext as Application
    val vm: BotChatViewModel = viewModel(key = "bot-chat-$chatId", factory = androidx.lifecycle.viewmodel.viewModelFactory {
        addInitializer(BotChatViewModel::class) { BotChatViewModel(application, chatId) }
    })
    val chat by vm.chat.collectAsState()
    val messages by vm.messages.collectAsState()
    val members by vm.members.collectAsState()
    val working by vm.working.collectAsState()
    val busyChats by vm.busyChats.collectAsState()
    val takeovers by vm.takeovers.collectAsState()
    val liveBrowser by vm.browser.collectAsState()
    val browserInFlight by vm.browserInFlight.collectAsState()
    val browserAsks by vm.browserAsks.collectAsState()
    var browserOpen by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    var screenResumed by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { screenResumed = true; vm.onVisible(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { screenResumed = false; vm.onVisible(false) }
    // Leaving for the hub keeps the activity resumed, so visibility must also end with the screen.
    DisposableEffect(vm) { onDispose { vm.onVisible(false) } }

    val workingBot = members.firstOrNull { working[it.id] == chatId }
    val busy = chatId in busyChats || workingBot != null
    val activeBot = workingBot ?: members.firstOrNull()
    var screenBotId by rememberSaveable { mutableStateOf<String?>(null) }
    val screenBot = members.firstOrNull { it.id == screenBotId } ?: activeBot
    var screenOpen by rememberSaveable { mutableStateOf(false) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var input by rememberSaveable(chatId) { mutableStateOf("") }
    var viewing by remember { mutableStateOf<String?>(null) }

    // The screen docks itself while a computer bot works, and on a take-over request.
    val usesScreen = members.any { it.useComputer }
    LaunchedEffect(workingBot?.id) { if (workingBot?.useComputer == true) screenOpen = true }
    val askingBot = members.firstOrNull { working[it.id] == chatId && takeovers[it.id] != null }
    LaunchedEffect(askingBot?.id, askingBot?.id in browserAsks) {
        if (askingBot == null) return@LaunchedEffect
        if (askingBot.id in browserAsks) browserOpen = true else { screenBotId = askingBot.id; fullScreen = true }
    }
    // The bot driving the browser: whoever asked for help with it in this chat, else whoever is working here.
    val browserBot = askingBot?.takeIf { it.id in browserAsks } ?: workingBot
    // Opening the browser leaves the message box, so the keyboard doesn't pop back up on return.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(browserOpen) { if (browserOpen) focusManager.clearFocus() }
    val viewingBrowser = browserOpen && liveBrowser != null && screenResumed
    DisposableEffect(viewingBrowser) {
        if (viewingBrowser) vm.onBrowserViewing(true)
        onDispose { if (viewingBrowser) vm.onBrowserViewing(false) }
    }
    BrowserLiveHost(
        live = liveBrowser, open = browserOpen,
        botId = browserBot?.id, botName = browserBot?.name, busy = busy,
        botActing = browserInFlight,
        controlling = browserBot != null && takeovers.containsKey(browserBot.id),
        reason = browserBot?.let { b -> takeovers[b.id]?.takeIf { b.id in browserAsks } },
        onTakeOver = vm::takeOver, onHandBack = vm::handBack,
        onCloseBrowser = { vm.closeBrowser() },
        onDismiss = { browserOpen = false },
    )

    if (fullScreen && screenBot != null) {
        val controlling = takeovers.containsKey(screenBot.id)
        LiveScreenDialog(
            botName = screenBot.name, display = screenBot.display, controlling = controlling,
            reason = takeovers[screenBot.id],
            onTakeOver = { vm.takeOver(screenBot.id) },
            onHandBack = { vm.handBack(screenBot.id); fullScreen = false },
            onDismiss = { fullScreen = false },
        )
    }
    viewing?.let { path -> ScreenshotDialog(path) { viewing = null } }

    val isGroup = chat?.isGroup == true
    val title = if (isGroup) chat?.title.orEmpty() else members.firstOrNull()?.name.orEmpty()
    val subtitle = when {
        askingBot != null -> "${askingBot.name} needs you"
        workingBot != null -> "${workingBot.name} is working…"
        busy -> "Waiting for ${activeBot?.name ?: "bot"}…"
        isGroup -> members.joinToString { it.name }
        else -> members.firstOrNull()?.let { botTools(it) }.orEmpty()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isGroup) GroupAvatars(members) else members.firstOrNull()?.let { BotAvatar(it, size = 36.dp, working = busy) }
                        Spacer(Modifier.width(Spacing.m))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (askingBot != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (usesScreen) IconToggleButton(checked = screenOpen, onCheckedChange = { screenOpen = it }, modifier = Modifier.testTag("bot_screen_toggle")) {
                        Icon(Icons.Outlined.Computer, if (screenOpen) "Hide screen" else "Show screen")
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            members.forEach { bot ->
                                DropdownMenuItem(
                                    text = { Text(if (isGroup) "Edit ${bot.name}" else "Edit bot") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                    onClick = { menu = false; onEditBot(bot) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Clear conversation") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteSweep, null) },
                                onClick = { menu = false; vm.clear() },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )

            AnimatedVisibility(screenOpen && screenBot != null && screenBot.useComputer, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                screenBot?.let { bot ->
                    ScreenDock(
                        bot = bot, members = members.filter { it.useComputer },
                        controlling = takeovers.containsKey(bot.id),
                        onPick = { screenBotId = it },
                        onExpand = { fullScreen = true },
                        onTakeOver = { vm.takeOver(bot.id); fullScreen = true },
                    )
                }
            }

            AnimatedVisibility(liveBrowser != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                liveBrowser?.let { live ->
                    BrowserBar(
                        live = live, driving = busy && browserBot?.useBrowser == true,
                        waiting = browserBot != null && browserBot.id in browserAsks,
                        onWatch = { browserOpen = true }, onClose = { vm.closeBrowser() },
                    )
                }
            }

            val listState = rememberLazyListState()
            val last = messages.lastOrNull()
            // Follow a streaming reply only while the person is already at the bottom; reading
            // further up isn't undone. Their own new message always scrolls into view.
            val atBottom by remember {
                derivedStateOf {
                    val info = listState.layoutInfo
                    (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 2
                }
            }
            // Opening a chat starts at its latest message.
            var opened by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(messages.isNotEmpty()) {
                if (messages.isNotEmpty() && !opened) { listState.scrollToItem(messages.size - 1); opened = true }
            }
            // Back from the browser, show what the bot did meanwhile.
            LaunchedEffect(browserOpen) {
                if (!browserOpen && opened && messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
            }
            LaunchedEffect(messages.size, last?.text?.length, last?.stepsJson?.length) {
                if (messages.isNotEmpty() && (atBottom || last?.role == "user")) listState.animateScrollToItem(messages.size - 1)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty()) {
                    EmptyBotChat(members, isGroup, onSuggestion = { input = it })
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = Spacing.base, vertical = Spacing.base),
                        verticalArrangement = Arrangement.spacedBy(Spacing.l),
                    ) {
                        items(messages, key = { it.id }) { message ->
                            val bot = members.firstOrNull { it.id == message.botId }
                            when (message.role) {
                                "user" -> UserLine(message.text)
                                "event" -> EventLine(message.text, handOff = message.botId != null)
                                else -> {
                                    val waitingInBrowser = bot != null && working[bot.id] == chatId && bot.id in browserAsks
                                    BotReply(
                                        message = message, bot = bot, showName = isGroup,
                                        waitingInBrowser = waitingInBrowser,
                                        onCopy = { clipboard.setText(AnnotatedString(it)) },
                                        onDecide = { decision -> vm.decide(message.id, decision) },
                                        onOpenScreen = {
                                            if (waitingInBrowser) browserOpen = true
                                            else { bot?.let { screenBotId = it.id }; fullScreen = true }
                                        },
                                        onViewShot = { viewing = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isGroup) MentionSuggestions(input, members, onPick = { input = it })
            Composer(
                text = input, onText = { input = it },
                placeholder = if (isGroup) "Message the group · @name to ask one bot" else "Ask ${members.firstOrNull()?.name ?: "your bot"} to do something…",
                busy = busy,
                onSend = { if (vm.send(input)) input = "" },
                onStop = vm::stop,
            )
        }
    }
}

@Composable
internal fun GroupAvatars(members: List<Bot>) {
    Box(Modifier.width(36.dp + 14.dp * (members.size.coerceAtMost(3) - 1)).height(36.dp)) {
        members.take(3).forEachIndexed { i, bot ->
            BotAvatar(bot, size = 32.dp, modifier = Modifier.offset(x = 14.dp * i, y = if (i % 2 == 0) 2.dp else 0.dp))
        }
    }
}

@Composable
private fun ScreenDock(
    bot: Bot,
    members: List<Bot>,
    controlling: Boolean,
    onPick: (String) -> Unit,
    onExpand: () -> Unit,
    onTakeOver: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.base).padding(bottom = Spacing.s)) {
        Box {
            LiveScreen(bot.display, Modifier.fillMaxWidth().clickable(onClick = onExpand))
            Row(Modifier.align(Alignment.BottomEnd).padding(Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                SmallFloatingActionButton(onClick = onTakeOver, containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Icon(Icons.Default.PanTool, if (controlling) "You're in control" else "Take over")
                }
                SmallFloatingActionButton(onClick = onExpand, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Icon(Icons.Default.Fullscreen, "Full screen")
                }
            }
        }
        if (members.size > 1) {
            Row(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                members.forEach { member ->
                    FilterChip(
                        selected = member.id == bot.id, onClick = { onPick(member.id) },
                        label = { Text(member.name) },
                        leadingIcon = { BotAvatar(member, size = 18.dp) },
                    )
                }
            }
        }
    }
}

/** A hand-off between bots, or a note from the app, centred between the replies. */
@Composable
private fun EventLine(text: String, handOff: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.l), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (handOff) Icons.AutoMirrored.Filled.CallSplit else Icons.Outlined.Info, null,
            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** While the person types "@…" in a group, the matching bots (and @everyone) one tap away. */
@Composable
private fun MentionSuggestions(text: String, members: List<Bot>, onPick: (String) -> Unit) {
    val partial = Regex("(^|\\s)@([\\p{L}\\p{N}_]*)$").find(text)?.groupValues?.get(2) ?: return
    val options = (members.map { it.name to it } + ("everyone" to null))
        .filter { (name, _) -> name.startsWith(partial, ignoreCase = true) }
    if (options.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = Spacing.base),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        options.forEach { (name, bot) ->
            SuggestionChip(
                onClick = { onPick(text.dropLast(partial.length) + name + " ") },
                label = { Text("@$name") },
                icon = bot?.let { { BotAvatar(it, size = 18.dp) } },
            )
        }
    }
}

@Composable
private fun UserLine(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = Spacing.base, vertical = Spacing.m))
        }
    }
}

@Composable
private fun BotReply(
    message: BotMessage,
    bot: Bot?,
    showName: Boolean,
    waitingInBrowser: Boolean,
    onCopy: (String) -> Unit,
    onDecide: (ApprovalDecision) -> Unit,
    onOpenScreen: () -> Unit,
    onViewShot: (String) -> Unit,
) {
    val steps = message.steps
    val working = message.status == "working" || message.status == "waiting"
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (bot != null) BotAvatar(bot, size = 28.dp, working = working)
            Spacer(Modifier.width(Spacing.s))
            Text(bot?.name ?: "Bot", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (showName) FontWeight.SemiBold else FontWeight.Normal)
        }
        if (steps.isNotEmpty()) StepTimeline(steps, working, Modifier.padding(top = Spacing.s))
        val approval = BotApprovalRequest.parse(message.approvalJson)
        if (message.status == "waiting" && approval != null) {
            ApprovalCard(bot?.name ?: "The bot", approval, onDecide, Modifier.padding(top = Spacing.s))
        } else if (message.status == "waiting") {
            Surface(onClick = onOpenScreen, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.padding(top = Spacing.s).fillMaxWidth()) {
                Row(Modifier.padding(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PanTool, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.width(Spacing.m))
                    Text(
                        if (waitingInBrowser) "${bot?.name ?: "The bot"} needs you in the browser. Tap to take over."
                        else "${bot?.name ?: "The bot"} needs you at the screen. Tap to take over.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }
        message.screenshotPath?.takeIf { File(it).exists() }?.let { path ->
            ShotThumb(path, onClick = { onViewShot(path) }, Modifier.padding(top = Spacing.s))
        }
        if (message.text.isNotBlank()) {
            Surface(
                onClick = { onCopy(message.text) },
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.padding(top = Spacing.s),
            ) { RichMarkdown(message.text) }
        } else if (working && steps.isEmpty()) {
            Row(Modifier.padding(top = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(28.dp))
                Spacer(Modifier.width(Spacing.s))
                Text("Thinking…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when (message.status) {
            "stopped" -> StatusLine("Stopped")
            "failed" -> StatusLine("Couldn't finish", problem = true)
        }
    }
}

@Composable
private fun StatusLine(text: String, problem: Boolean = false) {
    Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (problem) Icons.Default.ErrorOutline else Icons.Default.Stop, null, Modifier.size(14.dp),
            tint = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(Spacing.xs))
        Text(text, style = MaterialTheme.typography.labelMedium,
            color = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The work, compact: the last step while working; the full list one tap away. */
@Composable
private fun StepTimeline(steps: List<BotStep>, working: Boolean, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                if (working) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.s))
                Text(
                    if (working) steps.last().summary else "${steps.size} step${if (steps.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Hide steps" else "Show steps",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(bottom = Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    steps.forEach { step ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(
                                if (step.ok) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error))
                            Spacer(Modifier.width(Spacing.s))
                            Column {
                                Text(step.summary, style = MaterialTheme.typography.bodySmall)
                                if (step.detail.isNotBlank() && (step.tool == "shell" || !step.ok)) {
                                    Text(step.detail.take(600), style = MaterialTheme.typography.labelSmall,
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 8, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalCard(botName: String, request: BotApprovalRequest, onDecide: (ApprovalDecision) -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = modifier.fillMaxWidth().testTag("bot_approval")) {
        Column(Modifier.padding(Spacing.base)) {
            Text("$botName wants to", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(request.summary, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(top = Spacing.xs))
            FlowRow(Modifier.padding(top = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button(onClick = { onDecide(ApprovalDecision.Allow) }, modifier = Modifier.testTag("bot_approve")) { Text("Allow") }
                FilledTonalButton(onClick = { onDecide(ApprovalDecision.AllowForTask) }) { Text("Allow for this task") }
                TextButton(onClick = { onDecide(ApprovalDecision.Deny) }) {
                    Icon(Icons.Default.Close, null, Modifier.size(18.dp)); Spacer(Modifier.width(Spacing.xs)); Text("Deny")
                }
            }
        }
    }
}

@Composable
private fun ShotThumb(path: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodeSampled(path, targetWidth = 480) }
    }
    val shot = bitmap ?: return
    Image(
        shot, "Last screen", contentScale = ContentScale.Crop,
        modifier = modifier.width(200.dp).aspectRatio(1.6f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    )
}

@Composable
private fun ScreenshotDialog(path: String, onDismiss: () -> Unit) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodeSampled(path, targetWidth = 1600) }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(Spacing.s).clickable(onClick = onDismiss)) {
            bitmap?.let { Image(it, "Screen", Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.FillWidth) }
        }
    }
}

@Composable
private fun EmptyBotChat(members: List<Bot>, isGroup: Boolean, onSuggestion: (String) -> Unit) {
    val bot = members.firstOrNull() ?: return
    Column(
        Modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (isGroup) GroupAvatars(members) else BotAvatar(bot, size = 72.dp)
        Spacer(Modifier.height(Spacing.base))
        Text(if (isGroup) members.joinToString { it.name } else bot.name, style = MaterialTheme.typography.headlineSmall)
        if (!isGroup && bot.job.isNotBlank()) {
            Text(bot.job, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.s))
        }
        Spacer(Modifier.height(Spacing.l))
        val suggestions = if (isGroup) listOf("Plan a weekend in Lisbon together", "@everyone introduce yourselves")
        else if (bot.useComputer) listOf("What's on the front page of Hacker News?", "Compare the 3 best 4K monitors under $400", "Check python3 --version on your computer")
        else if (bot.useBrowser) listOf("Find running shoes under $120 on nike.com", "What's on the front page of Hacker News?", "Compare the 3 best 4K monitors under $400")
        else listOf("What can you help me with?", "Draft a polite follow-up email")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            suggestions.forEach { AssistChip(onClick = { onSuggestion(it) }, label = { Text(it) }) }
        }
    }
}

@Composable
private fun Composer(text: String, onText: (String) -> Unit, placeholder: String, busy: Boolean, onSend: () -> Unit, onStop: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(horizontal = Spacing.base, vertical = Spacing.m),
        verticalAlignment = Alignment.Bottom,
    ) {
        // Text set from outside (a suggestion, an @mention) puts the cursor at the end, not where it was.
        var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))) }
        if (field.text != text) field = androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))
        TextField(
            value = field, onValueChange = { field = it; onText(it.text) },
            placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            maxLines = 6, shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            modifier = Modifier.weight(1f).testTag("bot_composer"),
        )
        Spacer(Modifier.width(Spacing.s))
        if (busy) {
            FilledTonalIconButton(onClick = onStop, modifier = Modifier.size(56.dp).testTag("bot_stop")) { Icon(Icons.Default.Stop, "Stop") }
        } else {
            FilledIconButton(onClick = onSend, enabled = text.isNotBlank(), modifier = Modifier.size(56.dp).testTag("bot_send")) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send")
            }
        }
    }
}

/** Decodes [path] off the UI thread at roughly [targetWidth], so timelines don't hold full-size screenshots. */
private fun decodeSampled(path: String, targetWidth: Int): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

/** The chat subtitle for a one-to-one chat: what this bot can use. */
private fun botTools(bot: com.echoflow.bots.Bot): String {
    val tools = buildList {
        if (bot.useWeb) add("Web")
        if (bot.useBrowser) add("Browser")
        if (bot.useComputer) add("Computer")
    }
    return if (tools.isEmpty()) "Chat only" else tools.joinToString(" · ")
}
