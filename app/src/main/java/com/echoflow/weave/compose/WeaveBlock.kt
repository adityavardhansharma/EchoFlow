package com.echoflow.weave.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.echoflow.ui.components.LocalMarkdownBlockExtensions
import com.echoflow.ui.components.LocalMarkdownExtensionOrdinal
import com.echoflow.ui.components.MarkdownBlockExtension
import com.echoflow.ui.components.MarkdownExtensionBlock
import com.echoflow.ui.components.MarkdownText
import com.echoflow.weave.compose.render.ErrorChip
import com.echoflow.weave.compose.render.Placeholders
import com.echoflow.weave.compose.render.RenderCtx
import com.echoflow.weave.compose.render.RenderNode
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.catalog.PlaceholderKind
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Formatter
import com.echoflow.weave.runtime.WeaveBlockController
import com.echoflow.weave.runtime.WeaveRuntime
import com.echoflow.weave.runtime.storage.WeaveVersionRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.Locale

/**
 * The `weave` fence extension (05 §5.1). Edit fences (`weave edit <id>`) render a chip and apply
 * the edit when they close (05 §5.2); blocks beyond the reply's limit render as code (05 §11.4).
 */
class WeaveBlockExtension(
    private val runtime: WeaveRuntime,
    private val messageId: String?,
    private val chatId: String?,
    private val maxBlocks: Int,
) : MarkdownBlockExtension {
    /** New blocks take a slot; edits (`weave edit …`, or a Weave-JSON body with `"edit"`) don't. */
    override fun countsTowardLimit(block: MarkdownExtensionBlock): Boolean {
        val words = block.info.trim().split(Regex("\\s+"))
        if (words.getOrNull(1) == "edit") return false
        if (block.kind == "weave-json") return com.echoflow.weave.core.json.JsonLowering.lower(block.body, runtime.catalog)?.editTarget == null
        return block.info.trim() == block.kind
    }

    @Composable
    override fun Render(block0: MarkdownExtensionBlock, modifier: Modifier) {
        // Weave-JSON (02 §12) lowers to source and then takes the same path
        var block = block0
        if (block0.kind == "weave-json") {
            val lowered = remember(block0.body) { com.echoflow.weave.core.json.JsonLowering.lower(block0.body, runtime.catalog) }
            if (lowered == null) { CodeFence(block0.body, modifier); return }
            block = block0.copy(
                kind = "weave", info = lowered.editTarget?.let { "weave edit $it" } ?: "weave", body = lowered.source,
            )
        }
        val words = block.info.trim().split(Regex("\\s+"))
        if (words.getOrNull(1) == "edit") {
            val target = words.getOrNull(2) ?: ""
            var noTarget by remember(block.key) { mutableStateOf(false) }
            // a block this fence already made (an edit for a missing block, T-107) has a row under
            // this message and fence: reopening the chat shows it again instead of re-applying the
            // edit to it
            val ownRow by androidx.compose.runtime.produceState<Boolean?>(if (messageId == null || !block.complete) false else null, messageId, block.key, block.complete) {
                value = messageId != null && block.complete && runCatching { runtime.loadRow(messageId, block.key) }.getOrNull() != null
            }
            if (ownRow == null) return
            if (!noTarget && ownRow != true) {
                EditChip(runtime, chatId, messageId, target, block, modifier) { noTarget = true }
                return
            }
            // 02 §11.4 (T-107): a new block with that id when the edit has a `root`, else code
            val born = WeaveRuntime.newBlockFromEdit(block.body, target)
            if (born == null) { CodeFence(block.body, modifier); return }
            block = block.copy(info = block.kind, body = born)
        }
        if (LocalMarkdownExtensionOrdinal.current >= maxBlocks) {
            // the cap limits new blocks only: one that already has a stored row rendered when its
            // reply arrived, and a later level change mustn't turn it back into code (05 §11.4)
            val stored by androidx.compose.runtime.produceState<Boolean?>(null, messageId, block.key) {
                value = messageId != null && runCatching { runtime.loadRow(messageId, block.key) }.getOrNull() != null
            }
            if (stored != true) {
                CodeFence(block.body, modifier)
                return
            }
        }
        val controller = runtime.controller(messageId, chatId, block.key)
        WeaveBlock(controller, block, modifier, chatKey = chatId)
    }
}

/** A fence shown as an ordinary code block (no nested extensions). */
@Composable
fun CodeFence(body: String, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalMarkdownBlockExtensions provides emptyMap()) {
        MarkdownText("```weave\n$body\n```", modifier.fillMaxWidth())
    }
}

