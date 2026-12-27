package com.echoflow.weave.compose.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.echoflow.weave.compose.render.RenderCtx
import com.echoflow.weave.compose.render.RenderNode
import com.echoflow.weave.compose.render.bool
import com.echoflow.weave.compose.render.list
import com.echoflow.weave.compose.render.num
import com.echoflow.weave.compose.render.str
import com.echoflow.weave.compose.render.word
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.WImage
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WStr
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/** Tactile mobile-first inputs & navigation: `Knob`, `NavBar`, `VoiceInput`, `PhotoPick`. */
object DynamicInputs {

    /**
     * `Knob($value, min, max, step?, label?, format?, suffix?, detents, size)`:
     * Rotary dial drawn natively in Compose Canvas with drag sensitivity and haptic detent ticks.
     */
    @Composable
    fun KnobR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val scheme = MaterialTheme.colorScheme
        val view = LocalView.current
        val min = node.num("min") ?: 0.0
        val max = (node.num("max") ?: 100.0).coerceAtLeast(min + 1e-6)
        val step = node.num("step")?.takeIf { it > 0.0 }
        val detents = node.bool("detents", default = true)
        val disabled = node.bool("disabled")
        val place = node.places["value"]
        val current = (node.num("value") ?: min).coerceIn(min, max)
        val diameter = when (node.word("size")) {
            "s" -> 76.dp
            "l" -> 124.dp
            else -> 98.dp
        }
        val label = node.str("label")
        val suffix = node.str("suffix").orEmpty()
        val formatted = ctx.fmt(WNum.of(current), node.str("format")) + suffix
        val accent = TokenResolver.tone(node.word("tone") ?: "primary", "high", scheme, ctx.dark)?.container ?: scheme.primary
        val track = scheme.surfaceContainerHighest
        val dialFace = scheme.surfaceContainerHigh
        val tickColor = scheme.outlineVariant

        var liveVal by remember(node.key) { mutableDoubleStateOf(current) }
        liveVal = current
        var isDragging by remember(node.key) { androidx.compose.runtime.mutableStateOf(false) }

        val fraction = ((current - min) / (max - min)).toFloat().coerceIn(0f, 1f)

        val stepCount = if (step != null && step > 0.0) ((max - min) / step).toInt().coerceIn(0, 100) else 0
        fun snapValue(raw: Double): Double {
            val clamped = raw.coerceIn(min, max)
            return if (step != null) {
                (round((clamped - min) / step) * step + min).coerceIn(min, max)
            } else {
                round(clamped * 1000.0) / 1000.0
            }
        }

