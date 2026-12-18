@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.echoflow.ui.screens.bots

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.echoflow.bots.web.BotBrowsers
import com.echoflow.bots.web.PageText
import com.echoflow.ui.theme.Spacing

/**
 * The conversation's cloud browser, docked under the top bar while it's open: which page it's on,
 * a pulsing dot while a bot drives it, Watch to see it live, and × to close it (it bills by the minute).
 */
@Composable
internal fun BrowserBar(live: BotBrowsers.Live, driving: Boolean, onWatch: () -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onWatch,
        shape = RoundedCornerShape(20.dp),
        color = cs.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.base).padding(bottom = Spacing.s).testTag("bot_browser_bar"),
    ) {
        Row(Modifier.padding(start = Spacing.m, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Icon(Icons.Outlined.TravelExplore, null, tint = cs.onSecondaryContainer)
                if (driving) LiveDot()
            }
            Spacer(Modifier.width(Spacing.m))
            Column(Modifier.weight(1f)) {
                Text(
                    live.title.ifBlank { "Browser" }, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    (if (driving) "Bot is browsing · " else "Open · ") + PageText.site(live.url).ifBlank { "cloud browser" },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer.copy(alpha = 0.8f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onWatch) { Text("Watch") }
            IconButton(onClick = onClose, modifier = Modifier.testTag("bot_browser_close")) { Icon(Icons.Default.Close, "Close browser", tint = cs.onSecondaryContainer) }
        }
    }
}

@Composable
private fun LiveDot() {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "live-dot",
    )
    Box(Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(1.5.dp)) {
        Box(Modifier.fillMaxSize().alpha(pulse).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}

/**
 * The browser full screen. While a bot drives it the person watches; Take over hands them the page
 * (the bot waits before its next step) and I'm done gives it back. With no bot working, the page is
 * simply theirs to use.
 */
@Composable
internal fun BrowserLiveDialog(
    live: BotBrowsers.Live,
    botName: String?,
    controlling: Boolean,
    reason: String?,
    onTakeOver: (() -> Unit)?,
    onHandBack: () -> Unit,
    onCloseBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    val interactive = controlling || onTakeOver == null
    val url = (if (interactive) live.session.interactiveLiveViewUrl else live.session.liveViewUrl) ?: live.session.liveViewUrl
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                    Column(Modifier.weight(1f)) {
                        Text(live.title.ifBlank { PageText.site(live.url).ifBlank { "Browser" } }, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                controlling -> "You're in control. ${botName ?: "The bot"} waits for you."
                                onTakeOver == null -> "No bot is using it. Tap and type on the page."
                                else -> "Watching ${botName ?: "the bot"} live"
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        controlling -> Button(onClick = onHandBack, modifier = Modifier.testTag("bot_browser_hand_back")) { Text("I'm done") }
                        onTakeOver != null -> FilledTonalButton(onClick = onTakeOver, modifier = Modifier.testTag("bot_browser_take_over")) { Text("Take over") }
                        else -> TextButton(onClick = onCloseBrowser) { Text("Close browser") }
                    }
                }
                if (reason != null) {
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.base, vertical = Spacing.xs)) {
                        Text("${botName ?: "Your bot"} asks: $reason", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(Spacing.m))
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(Spacing.s).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (url == null) {
                        Text("The live view isn't ready yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        // Keyed on the URL: switching to the interactive view reloads it.
                        key(url) { LiveBrowserView(url, Modifier.fillMaxSize()) }
                    }
                }
                Text(
                    "Runs in Firecrawl's cloud browser. Anything you type there, like a password, goes to that page only.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.base, vertical = Spacing.s),
                )
            }
        }
    }
}

/** Firecrawl's live view page, kept to Firecrawl's live-view host so it can't wander off. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LiveBrowserView(url: String, modifier: Modifier = Modifier) {
    val host = remember(url) { Uri.parse(url).host }
    var loading by remember(url) { mutableStateOf(true) }
    Box(modifier) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.host != host
                        override fun onPageFinished(view: WebView, url: String?) { loading = false }
                    }
                    loadUrl(url)
                }
            },
            onRelease = { it.destroy() },
            modifier = Modifier.fillMaxSize(),
        )
        if (loading) LoadingIndicator(Modifier.align(Alignment.Center))
    }
}

@Composable
internal fun BrowserLiveHost(
    live: BotBrowsers.Live?,
    open: Boolean,
    botId: String?,
    botName: String?,
    busy: Boolean,
    controlling: Boolean,
    reason: String?,
    onTakeOver: (String) -> Unit,
    onHandBack: (String) -> Unit,
    onCloseBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!open || live == null) return
    BrowserLiveDialog(
        live = live, botName = botName, controlling = controlling, reason = reason,
        onTakeOver = if (busy && botId != null) ({ onTakeOver(botId) }) else null,
        onHandBack = { botId?.let(onHandBack); onDismiss() },
        onCloseBrowser = { onCloseBrowser(); onDismiss() },
        onDismiss = onDismiss,
    )
}