@Composable
private fun evalContext(): EvalContext {
    val config = LocalConfiguration.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val locale = config.locales[0] ?: Locale.getDefault()
    return remember(locale, dark, config.screenWidthDp, config.fontScale) {
        EvalContext(
            formatter = Formatter(locale = locale, zone = ZoneId.systemDefault()),
            deviceWidth = when { config.screenWidthDp >= 840 -> "expanded"; config.screenWidthDp >= 600 -> "medium"; else -> "compact" },
            landscape = config.screenWidthDp > config.screenHeightDp,
            dark = dark,
            fontScale = config.fontScale.toDouble(),
        )
    }
}

@Composable
fun WeaveBlock(controller: WeaveBlockController, block: MarkdownExtensionBlock, modifier: Modifier = Modifier, chatKey: String? = null) {
    val context = evalContext()
    // the reply's chat id arrives when it is saved; re-run so a closed fence still gets its row
    LaunchedEffect(controller, block.body, block.complete, chatKey) { controller.update(block.body, block.complete, context) }
    val program = controller.program
    val version = controller.version
    if (program == null) {
        Placeholders.Of(PlaceholderKind.BAR, modifier.padding(vertical = 4.dp))
        return
    }
    if (program.needsNewerApp) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) { CodeFence(block.body); ErrorChip("Needs a newer EchoFlow") }
        return
    }
    if (program.complete && !program.renderable(controller.session)) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) { CodeFence(block.body); ErrorChip("Couldn't render this block") }
        return
    }
    if (controller.plain) {
        Column(modifier.fillMaxWidth()) {
            CompositionLocalProvider(LocalMarkdownBlockExtensions provides emptyMap()) { MarkdownText(controller.plainText(), Modifier.fillMaxWidth()) }
            TextButton({ controller.showPlain(false) }) { Text("Show interactive") }
        }
        return
    }
    // real-time clock for every/debounce/!after while the app is in the foreground (05 §4.6)
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(controller, program.complete) {
        if (program.complete) controller.appear()
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = System.currentTimeMillis()
            while (true) {
                delay(if (controller.hasTimers) 100 else 500)
                val now = System.currentTimeMillis()
                if (controller.hasTimers) controller.tick(now - last)
                last = now
            }
        }
    }
    LaunchedEffect(controller) {
        try {
            lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // queries refresh only while the block is composed and the app is in the foreground
                controller.onScreen = true
                try { kotlinx.coroutines.awaitCancellation() } finally { controller.onScreen = false; controller.flush() }
            }
        } finally { controller.onScreen = false }
    }
    // `frame` effects and `loop()` run per display frame while the app is in the foreground (03 §8, 04 §13.1)
    // the app-wide check (animator duration scale), which works on every API level
    val reducedMotion = com.echoflow.ui.theme.rememberReducedMotion()
    LaunchedEffect(controller, program, reducedMotion) {
        if (!program.complete || reducedMotion || !controller.animated) return@LaunchedEffect
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = androidx.compose.runtime.withFrameNanos { it }
            while (true) androidx.compose.runtime.withFrameNanos { now -> controller.frame((now - last) / 1_000_000); last = now }
        }
    }
    com.echoflow.weave.compose.motion.MotionSensors(controller)
    val screenH = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val firstStreaming = remember { !block.complete }
    val ctx = remember(controller, context, dark, screenH) {
        RenderCtx(controller, controller.session?.ctx?.formatter ?: context.formatter, screenH, dark, animateEnter = firstStreaming)
    }
    val root = remember(version, program) { controller.root() }
    var expanded by remember { mutableStateOf(false) }
    val content: @Composable () -> Unit = {
        val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
        controller.captureLayer = layer
        Box(
            Modifier.fillMaxWidth()
                // how much of the block is on screen decides which block runs `frame` effects (T-452)
                .onGloballyPositioned { c ->
                    val h = c.size.height
                    controller.visibleFraction = if (h <= 0) 0f else (c.boundsInWindow().height / h).coerceIn(0f, 1f)
                }
                .drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) },
        ) {
        Column(Modifier.fillMaxWidth().clipToBounds().animateContentSize()) {
            controller.consentRequest?.let { ConsentStrip(it) }
            if (controller.budgetBanner) BudgetBanner(controller)
            if (root != null) RenderNode(root, ctx.child()) else Placeholders.Of(PlaceholderKind.BAR)
            controller.chip?.let { Spacer(Modifier.size(6.dp)); ErrorChip(it) }
            if (!program.complete && root == null) Placeholders.Of(PlaceholderKind.TEXT)
        }
        com.echoflow.weave.compose.motion.ConfettiOverlay(controller.confetti, Modifier.matchParentSize())
        if (controller.framePaused) FramePausedScrim(Modifier.matchParentSize()) { controller.resumeFrames() }
        com.echoflow.weave.compose.components.Overlays.Host(ctx)
        }
    }
    // one live content tree at a time: while expanded, the inline slot shows a stand-in, so media
    // players and overlays aren't created twice
    val inline: @Composable () -> Unit = if (!expanded) content else {
        {
            Text("Open in full screen", Modifier.fillMaxWidth().padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    BlockChrome(controller, program.header.size, program.header.title, program.header.icon, modifier, onExpand = { expanded = true }, content = inline)
    val expandReq = controller.expandRequest
    LaunchedEffect(expandReq) { if (expandReq != null) { expanded = expandReq; controller.expandRequest = null } }
    if (expanded) FullScreen(controller, program.header.title, { expanded = false }, content)
}

/** 05 §7.1 chrome by `size`, upgraded with live AI pulse and 1-tap actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BlockChrome(
    controller: WeaveBlockController,
    size: String,
    title: String?,
    icon: String?,
    modifier: Modifier,
    onExpand: () -> Unit,
    content: @Composable () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var quickRemix by remember { mutableStateOf(false) }
    var showPinSheet by remember { mutableStateOf(false) }
    var kept by remember(controller) { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val loop = com.echoflow.weave.compose.LocalWeaveRuntime.current?.modelLoop as? com.echoflow.weave.runtime.ModelLoop
    val rt = com.echoflow.weave.compose.LocalWeaveRuntime.current
    val inLibrary = controller.messageId?.startsWith(com.echoflow.weave.runtime.WeaveRuntime.LIBRARY) == true
    val liveBusy = controller.aiActiveCount > 0 || controller.pendingNames.isNotEmpty()
    val complete = controller.program?.complete == true

    when (size) {
        "card", "full" -> OutlinedCard(
            modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.large,
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(TokenResolver.icon(icon ?: "widgets"), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title ?: "", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                AnimatedVisibility(visible = liveBusy, enter = fadeIn(), exit = fadeOut()) {
                    LiveStatusPill(if (controller.aiActiveCount > 0) "AI" else "Updating")
                }
                if (complete && loop != null) {
                    IconButton({ quickRemix = true }) { Icon(TokenResolver.icon("auto_fix_high"), "Tweak") }
                }
                if (complete && rt != null && !inLibrary) {
                    IconButton({ showPinSheet = true }) {
                        Icon(
                            TokenResolver.icon("widgets"),
                            "Pin as widget",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton({
                        rt.keep(controller, ctx)
                        kept = true
                        controller.flashChip("Kept in Made for you")
                    }) {
                        Icon(
                            TokenResolver.icon(if (kept) "bookmark_added" else "bookmark_add"),
                            if (kept) "Kept" else "Keep",
                            tint = if (kept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onExpand) { Icon(TokenResolver.icon("open_in_full"), "Expand") }
                Box {
                    IconButton({ menu = true }) { Icon(TokenResolver.icon("more_vert"), "Block menu") }
                    BlockMenu(controller, menu) { menu = false }
                }
            }
            if (size == "full") {
                Box(Modifier.fillMaxWidth().heightIn(max = 240.dp).clipToBounds().padding(horizontal = 16.dp)) {
                    content()
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.7f to androidx.compose.ui.graphics.Color.Transparent, 1f to MaterialTheme.colorScheme.surfaceContainerLow)))
                }
                Button(onExpand, Modifier.padding(16.dp)) { Text("Open app") }
            } else Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { content() }
        }
        else -> Column(
            modifier.fillMaxWidth().padding(vertical = 4.dp)
                .combinedClickable(onClick = {}, onLongClick = { menu = true }, indication = null, interactionSource = null),
        ) {
            content()
            if (complete || liveBusy) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    AnimatedVisibility(visible = liveBusy, enter = fadeIn(), exit = fadeOut()) {
                        LiveStatusPill(if (controller.aiActiveCount > 0) "AI" else "Updating")
                    }
                    Spacer(Modifier.weight(1f))
                    if (complete && loop != null) {
                        IconButton({ quickRemix = true }, Modifier.size(32.dp)) {
                            Icon(TokenResolver.icon("auto_fix_high"), "Tweak", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (complete && rt != null && !inLibrary) {
                        IconButton({ showPinSheet = true }, Modifier.size(32.dp)) {
                            Icon(TokenResolver.icon("widgets"), "Pin as widget", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (complete) {
                        IconButton(onExpand, Modifier.size(32.dp)) {
                            Icon(TokenResolver.icon("open_in_full"), "Expand", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box {
                            IconButton({ menu = true }, Modifier.size(32.dp)) {
                                Icon(TokenResolver.icon("more_horiz"), "Block menu", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            BlockMenu(controller, menu) { menu = false }
                        }
                    }
                }
            }
        }
    }

    if (quickRemix && loop != null) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { quickRemix = false },
            title = { Text("Tweak this block") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    text,
                    { text = it },
                    placeholder = { Text("Add voice input, dark chart, or a reset button…") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton({
                    if (text.isNotBlank()) loop.remix(controller, text.trim())
                    quickRemix = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton({ quickRemix = false }) { Text("Cancel") } },
        )
    }

    if (showPinSheet && rt != null) {
        val prog = controller.program
        val stateJson = remember(controller.version) {
            val s = controller.session
            if (prog != null && s != null) com.echoflow.weave.core.program.StateCodec.encodeState(prog, s.state) else "{}"
        }
        val initStyle = com.echoflow.weave.core.widget.WidgetStyle.fromId(prog?.header?.widgetStyle)
        com.echoflow.weave.widget.WidgetPinPreviewSheet(
            title = title ?: prog?.header?.title ?: "Widget",
            iconName = icon ?: prog?.header?.icon ?: "widgets",
            source = controller.source(),
            stateJson = stateJson,
            initialStyle = initStyle,
            onDismiss = { showPinSheet = false },
            onConfirmPin = { chosenStyle, allowRefresh ->
                val libId = rt.keep(controller, ctx)
                if (libId != null) {
                    com.echoflow.weave.widget.WeaveWidgets.setStyle(ctx, libId, chosenStyle)
                    val granted = if (allowRefresh) {
                        com.echoflow.weave.widget.WeaveWidgets.requestedBackgroundTools(controller.source())
                    } else emptySet()
                    com.echoflow.weave.widget.WeaveWidgets.setConsent(ctx, libId, granted)
                    com.echoflow.weave.widget.WeaveWidgets.requestPin(ctx, libId)
                    kept = true
                    controller.flashChip("Widget ready (${chosenStyle.label})")
                }
                showPinSheet = false
            },
        )
    }
}

/** Pulsing expressive dot-orb badge shown while `!ai` or `!ask` is running inside a block. */
@Composable
private fun LiveStatusPill(label: String) {
    val reduced = com.echoflow.ui.theme.rememberReducedMotion()
    val scale = if (reduced) 1f else {
        val pulse = rememberInfiniteTransition(label = "live-dot")
        pulse.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "dot-scale",
        ).value
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.padding(end = 4.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(7.dp).scale(scale).background(MaterialTheme.colorScheme.primary, CircleShape))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** 05 §8.7: "This block wants to …" with Allow once / Always for this block / No. */
@Composable
private fun ConsentStrip(req: WeaveBlockController.ConsentRequest) {
    Surface(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(TokenResolver.icon("shield"), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text("This block wants to ${req.text}", style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ req.answer(false, false) }) { Text("No") }
                TextButton({ req.answer(true, true) }) { Text("Always for this block") }
                TextButton({ req.answer(true, false) }) { Text("Allow once") }
            }
        }
    }
}

/** 05 §8.4: the hourly budget for hidden requests ran out. */
@Composable
private fun BudgetBanner(controller: WeaveBlockController) {
    Surface(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(12.dp)) {
            Text("This block has updated 20 times this hour. Keep updating?", style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ controller.modelStopped = true; controller.budgetBanner = false }) { Text("Stop") }
                TextButton({ controller.extraBudget += 20; controller.budgetBanner = false }) { Text("Keep updating") }
            }
        }
    }
}

