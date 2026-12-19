package com.echoflow

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.echoflow.ui.ChatViewModel
import com.echoflow.ui.SettingsViewModel
import com.echoflow.ui.components.ChatDrawerContent
import com.echoflow.ui.screens.chat.ChatScreen
import com.echoflow.ui.screens.settings.PageWebSearch
import com.echoflow.ui.screens.settings.SettingsScreen
import com.echoflow.data.ScheduleManager
import com.echoflow.ui.screens.schedules.ScheduleRoute
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable

/** Saves an open schedule screen as plain values: a lock or a recreated activity reopens it. */
private val ScheduleRouteSaver = Saver<ScheduleRoute?, List<Any?>>(
    save = { route ->
        when (route) {
            null -> listOf("none")
            ScheduleRoute.Home -> listOf("home")
            is ScheduleRoute.Conversation ->
                listOf("conversation", route.scheduleId, route.threadId, route.seed, route.fromHome, route.edit)
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "home" -> ScheduleRoute.Home
            "conversation" -> ScheduleRoute.Conversation(
                scheduleId = saved[1] as String,
                threadId = saved[2] as String?,
                seed = saved[3] as String,
                fromHome = saved[4] as Boolean,
                edit = saved[5] as Boolean,
            )
            else -> null
        }
    },
)

/** Saves the open Bots page; the computer page reopens on top of the hub. */
private val BotRouteSaver = Saver<com.echoflow.ui.screens.bots.BotRoute?, String>(
    save = { route ->
        when (route) {
            null -> "none"
            com.echoflow.ui.screens.bots.BotRoute.Home -> "home"
            com.echoflow.ui.screens.bots.BotRoute.Computer -> "computer"
            is com.echoflow.ui.screens.bots.BotRoute.Chat -> "chat:" + route.chatId
        }
    },
    restore = { saved ->
        when (saved) {
            "home" -> com.echoflow.ui.screens.bots.BotRoute.Home
            "computer" -> com.echoflow.ui.screens.bots.BotRoute.Computer
            else -> if (saved.startsWith("chat:")) com.echoflow.ui.screens.bots.BotRoute.Chat(saved.removePrefix("chat:")) else null
        }
    },
)

