@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.echoflow.ui.screens.bots

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.echoflow.bots.computer.ComputerManager
import com.echoflow.bots.computer.ComputerState
import com.echoflow.bots.computer.EchodClient
import com.echoflow.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A bot's screen, live. Frames arrive over one long MJPEG response (each Nirvana request costs
 * about a second, so polling would crawl). With [interactive] on, a tap clicks at that point,
 * a vertical drag scrolls, and the keyboard row types — that's how a person takes over.
 */
@Composable
internal fun LiveScreen(
    display: Int,
    modifier: Modifier = Modifier,
    interactive: Boolean = false,
    fps: Int = 4,
) {
    val context = LocalContext.current
    val manager = remember(context) { ComputerManager.get(context) }
    val state by manager.state.collectAsState()
    // Keyed by display: another bot's last frame must never show while taps go to this one.
    var frame by remember(display) { mutableStateOf<ImageBitmap?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(display, state is ComputerState.Ready, fps, interactive) {
        if (state !is ComputerState.Ready) return@LaunchedEffect
        while (true) {
            val session = manager.liveSession()
            if (session == null) { delay(2_000); continue }
            try {
                session.desktop.frames(display, fps = fps, quality = if (interactive) 60 else 45, scale = if (interactive) 1.0 else 0.6)
                    .map { bytes -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() } }
                    .collect { bitmap -> if (bitmap != null) { frame = bitmap; problem = null } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Reconnecting…"
                delay(2_000)
            }
        }
    }

    fun input(action: org.json.JSONObject) {
        scope.launch {
            try {
                manager.act(display, action)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "That didn't reach the computer: ${e.message ?: "try again"}"
            }
        }
    }
    val click: (Float, Float, String) -> Unit = { x, y, action ->
        if (size.width > 0) {
            val sx = (x / size.width * EchodClient.WIDTH).toInt()
            val sy = (y / size.height * EchodClient.HEIGHT).toInt()
            input(EchodClient.action(action, "x" to sx, "y" to sy))
        }
    }

    Box(
        modifier
            .aspectRatio(EchodClient.WIDTH.toFloat() / EchodClient.HEIGHT)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .onSizeChanged { size = it }
            .then(
                if (interactive) Modifier
                    .pointerInput(display) {
                        detectTapGestures(
                            onTap = { click(it.x, it.y, "click") },
                            onDoubleTap = { click(it.x, it.y, "double_click") },
                            onLongPress = { click(it.x, it.y, "right_click") },
                        )
                    }
                    .pointerInput(display) {
                        var accumulated = 0f
                        detectVerticalDragGestures(onDragEnd = { accumulated = 0f }) { change, dy ->
                            accumulated += dy
                            if (kotlin.math.abs(accumulated) > 60f) {
                                val notches = (-accumulated / 60f).toInt()
                                accumulated = 0f
                                val x = (change.position.x / size.width * EchodClient.WIDTH).toInt()
                                val y = (change.position.y / size.height * EchodClient.HEIGHT).toInt()
                                input(EchodClient.action("scroll", "x" to x, "y" to y, "dy" to notches * 2))
                            }
                        }
                    }
                else Modifier
            )
            .testTag("bot_live_screen"),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = frame
        if (bitmap != null) {
            Image(bitmap, "Bot screen", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
        when {
            state is ComputerState.Paused -> ScreenNote("Computer paused")
            state is ComputerState.Working -> ScreenNote((state as ComputerState.Working).label, loading = true)
            state is ComputerState.NotConnected -> ScreenNote("No computer set up")
            bitmap == null -> ScreenNote(problem ?: "Connecting to the screen…", loading = true)
            problem != null -> Text(
                problem!!, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopStart).padding(Spacing.s)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(horizontal = Spacing.s),
            )
        }
    }
}

@Composable
private fun ScreenNote(text: String, loading: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) LoadingIndicator(Modifier.size(40.dp))
        else Icon(Icons.Outlined.Computer, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Spacing.s))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Full-screen view of a bot's screen. While [controlling], taps go to the computer and a
 * keyboard row types; [onHandBack] returns control to the bot.
 */
@Composable
internal fun LiveScreenDialog(
    botName: String,
    display: Int,
    controlling: Boolean,
    reason: String?,
    onTakeOver: () -> Unit,
    onHandBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember(context) { ComputerManager.get(context) }
    val scope = rememberCoroutineScope()
    var typing by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    /** Sends [action] in order with the person's other input; [onSent] runs only if it arrived. */
    fun send(action: org.json.JSONObject, onSent: () -> Unit = {}) {
        scope.launch {
            try {
                manager.act(display, action)
                inputError = null
                onSent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                inputError = "Didn't reach the computer: ${e.message ?: "try again"}"
            }
        }
    }
    fun sendTyping() {
        val text = typing
        if (text.isNotEmpty()) send(EchodClient.action("type", "text" to text)) { if (typing == text) typing = "" }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).imePadding()) {
                Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                    Column(Modifier.weight(1f)) {
                        Text("$botName's screen", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (controlling) "You're in control. Tap to click, drag to scroll." else "Watching live",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (controlling) Button(onClick = onHandBack, modifier = Modifier.testTag("bot_hand_back")) { Text("I'm done") }
                    else FilledTonalButton(onClick = onTakeOver, modifier = Modifier.testTag("bot_take_over")) { Text("Take over") }
                }
                if (reason != null) {
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.base, vertical = Spacing.xs)) {
                        Text("$botName asks: $reason", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(Spacing.m))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(Spacing.s), contentAlignment = Alignment.Center) {
                    LiveScreen(display, Modifier.fillMaxWidth(), interactive = controlling, fps = 6)
                }
                if (controlling) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        listOf("Return" to "Enter", "BackSpace" to "⌫", "Tab" to "Tab", "Escape" to "Esc", "ctrl+l" to "Address", "alt+Left" to "Back")
                            .forEach { (keys, label) ->
                                AssistChip(onClick = { send(EchodClient.action("key", "keys" to keys)) }, label = { Text(label) })
                            }
                    }
                    Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = typing, onValueChange = { typing = it },
                            placeholder = { Text("Type on the screen") },
                            leadingIcon = { Icon(Icons.Default.Keyboard, null) },
                            singleLine = true, shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            isError = inputError != null,
                            supportingText = inputError?.let { { Text(it) } },
                            keyboardActions = KeyboardActions(onSend = { sendTyping() }),
                            modifier = Modifier.weight(1f).testTag("bot_screen_typing"),
                        )
                        IconButton(onClick = { sendTyping() }) {
                            Icon(Icons.AutoMirrored.Filled.Send, "Type")
                        }
                        IconButton(onClick = { send(EchodClient.action("key", "keys" to "Return")) }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter")
                        }
                    }
                }
            }
        }
    }
}