/** 05 §7.2. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BlockMenu(controller: WeaveBlockController, open: Boolean, onDismiss: () -> Unit) {
    var source by remember { mutableStateOf(false) }
    var inspector by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var versions by remember { mutableStateOf<List<WeaveVersionRow>?>(null) }
    var remix by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val loop = com.echoflow.weave.compose.LocalWeaveRuntime.current?.modelLoop as? com.echoflow.weave.runtime.ModelLoop
    DropdownMenu(open, onDismiss) {
        DropdownMenuItem({ Text("Undo") }, { controller.undo(); onDismiss() }, enabled = controller.canUndo, leadingIcon = { Icon(TokenResolver.icon("undo"), null) })
        if (controller.canRedo) DropdownMenuItem({ Text("Redo") }, { controller.redo(); onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("redo"), null) })
        DropdownMenuItem({ Text("Inspect & time-travel") }, { inspector = true; onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("tune"), null) })
        if (controller.blockVersion > 1) DropdownMenuItem({ Text("Versions") }, { scope.launch { versions = controller.versions() }; onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("history"), null) })
        if (loop != null) {
            DropdownMenuItem({ Text("Change this block…") }, { remix = true; onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("auto_fix_high"), null) })
            DropdownMenuItem({ Text("Regenerate") }, { loop.regen(controller); onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("refresh"), null) })
        }
        DropdownMenuItem({ Text("Permissions") }, { controller.revokeConsents(); controller.flashChip("Permissions reset"); onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("shield"), null) })
        DropdownMenuItem({ Text("View source") }, { source = true; onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("code"), null) })
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val rt = com.echoflow.weave.compose.LocalWeaveRuntime.current
        if (rt != null && controller.messageId?.startsWith(com.echoflow.weave.runtime.WeaveRuntime.LIBRARY) != true) {
            DropdownMenuItem({ Text("Keep in Library") }, { rt.keep(controller, ctx); controller.flashChip("Kept in Library"); onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("bookmark_add"), null) })
        }
        DropdownMenuItem({ Text("Share as image") }, {
            onDismiss()
            val layer = controller.captureLayer
            if (layer != null) scope.launch { runCatching { WeaveShare.image(ctx, controller, layer.toImageBitmap().asAndroidBitmap()) } }
        }, leadingIcon = { Icon(TokenResolver.icon("image"), null) })
        DropdownMenuItem({ Text("Share as .weave") }, { onDismiss(); WeaveShare.weaveFile(ctx, controller) }, leadingIcon = { Icon(TokenResolver.icon("share"), null) })
        DropdownMenuItem({ Text("Copy as text") }, { controller.hostEffect("copy", listOf(com.echoflow.weave.core.eval.WStr(controller.plainText()))); onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("content_copy"), null) })
        DropdownMenuItem({ Text("Show as plain text") }, { controller.showPlain(true); onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("notes"), null) })
        DropdownMenuItem({ Text("Reset") }, { confirmReset = true; onDismiss() }, leadingIcon = { Icon(TokenResolver.icon("restart_alt"), null) })
    }
    if (inspector) WeaveInspectorSheet(controller = controller, onDismiss = { inspector = false })
    if (source) ModalBottomSheet({ source = false }) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            Text("Source", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(8.dp))
            SelectionContainer { Text(controller.source(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
            TextButton({ controller.hostEffect("copy", listOf(com.echoflow.weave.core.eval.WStr(controller.source()))) }) { Text("Copy") }
        }
    }
    if (remix && loop != null) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { remix = false },
            title = { Text("Change this block") },
            text = { androidx.compose.material3.OutlinedTextField(text, { text = it }, placeholder = { Text("Add a chart of the yearly totals…") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ if (text.isNotBlank()) loop.remix(controller, text.trim()); remix = false }) { Text("Change") } },
            dismissButton = { TextButton({ remix = false }) { Text("Cancel") } },
        )
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset this block?") },
        text = { Text("Every value goes back to how it started.") },
        confirmButton = { TextButton({ controller.resetAll(); confirmReset = false }) { Text("Reset") } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Cancel") } },
    )
    versions?.let { list ->
        ModalBottomSheet({ versions = null }) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Versions", style = MaterialTheme.typography.titleMedium)
                list.asReversed().forEach { v ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Version ${v.version}", style = MaterialTheme.typography.bodyLarge)
                            Text(v.cause, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (v.version != controller.blockVersion) TextButton({ scope.launch { controller.restoreVersion(v.source) }; versions = null }) { Text("Restore") }
                    }
                }
            }
        }
    }
}

/** 05 §7.3: full-screen native app shell with a collapsible floating Co-Pilot pill. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreen(controller: WeaveBlockController, title: String?, onClose: () -> Unit, content: @Composable () -> Unit) {
    val loop = com.echoflow.weave.compose.LocalWeaveRuntime.current?.modelLoop as? com.echoflow.weave.runtime.ModelLoop
    val say = com.echoflow.weave.compose.LocalWeaveSay.current
    var menuOpen by remember { mutableStateOf(false) }
    var copilotExpanded by remember { mutableStateOf(false) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title ?: "App", maxLines = 1)
                        if (controller.aiActiveCount > 0 || controller.pendingNames.isNotEmpty()) {
                            LiveStatusPill(if (controller.aiActiveCount > 0) "AI" else "Updating")
                        }
                    }
                },
                navigationIcon = { IconButton(onClose) { Icon(TokenResolver.icon("arrow_back"), "Back") } },
                actions = {
                    if (controller.canUndo) {
                        IconButton({ controller.undo() }) { Icon(TokenResolver.icon("undo"), "Undo") }
                    }
                    Box {
                        IconButton({ menuOpen = true }) { Icon(TokenResolver.icon("more_vert"), "Menu") }
                        BlockMenu(controller, menuOpen) { menuOpen = false }
                    }
                },
            )
        }, bottomBar = {
            if (loop != null) {
                var text by remember { mutableStateOf("") }
                var toChat by remember { mutableStateOf(false) }
                AnimatedContent(
                    targetState = copilotExpanded,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "copilot-pill",
                ) { expanded ->
                    if (!expanded) {
                        Box(Modifier.fillMaxWidth().padding(bottom = 12.dp, top = 4.dp), contentAlignment = Alignment.Center) {
                            Surface(
                                onClick = { copilotExpanded = true },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 3.dp,
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(TokenResolver.icon("auto_fix_high"), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("Tweak this app…", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    } else {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(12.dp).androidxImePadding()) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    androidx.compose.material3.FilterChip(toChat, { toChat = !toChat }, { Text("Send to chat") })
                                    IconButton({ copilotExpanded = false }) { Icon(TokenResolver.icon("close"), "Hide") }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(if (toChat) "Message" else "Change this…") }, maxLines = 4)
                                    IconButton({
                                        val t = text.trim()
                                        if (t.isNotEmpty()) {
                                            if (toChat) { say?.invoke(t + "\n\n" + com.echoflow.weave.core.program.StateCodec.encode(com.echoflow.weave.core.eval.WRec(LinkedHashMap(controller.session?.state ?: emptyMap())))); onClose() }
                                            else loop.remix(controller, t)
                                            text = ""
                                            copilotExpanded = false
                                        }
                                    }) { Icon(TokenResolver.icon("send"), "Send") }
                                }
                            }
                        }
                    }
                }
            }
        }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) { content() }
        }
    }
}

private fun Modifier.androidxImePadding() = this.imePadding()

/** 05 §5.2: an edit fence renders as a chip and applies once when it closes. */
@Composable
private fun EditChip(runtime: WeaveRuntime, chatId: String?, messageId: String?, target: String, block: MarkdownExtensionBlock, modifier: Modifier, onNoTarget: () -> Unit = {}) {
    var outcome by remember { mutableStateOf<WeaveRuntime.EditOutcome?>(null) }
    // chatId is null while the reply streams and arrives when it is saved
    LaunchedEffect(block.complete, messageId, chatId) {
        if (block.complete && chatId != null && messageId != null && target.isNotEmpty()) {
            outcome = runtime.applyEdit(chatId, target, block.body, messageId, block.key)
            if (outcome == WeaveRuntime.EditOutcome.NoTarget && WeaveRuntime.validBlockId(target)) onNoTarget()
        }
    }
    val text = when (val o = outcome) {
        is WeaveRuntime.EditOutcome.Applied -> "Updated ${o.title}"
        is WeaveRuntime.EditOutcome.Rejected -> "Couldn't update ${o.title}"
        WeaveRuntime.EditOutcome.NoTarget -> "Couldn't find the block to update"
        null -> if (block.complete) "Updating…" else "Updating $target…"
    }
    Surface(modifier.padding(vertical = 4.dp), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(TokenResolver.icon("edit"), null, Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** 01 §15.4: a simulation that ran over its frame budget waits for a tap (T-453). */
@Composable
private fun FramePausedScrim(modifier: Modifier, onResume: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.background(scheme.scrim.copy(alpha = 0.32f)).clickable(onClickLabel = "Resume", onClick = onResume),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.inverseSurface, contentColor = scheme.inverseOnSurface) {
            Text("Paused — tap to resume", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}