@Composable
fun MainNavigationHub(
    chatViewModel: ChatViewModel,
    settingsViewModel: SettingsViewModel,
    pendingScheduleId: String? = null,
    pendingScheduleChatId: String? = null,
    onPendingScheduleConsumed: () -> Unit = {},
    pendingShortcut: AppShortcut? = null,
    onPendingShortcutConsumed: () -> Unit = {},
) {
    // Saveable so the app lock, which takes these screens out of composition, returns the user to
    // where they were.
    var activeTab by rememberSaveable { mutableStateOf("chat") }
    var scheduleRoute by rememberSaveable(stateSaver = ScheduleRouteSaver) { mutableStateOf<ScheduleRoute?>(null) }
    var botRoute by rememberSaveable(stateSaver = BotRouteSaver) { mutableStateOf<com.echoflow.ui.screens.bots.BotRoute?>(null) }
    // A bot notification opens that bot conversation over whatever is showing.
    val botOpen by com.echoflow.bots.agent.BotNotifications.openRequest.collectAsState()
    LaunchedEffect(botOpen) {
        val chatId = botOpen ?: return@LaunchedEffect
        activeTab = "chat"
        // Workspaces draw above Bots; put them away so the conversation is what shows.
        scheduleRoute = null
        chatViewModel.closeArtifactWorkspace()
        chatViewModel.closeArtifactsGallery()
        chatViewModel.closeProjectsHub()
        chatViewModel.closeResearchWorkspace()
        chatViewModel.closeBrowserWorkspace()
        botRoute = com.echoflow.ui.screens.bots.BotRoute.Chat(chatId)
        com.echoflow.bots.agent.BotNotifications.consumeOpen()
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scheduleManager = remember(context) { ScheduleManager(context.applicationContext) }
    val scope = rememberCoroutineScope()
    // A finished-run notification opens that schedule's conversation, over whatever is showing.
    LaunchedEffect(pendingScheduleId) {
        val id = pendingScheduleId ?: return@LaunchedEffect
        val task = scheduleManager.taskNow(id)
        // Bots is drawn above Schedules, so it has to close for the conversation to show.
        if (task != null || pendingScheduleChatId != null) botRoute = null
        if (task != null) {
            activeTab = "chat"
            scheduleRoute = ScheduleRoute.Conversation(task.id, task.threadId)
        } else if (pendingScheduleChatId != null) {
            activeTab = "chat"
            scheduleRoute = null
            chatViewModel.openThreadFromNotification(pendingScheduleChatId)
        }
        onPendingScheduleConsumed()
    }
    // A launcher shortcut lands on the chat surface, so whatever was layered over it is put away.
    LaunchedEffect(pendingShortcut) {
        val shortcut = pendingShortcut ?: return@LaunchedEffect
        activeTab = "chat"
        scheduleRoute = null
        botRoute = null
        chatViewModel.closeArtifactWorkspace()
        chatViewModel.closeArtifactsGallery()
        chatViewModel.closeProjectsHub()
        chatViewModel.closeResearchWorkspace()
        chatViewModel.closeBrowserWorkspace()
        chatViewModel.openShortcut(shortcut)
        onPendingShortcutConsumed()
    }
    // Schedule conversations open in their own screen; everything else is an ordinary chat.
    // A chat written by a v28 run carries the schedule's mark but is not its conversation.
    val openThread: (String) -> Unit = { id ->
        scope.launch {
            val thread = chatViewModel.filteredThreads.value.firstOrNull { it.id == id }
            val scheduleId = thread?.scheduleId
            val task = scheduleId?.let { scheduleManager.taskNow(it) }
            if (scheduleId != null && (task == null || task.threadId == id)) {
                scheduleRoute = ScheduleRoute.Conversation(scheduleId, id)
            } else chatViewModel.selectThread(id)
        }
    }
    var settingsStartPage by rememberSaveable { mutableStateOf<String?>(null) }
    // A home-screen widget tap opens its kept block in "Made for you" (05 §16.6).
    val widgetOpen by com.echoflow.weave.widget.WeaveWidgets.openRequest.collectAsState()
    LaunchedEffect(widgetOpen) {
        if (widgetOpen == null) return@LaunchedEffect
        scheduleRoute = null
        botRoute = null
        chatViewModel.closeArtifactWorkspace()
        chatViewModel.closeArtifactsGallery()
        chatViewModel.closeProjectsHub()
        chatViewModel.closeResearchWorkspace()
        chatViewModel.closeBrowserWorkspace()
        settingsStartPage = com.echoflow.ui.screens.settings.PageWeaveLibrary
        activeTab = "settings"
    }
    val activeBrowserSession by chatViewModel.activeBrowserSession.collectAsState()
    val browserWorkspaceChatId by chatViewModel.browserWorkspaceChatId.collectAsState()
    val artifactWorkspaceOpen by chatViewModel.artifactWorkspaceOpen.collectAsState()
    val researchWorkspace by chatViewModel.researchWorkspace.collectAsState()
    val artifactsGalleryOpen by chatViewModel.artifactsGalleryOpen.collectAsState()
    val projectsHubOpen by chatViewModel.projectsHubOpen.collectAsState()
    val overlays = OverlayStack.of(
        browserWorkspace = browserWorkspaceChatId != null,
        researchWorkspace = researchWorkspace != null,
        artifactsGallery = artifactsGalleryOpen,
        projectsHub = projectsHubOpen,
        schedules = scheduleRoute != null,
        bots = botRoute != null,
        artifactWorkspace = artifactWorkspaceOpen,
    )
    val closeOverlay: (Overlay) -> Unit = { overlay ->
        when (overlay) {
            Overlay.BrowserWorkspace -> chatViewModel.closeBrowserWorkspace()
            Overlay.ResearchWorkspace -> chatViewModel.closeResearchWorkspace()
            Overlay.ArtifactsGallery -> chatViewModel.closeArtifactsGallery()
            Overlay.ArtifactWorkspace -> chatViewModel.closeArtifactWorkspace()
            // These two step back through their own pages.
            Overlay.ProjectsHub, Overlay.Schedules, Overlay.Bots -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (activeTab == "settings") {
            BackHandler { activeTab = "chat" }
            SettingsScreen(
                viewModel = settingsViewModel,
                onBackClicked = { activeTab = "chat" },
                startPage = settingsStartPage,
                onStartPageConsumed = { settingsStartPage = null },
            )
        } else {
            AdaptiveChatWorkspace(
                chatViewModel, settingsViewModel, { activeTab = "settings" },
                onSchedulesClicked = { scheduleRoute = ScheduleRoute.Home },
                onBotsClicked = { botRoute = com.echoflow.ui.screens.bots.BotRoute.Home },
                onThreadSelected = openThread,
                onOpenSchedule = { id ->
                    scope.launch {
                        scheduleManager.taskNow(id)?.let { scheduleRoute = ScheduleRoute.Conversation(it.id, it.threadId) }
                    }
                },
                onOpenWebSearchSettings = {
                    settingsStartPage = PageWebSearch
                    activeTab = "settings"
                },
                onOpenIntelligentUi = {
                    settingsStartPage = com.echoflow.ui.screens.settings.PageIntelligentUi
                    activeTab = "settings"
                },
            )
        }
        activeBrowserSession?.takeIf { browserWorkspaceChatId == null }?.let { session ->
            com.echoflow.ui.components.GlobalBrowserPill(
                session,
                { chatViewModel.openBrowserWorkspace(session.chatId) },
                Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp),
            )
        }
        if (overlays.isOpen(Overlay.BrowserWorkspace)) {
            com.echoflow.ui.screens.BrowserWorkspaceScreen(
                chatViewModel = chatViewModel,
                onClose = { chatViewModel.closeBrowserWorkspace() },
            )
        }
        if (overlays.isOpen(Overlay.ResearchWorkspace)) {
            com.echoflow.ui.screens.ResearchWorkspaceScreen(
                chatViewModel = chatViewModel,
                onClose = { chatViewModel.closeResearchWorkspace() },
            )
        }
        if (overlays.isOpen(Overlay.ArtifactsGallery)) {
            com.echoflow.ui.screens.ArtifactsGalleryScreen(
                chatViewModel = chatViewModel,
                onClose = { chatViewModel.closeArtifactsGallery() },
            )
        }
        if (projectsHubOpen) {
            // The hub owns its own back stepping: home → list → closed (see ProjectsHubScreen).
            com.echoflow.ui.screens.projects.ProjectsHubScreen(chatViewModel = chatViewModel)
        }
        scheduleRoute?.let { route ->
            com.echoflow.ui.screens.schedules.SchedulesScreen(
                settingsViewModel = settingsViewModel,
                route = route,
                onRouteChange = { scheduleRoute = it },
                onManageModels = {
                    scheduleRoute = null
                    activeTab = "settings"
                },
            )
        }
        botRoute?.let { route ->
            com.echoflow.ui.screens.bots.BotsScreen(
                settingsViewModel = settingsViewModel,
                route = route,
                onRouteChange = { botRoute = it },
                onManageModels = {
                    botRoute = null
                    activeTab = "settings"
                },
            )
        }
        // The artifact workspace is the top-most overlay: opening a tile from the gallery slides it
        // up *over* the still-mounted gallery (one continuous flow), and closing it reveals the
        // gallery again rather than flashing the chat behind it.
        if (overlays.isOpen(Overlay.ArtifactWorkspace)) {
            com.echoflow.ui.screens.ArtifactWorkspaceScreen(
                chatViewModel = chatViewModel,
                onClose = { chatViewModel.closeArtifactWorkspace() },
            )
        }
        // One back handler for every overlay that closes on back. Back handlers win by when they
        // were registered, not where they sit, so it is re-registered each time the top overlay
        // changes: that keeps it newer than anything opened beneath (Settings, a chat's own
        // handlers). It is absent when the top layer handles back itself.
        overlays.backTarget?.let { target ->
            key(target) { BackHandler { closeOverlay(target) } }
        }
    }
}

@Composable
fun AdaptiveChatWorkspace(
    chatViewModel: ChatViewModel,
    settingsViewModel: SettingsViewModel,
    onSettingsClicked: () -> Unit,
    onSchedulesClicked: () -> Unit = {},
    onBotsClicked: () -> Unit = {},
    onThreadSelected: (String) -> Unit = chatViewModel::selectThread,
    onOpenSchedule: (String) -> Unit = {},
    onOpenWebSearchSettings: () -> Unit = {},
    onOpenIntelligentUi: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val threads by chatViewModel.filteredThreads.collectAsState()
    val query by chatViewModel.drawerSearchQuery.collectAsState()
    val selectedId by chatViewModel.currentChatThreadId.collectAsState()
    val mode by chatViewModel.appMode.collectAsState()
    val renderingChatIds by chatViewModel.renderingChatIds.collectAsState()
    val otherModeMatches by chatViewModel.otherModeMatchCount.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp) {
            // Wide windows (an unfolded foldable, a phone on its side) dock the drawer beside the
            // chat. It opens docked; the chat's menu button folds it away and brings it back.
            var sidebarOpen by rememberSaveable { mutableStateOf(true) }
            Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = sidebarOpen,
                    enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
                ) {
                    Row(Modifier.fillMaxHeight()) {
                        Box(Modifier.fillMaxHeight().width(320.dp)) {
                            ChatDrawerContent(
                                mode = mode,
                                allThreads = threads,
                                currentThreadId = selectedId,
                                renderingChatIds = renderingChatIds,
                                otherModeMatchCount = otherModeMatches,
                                onThreadSelected = onThreadSelected,
                                onNewChatClicked = chatViewModel::startNewChat,
                                onDeleteThread = chatViewModel::deleteThread,
                                onRenameThread = chatViewModel::renameThread,
                                onPinThread = chatViewModel::pinThread,
                                onUnpinThread = chatViewModel::unpinThread,
                                onSettingsClicked = onSettingsClicked,
                                onProjectsClicked = chatViewModel::openProjectsHub,
                                onArtifactsClicked = chatViewModel::openArtifactsGallery,
                                onSchedulesClicked = onSchedulesClicked,
                                onBotsClicked = onBotsClicked,
                                        searchQuery = query,
                                onSearchQueryChange = chatViewModel::setDrawerSearchQuery,
                                // The docked drawer stays put while typing in the chat, so it ignores the
                                // keyboard, and it leaves the far side's nav bar to the chat pane.
                                windowInsets = WindowInsets.safeDrawing
                                    .exclude(WindowInsets.ime)
                                    .only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                            )
                        }
                        VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                // In landscape the nav bar and camera cutout sit at the window's sides; pad for them
                // so messages never slide underneath. The open drawer already covers the start side.
                val chatSides = if (sidebarOpen) WindowInsetsSides.End else WindowInsetsSides.Horizontal
                Box(
                    Modifier
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(chatSides)),
                ) {
                    ChatScreen(chatViewModel, settingsViewModel, { sidebarOpen = !sidebarOpen }, onSettingsClicked, onOpenWebSearchSettings, onOpenSchedule, onOpenIntelligentUi)
                }
            }
        } else {
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            ModalNavigationDrawer(drawerState = drawerState, drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    drawerShape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
                    modifier = Modifier.widthIn(max = 340.dp),
                ) {
                    ChatDrawerContent(
                        mode = mode,
                        allThreads = threads,
                        currentThreadId = selectedId,
                        renderingChatIds = renderingChatIds,
                        otherModeMatchCount = otherModeMatches,
                        onThreadSelected = onThreadSelected,
                        onNewChatClicked = chatViewModel::startNewChat,
                        onDeleteThread = chatViewModel::deleteThread,
                        onRenameThread = chatViewModel::renameThread,
                        onPinThread = chatViewModel::pinThread,
                        onUnpinThread = chatViewModel::unpinThread,
                        onSettingsClicked = onSettingsClicked,
                        onProjectsClicked = chatViewModel::openProjectsHub,
                        onArtifactsClicked = chatViewModel::openArtifactsGallery,
                        onSchedulesClicked = onSchedulesClicked,
                        onBotsClicked = onBotsClicked,
                                onCloseDrawer = { scope.launch { drawerState.close() } },
                        searchQuery = query,
                        onSearchQueryChange = chatViewModel::setDrawerSearchQuery,
                    )
                }
            }) {
                ChatScreen(
                    chatViewModel, settingsViewModel,
                    { scope.launch { drawerState.open() } }, onSettingsClicked, onOpenWebSearchSettings, onOpenSchedule, onOpenIntelligentUi,
                )
            }
        }
    }
}
