package com.echoflow

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.echoflow.data.DeepResearchForegroundService
import com.echoflow.data.ReplyNotifications
import com.echoflow.data.ScheduleManager
import com.echoflow.ui.ChatViewModel
import com.echoflow.ui.SettingsViewModel
import com.echoflow.ui.chat.IncomingShare
import com.echoflow.ui.components.ChatDrawerContent
import com.echoflow.ui.screens.chat.ChatScreen
import com.echoflow.ui.screens.settings.SettingsScreen
import com.echoflow.ui.lock.AppLock
import com.echoflow.ui.lock.AppLockScreen
import com.echoflow.ui.lock.LocalAppLock
import com.echoflow.ui.theme.EchoFlowTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    // Echo Labs app lock: created with the activity so it can register its result launcher.
    private val appLock = AppLock(this)

    // A chat id to open, set when launched/resumed from a reply-ready notification tap.
    private val openChatRequest = MutableStateFlow<String?>(null)
    // A schedule to open, from a finished-run notification. Wins over the chat extra it also carries.
    private val openScheduleRequest = MutableStateFlow<String?>(null)
    private val scheduleChatFallback = MutableStateFlow<String?>(null)
    // Text or files another app shared into EchoFlow, opened as a new chat.
    /**
     * A share waiting for the chat UI. Process-wide, not per activity: deciding whether a share is a
     * `.weave` file can finish after a rotation, and the result must reach the new activity.
     */
    private val shareRequest get() = pendingShare
    // A launcher shortcut (new chat, voice, temporary, Imagine) to act on.
    private val shortcutRequest = MutableStateFlow<AppShortcut?>(null)

    private fun readOpenRequest(intent: Intent?) {
        com.echoflow.bots.agent.BotNotifications.readOpen(intent)
        com.echoflow.weave.widget.WeaveWidgets.readOpen(intent)
        val schedule = intent?.getStringExtra(com.echoflow.data.ScheduleNotifications.EXTRA_OPEN_SCHEDULE)
        if (schedule != null) {
            scheduleChatFallback.value = intent.getStringExtra(ReplyNotifications.EXTRA_OPEN_CHAT)
            openScheduleRequest.value = schedule
        }
        else intent?.getStringExtra(ReplyNotifications.EXTRA_OPEN_CHAT)?.let { openChatRequest.value = it }
    }

    private fun readShare(intent: Intent?) {
        com.echoflow.weave.compose.WeaveImport.read(this, intent) {
            IncomingShare.from(intent)?.let { shareRequest.value = it }
        }
    }

    // Launcher shortcuts arrive through ShortcutTrampolineActivity, which brings this task forward
    // without a new intent; the pick itself is waiting in memory.
    override fun onResume() {
        super.onResume()
        AppShortcut.take()?.let { shortcutRequest.value = it }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenRequest(intent)
        readShare(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLock.load()
        enableEdgeToEdge()
        readOpenRequest(intent)
        // A recreated activity (rotation, process restore) still carries the launch intent;
        // re-reading it would reopen the share over whatever the user has since typed.
        if (savedInstanceState == null) readShare(intent)

        // Android 13+ needs runtime POST_NOTIFICATIONS for the Deep Research / Data Agent
        // foreground-service progress notification to appear in the status bar.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Process-wide, so rotation and theme changes don't rebuild the data graph.
        val appGraph = (application as? EchoFlowApplication)?.graph ?: EchoFlowAppGraph(application)

        // Resume any Deep Research run that was interrupted by an app kill — but only spin
        // up the service when there is actually something to resume (no idle notification).
        lifecycleScope.launch {
            if (appGraph.database.researchRunDao().getInterrupted().isNotEmpty()) {
                DeepResearchForegroundService.resume(applicationContext)
            }
            try {
                ScheduleManager(applicationContext).reconcile(replaceQueued = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MainActivity", "Could not repair scheduled work", e)
            }
        }

        setContent {
            // 2. Fetch ViewModels using our custom factory providers
            val settingsVm: SettingsViewModel = viewModel(
                factory = appGraph.settingsViewModelFactory
            )

            val chatVm: ChatViewModel = viewModel(
                factory = appGraph.chatViewModelFactory
            )

            // Notification tap → jump to that conversation, switching modes if it lives in the
            // other one (a finished video is routinely waited for from the opposite surface).
            val pendingChat by openChatRequest.collectAsState()
            LaunchedEffect(pendingChat) {
                pendingChat?.let { chatId ->
                    chatVm.openThreadFromNotification(chatId)
                    openChatRequest.value = null
                }
            }

            // shared across activity instances: only the resumed one takes it, so a stopped
            // instance in the back stack can't consume a share meant for the visible one
            val pendingShare by shareRequest.collectAsStateWithLifecycle(minActiveState = androidx.lifecycle.Lifecycle.State.RESUMED)
            LaunchedEffect(pendingShare) {
                pendingShare?.let { share ->
                    chatVm.openShare(share)
                    shareRequest.value = null
                }
            }

            // 3. Reacting to global themes selections
            val userThemeColor by settingsVm.themeColor.collectAsState()
            val userDarkModeId by settingsVm.darkMode.collectAsState()

            val isSystemDark = isSystemInDarkTheme()
            val themeActiveDark = when (userDarkModeId) {
                "light" -> false
                "dark" -> true
                else -> isSystemDark
            }

            // Status/navigation bar icons must contrast with the page, which follows the in-app
            // theme — not the system uiMode that enableEdgeToEdge() keys off by default. Without
            // this, a "Light" theme under a dark OS leaves white icons invisible on white.
            val view = LocalView.current
            LaunchedEffect(themeActiveDark) {
                WindowCompat.getInsetsController(this@MainActivity.window, view).apply {
                    isAppearanceLightStatusBars = !themeActiveDark
                    isAppearanceLightNavigationBars = !themeActiveDark
                }
            }

            EchoFlowTheme(
                darkTheme = themeActiveDark,
                themeName = userThemeColor
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val pendingSchedule by openScheduleRequest.collectAsState()
                    val fallbackChat by scheduleChatFallback.collectAsState()
                    val locked by appLock.locked.collectAsState()
                    val pendingShortcut by shortcutRequest.collectAsState()
                    // While locked the screens leave composition entirely: dialogs, sheets and menus
                    // are windows of their own and would otherwise sit above the lock. Calls,
                    // streams and the open chat live in the view models and carry on; saved UI
                    // state (scroll positions and the like) comes back on unlock. A shortcut picked
                    // while locked waits and runs once the app is unlocked.
                    val hubState = rememberSaveableStateHolder()
                    CompositionLocalProvider(LocalAppLock provides appLock) {
                        if (locked) {
                            AppLockScreen(onUnlock = appLock::unlock)
                        } else {
                            hubState.SaveableStateProvider("hub") {
                                MainNavigationHub(
                                    chatVm, settingsVm, pendingSchedule, fallbackChat,
                                    onPendingScheduleConsumed = {
                                        openScheduleRequest.value = null
                                        scheduleChatFallback.value = null
                                    },
                                    pendingShortcut = pendingShortcut,
                                    onPendingShortcutConsumed = { shortcutRequest.value = null },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** See [MainActivity.shareRequest]. */
private val pendingShare = MutableStateFlow<IncomingShare?>(null)