        Column(
            modifier.semantics {
                contentDescription = "${label ?: "Dial"}: $formatted"
                progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), min.toFloat()..max.toFloat(), stepCount)
                if (!disabled && place != null) {
                    setProgress { target ->
                        val snapped = snapValue(target.toDouble())
                        if (snapped != liveVal) {
                            liveVal = snapped
                            ctx.controller.input(place, WNum.of(snapped), node.args["onChange"])
                            true
                        } else false
                    }
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(diameter)
                    .pointerInput(place, min, max, step, disabled) {
                        if (place == null || disabled) return@pointerInput
                        var lastDetent = Double.NaN
                        var rawDragVal = liveVal
                        detectDragGestures(
                            onDragStart = {
                                isDragging = true
                                rawDragVal = liveVal
                                lastDetent = liveVal
                            },
                            onDragEnd = { isDragging = false; ctx.controller.endDrag() },
                            onDragCancel = { isDragging = false; ctx.controller.endDrag() },
                        ) { change, drag ->
                            change.consume()
                            val delta = (-drag.y + drag.x * 0.6f) / (size.height * 1.4f)
                            // Accumulate unsnapped drag so slow drags below half a step smoothly reach the next detent
                            rawDragVal = (rawDragVal + delta * (max - min)).coerceIn(min, max)
                            val snapped = snapValue(rawDragVal)
                            if (snapped != liveVal) {
                                liveVal = snapped
                                if (detents && step != null && snapped != lastDetent) {
                                    lastDetent = snapped
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                ctx.controller.input(place, WNum.of(snapped), node.args["onChange"], drag = true)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(diameter)) {
                    val strokePx = (size.minDimension * 0.085f).coerceIn(5.dp.toPx(), 10.dp.toPx())
                    val inset = strokePx + 6.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)

                    // Perimeter detent ticks
                    val tickCount = 15
                    val outerR = size.minDimension / 2f - 1.dp.toPx()
                    val innerR = outerR - 4.dp.toPx()
                    for (i in 0 until tickCount) {
                        val f = i.toFloat() / (tickCount - 1)
                        val deg = 135f + f * 270f
                        val rad = Math.toRadians(deg.toDouble())
                        val p1 = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat())
                        val p2 = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat())
                        drawLine(if (f <= fraction) accent else tickColor, p1, p2, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    }

                    // Background track & active value sweep
                    drawArc(track, startAngle = 135f, sweepAngle = 270f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                    if (fraction > 0f) {
                        drawArc(accent, startAngle = 135f, sweepAngle = 270f * fraction, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                    }

                    // Inner tactile dial cap + rotating pointer dot
                    val capRadius = (arcSize.minDimension / 2f - strokePx * 0.85f).coerceAtLeast(14.dp.toPx())
                    drawCircle(dialFace, radius = capRadius, center = center)
                    val angleRad = Math.toRadians((135.0 + 270.0 * fraction))
                    val pointerR = capRadius * 0.62f
                    val dotPos = Offset(center.x + (pointerR * cos(angleRad)).toFloat(), center.y + (pointerR * sin(angleRad)).toFloat())
                    if (isDragging) {
                        drawCircle(accent.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = dotPos)
                    }
                    drawCircle(accent, radius = 3.5.dp.toPx(), center = dotPos)
                }
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
            }
            if (!label.isNullOrBlank()) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
    }

    /**
     * `NavBar($index, labels: [...], icons: [...]) [pages]`:
     * Bottom navigation bar for multi-screen full-screen mini-apps.
     */
    @Composable
    fun NavBarR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val labels = node.list("labels")?.map { ctx.fmt(it) }.orEmpty()
        val icons = node.list("icons")?.map { ctx.fmt(it) }.orEmpty()
        val count = minOf(labels.size, node.children.size)
        if (count == 0) return
        val selected = (node.num("index")?.toInt() ?: 0).coerceIn(0, count - 1)
        val disabled = node.bool("disabled")
        val place = node.places["index"]

        Column(modifier.fillMaxWidth()) {
            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "weave-navbar-page",
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) { page ->
                node.children.getOrNull(page)?.let { RenderNode(it, ctx.child()) }
            }
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                for (i in 0 until count) {
                    val iconName = icons.getOrNull(i) ?: "circle"
                    NavigationBarItem(
                        selected = i == selected,
                        enabled = !disabled,
                        onClick = {
                            if (!disabled && place != null) {
                                ctx.controller.input(place, WNum.of(i), node.args["onChange"])
                            }
                        },
                        icon = { Icon(TokenResolver.icon(iconName), contentDescription = labels[i]) },
                        label = { Text(labels[i], maxLines = 1) },
                    )
                }
            }
        }
    }

    /**
     * `VoiceInput($value, label = "Speak", lang?, onDone?)`:
     * Launches Android speech recognition and writes the recognized transcript into `$value`.
     */
    @Composable
    fun VoiceInputR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val label = node.str("label") ?: "Speak"
        val lang = node.str("lang")
        val disabled = node.bool("disabled")
        val place = node.places["value"]
        val current = ctx.fmt(node.args["value"])
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && place != null) {
                val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
                if (!spoken.isNullOrEmpty()) {
                    ctx.controller.input(place, WStr(spoken), node.args["onChange"])
                    node.args["onDone"]?.let { ctx.fire(it, WStr(spoken)) }
                }
            }
        }
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalButton(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        if (!lang.isNullOrBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, label)
                    }
                    runCatching { launcher.launch(intent) }.onFailure {
                        ctx.controller.flashChip("Voice input isn't available on this device")
                    }
                },
                enabled = !disabled && place != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(TokenResolver.icon("mic"), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(label)
            }
            if (current.isNotBlank() && current != "—") {
                Text(current, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    /**
     * `PhotoPick($value, label = "Add photo", camera = true, onPick?)`:
     * Picks an image via Android Photo Picker and writes a `WImage` into `$value` for `!ai(..., image:)`.
     */
    @Composable
    fun PhotoPickR(node: WNode, ctx: RenderCtx, modifier: Modifier) {
        val context = LocalContext.current
        val label = node.str("label") ?: "Add photo"
        val allowCamera = node.bool("camera", default = true)
        val disabled = node.bool("disabled")
        val place = node.places["value"]
        val uri = when (val v = node.args["value"]) {
            is WImage -> v.uri
            is WStr -> v.v.takeIf { it.isNotBlank() }
            else -> null
        }
        var pendingCameraPath by remember(node.key) { androidx.compose.runtime.mutableStateOf<String?>(null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
            if (picked != null && place != null) {
                val img = WImage(picked.toString(), 1024, 1024)
                ctx.controller.input(place, img, node.args["onChange"])
                node.args["onPick"]?.let { ctx.fire(it, img) }
            }
        }
        val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val path = pendingCameraPath
            pendingCameraPath = null
            if (saved && path != null && place != null) {
                val img = WImage(path, 1024, 1024)
                ctx.controller.input(place, img, node.args["onChange"])
                node.args["onPick"]?.let { ctx.fire(it, img) }
            }
        }
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            .onFailure { ctx.controller.flashChip("Photo picker unavailable") }
                    },
                    enabled = !disabled && place != null,
                ) {
                    Icon(TokenResolver.icon("photo_library"), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(label)
                }
                if (allowCamera) {
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                val dir = java.io.File(context.cacheDir, "weave_camera").apply { mkdirs() }
                                val file = java.io.File(dir, "snap_${System.currentTimeMillis()}.jpg")
                                val fileUri = androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file,
                                )
                                pendingCameraPath = file.absolutePath
                                cameraLauncher.launch(fileUri)
                            }.onFailure {
                                pendingCameraPath = null
                                ctx.controller.flashChip("Camera unavailable")
                            }
                        },
                        enabled = !disabled && place != null,
                    ) {
                        Icon(TokenResolver.icon("photo_camera"), contentDescription = "Take photo", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera")
                    }
                }
                if (uri != null && place != null && !disabled) {
                    TextButton(onClick = { ctx.controller.input(place, WNull, node.args["onChange"]) }) {
                        Text("Clear")
                    }
                }
            }
            if (uri != null) {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = uri,
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(148.dp).clip(MaterialTheme.shapes.medium),
                    )
                }
            }
        }
    }
}
