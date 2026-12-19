@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.echoflow.ui.screens.bots

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.echoflow.bots.web.BotBrowsers
import com.echoflow.bots.web.FirecrawlBrowser
import com.echoflow.bots.web.PageText
import com.echoflow.ui.theme.Spacing
import kotlinx.coroutines.delay

/**
 * The conversation's cloud browser, docked under the top bar while it's open: which page it's on,
 * a pulsing dot while a bot drives it, Watch to see it live, and × to close it (it bills by the minute).
 */
@Composable
internal fun BrowserBar(live: BotBrowsers.Live, driving: Boolean, waiting: Boolean = false, onWatch: () -> Unit, onClose: () -> Unit) {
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
                if (driving || waiting) LiveDot()
            }
            Spacer(Modifier.width(Spacing.m))
            Column(Modifier.weight(1f)) {
                Text(
                    live.title.ifBlank { "Browser" }, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    (when { waiting -> "Waiting for you · "; driving -> "Bot is browsing · "; else -> "Open · " }) + PageText.site(live.url).ifBlank { "cloud browser" },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer.copy(alpha = 0.8f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onWatch) { Text(if (waiting) "Open" else "Watch") }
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
 * simply theirs to use. Laid out for a phone: the page fills the middle and the one thing to do next
 * sits at the bottom, under the thumb.
 */
@Composable
internal fun BrowserLiveDialog(
    live: BotBrowsers.Live,
    botName: String?,
    controlling: Boolean,
    botActing: Boolean,
    reason: String?,
    onTakeOver: (() -> Unit)?,
    onHandBack: () -> Unit,
    onCloseBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    // Wait for any in-flight browser call to finish before handing interactive control to the user.
    val interactive = (controlling || onTakeOver == null) && !botActing
    val url = (if (interactive) live.session.interactiveLiveViewUrl else live.session.liveViewUrl) ?: live.session.liveViewUrl
    val context = LocalContext.current
    val bot = botName ?: "The bot"
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Edge to edge, so the status bar icons need to match this surface.
        val view = LocalView.current
        val lightBars = cs.surface.luminance() > 0.5f
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        val typing = WindowInsets.isImeVisible
        Surface(Modifier.fillMaxSize(), color = cs.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                    Column(Modifier.weight(1f).padding(horizontal = Spacing.xs)) {
                        Text(
                            live.title.ifBlank { PageText.site(live.url).ifBlank { "Browser" } }, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!interactive) { LiveDot(); Spacer(Modifier.width(Spacing.xs)) }
                            Text(
                                when {
                                    controlling && botActing -> "Waiting for $bot to pause…"
                                    controlling -> "You're in control"
                                    onTakeOver == null -> PageText.site(live.url).ifBlank { "Cloud browser" }
                                    else -> "Watching $bot live"
                                },
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (url != null) {
                        IconButton(onClick = { openOutside(context, url) }, modifier = Modifier.testTag("bot_browser_open_outside")) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in your browser")
                        }
                    }
                }
                if (reason != null) {
                    Surface(
                        color = cs.tertiaryContainer, shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.m).padding(bottom = Spacing.xs),
                    ) {
                        Text(
                            "${botName ?: "Your bot"} asks: $reason", style = MaterialTheme.typography.bodyMedium,
                            color = cs.onTertiaryContainer, modifier = Modifier.padding(horizontal = Spacing.base, vertical = Spacing.m),
                        )
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.s).clip(RoundedCornerShape(20.dp))
                        .background(cs.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (url == null) {
                        Text("The live view isn't ready yet.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    } else {
                        // Keyed on the URL: switching to the interactive view reloads it.
                        key(url) { LiveBrowserView(url, live.session.page, Modifier.fillMaxSize(), onOpenOutside = { openOutside(context, url) }) }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.base, vertical = Spacing.m)) {
                    if (!typing) Text(
                        if (interactive) "Tap to click, drag to scroll, and use the keyboard button to type. What you type goes only to this page."
                        else "$bot is using this browser. Take over to tap and type yourself.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    )
                    if (!typing) Spacer(Modifier.height(Spacing.m))
                    val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    when {
                        controlling -> Button(onClick = onHandBack, modifier = wide.testTag("bot_browser_hand_back")) { Text("I'm done, back to $bot") }
                        onTakeOver != null -> FilledTonalButton(onClick = onTakeOver, modifier = wide.testTag("bot_browser_take_over")) { Text("Take over") }
                        else -> OutlinedButton(onClick = onCloseBrowser, modifier = wide.testTag("bot_browser_close_full")) { Text("Close browser") }
                    }
                }
            }
        }
    }
}

/**
 * Firecrawl's live view page, kept to Firecrawl's live-view host so it can't wander off. The page
 * streams the whole remote window; when we know where the page sits in it ([page]) we zoom onto
 * just that, so a phone shows the site at a readable size instead of a tiny desktop. Its own touch
 * handling (tap to click, drag to scroll, pinch, keyboard button) keeps working because it maps
 * touches through the canvas's on-screen box. It decodes video with WebCodecs, which some WebViews
 * lack, so if no picture shows after a few seconds we offer the person's own browser instead.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LiveBrowserView(url: String, page: FirecrawlBrowser.PageArea?, modifier: Modifier = Modifier, onOpenOutside: () -> Unit) {
    val host = remember(url) { Uri.parse(url).host }
    var loading by remember(url) { mutableStateOf(true) }
    var stalled by remember(url) { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    // The viewer shows a status line ("Connecting…") until its first frame is on screen.
    LaunchedEffect(web) {
        val view = web ?: return@LaunchedEffect
        var waiting = 0
        while (true) {
            delay(1_000)
            view.evaluateJavascript(STATUS_JS) { value ->
                val showing = !value.isNullOrBlank() && value != "null" && value != "\"\""
                waiting = if (showing) waiting + 1 else 0
                stalled = waiting >= STALL_SECONDS
            }
        }
    }
    Box(modifier) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    // Without this the WebView wraps its content, and a full-height page like the
                    // live view collapses to nothing.
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.host != host
                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                            page?.let { view.evaluateJavascript(fitPageJs(it), null) }
                        }
                    }
                    loadUrl(url)
                    web = this
                }
            },
            onRelease = { web = null; it.destroy() },
            modifier = Modifier.fillMaxSize(),
        )
        if (loading) LoadingIndicator(Modifier.align(Alignment.Center))
        if (stalled) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(Spacing.m).testTag("bot_browser_stalled"),
            ) {
                Row(Modifier.padding(start = Spacing.base, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "The live view isn't showing here. Your browser can open it.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenOutside) { Text("Open") }
                }
            }
        }
    }
}

private const val STALL_SECONDS = 8
private const val STATUS_JS = "(function(){var s=document.getElementById('status');return s&&!s.hidden?s.textContent:''})()"

/**
 * Sizes the viewer's canvas so [page]'s rectangle of the video fills the view (and clips the rest,
 * like the browser's own bars). Re-fits when the view or the video size changes.
 */
internal fun fitPageJs(page: FirecrawlBrowser.PageArea): String =
    "(function(rx,ry,rw,rh){if(window.__echoFit)return;window.__echoFit=1;" +
        "var s=document.getElementById('screen'),d=document.getElementById('desktop');if(!s||!d)return;" +
        "var st=document.createElement('style');st.textContent='html,body{background:transparent!important}#screen{position:absolute!important}';" +
        "document.head.appendChild(st);" +
        "function fit(){var W=d.clientWidth,H=d.clientHeight,fw=s.width||1920,fh=s.height||1080;if(!W||!H)return;" +
        "var k=Math.min(W/rw,H/rh);" +
        "s.style.setProperty('width',fw*k+'px','important');s.style.setProperty('height',fh*k+'px','important');" +
        "s.style.left=((W-rw*k)/2-rx*k)+'px';s.style.top=((H-rh*k)/2-ry*k)+'px';" +
        "s.style.clipPath='inset('+ry*k+'px '+Math.max(0,fw-rx-rw)*k+'px '+Math.max(0,fh-ry-rh)*k+'px '+rx*k+'px)'}" +
        "new ResizeObserver(fit).observe(d);" +
        "new MutationObserver(fit).observe(s,{attributes:true,attributeFilter:['width','height']});fit()" +
        "})(${page.x},${page.y},${page.width},${page.height})"

/** The same live view in the person's own browser. */
private fun openOutside(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
internal fun BrowserLiveHost(
    live: BotBrowsers.Live?,
    open: Boolean,
    botId: String?,
    botName: String?,
    busy: Boolean,
    botActing: Boolean,
    controlling: Boolean,
    reason: String?,
    onTakeOver: (String) -> Unit,
    onHandBack: (String) -> Unit,
    onCloseBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!open || live == null) return
    BrowserLiveDialog(
        live = live, botName = botName, controlling = controlling, botActing = botActing, reason = reason,
        onTakeOver = if (busy && botId != null) ({ onTakeOver(botId) }) else null,
        onHandBack = { botId?.let(onHandBack); onDismiss() },
        onCloseBrowser = { onCloseBrowser(); onDismiss() },
        onDismiss = onDismiss,
    )
}
