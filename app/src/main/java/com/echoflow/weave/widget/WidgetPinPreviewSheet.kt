package com.echoflow.weave.widget

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetProfile.W
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle

/**
 * 1-tap Widget Studio bottom sheet with live interactive style (`Glass / OLED / Dot / Editorial / Adaptive`)
 * and responsive size (`2×2 / 4×2 / 2×4 / 4×4`) preview directly over a simulated wallpaper backdrop.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPinPreviewSheet(
    title: String,
    iconName: String,
    source: String,
    stateJson: String,
    initialStyle: WidgetStyle,
    onDismiss: () -> Unit,
    onConfirmPin: (style: WidgetStyle, allowBackgroundRefresh: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var selectedStyle by remember { mutableStateOf(initialStyle) }
    var selectedSize by remember { mutableStateOf(WidgetSizeClass.WIDE) }
    val requestedTools = remember(source) { WeaveWidgets.requestedBackgroundTools(source) }
    val hasBackgroundCapabilities = requestedTools.isNotEmpty()
    var allowRefresh by remember { mutableStateOf(false) }

    val palette = remember(selectedStyle, context) {
        WidgetStyleTokens.resolve(context, selectedStyle)
    }

    val previewTree = remember(source, stateJson, selectedSize) {
        runCatching {
            val program = Compiler.compile(source, BuiltinCatalog)
            val session = Session(program, EvalContext(widgetSize = selectedSize.id))
            session.restore(StateCodec.decodeState(program, stateJson))
            WidgetProfile.fitSession(session, selectedSize)
        }.getOrNull()
    }

    val backdropBmp = remember(palette, selectedSize, density) {
        WidgetStyleTokens.shellBackdrop(
            palette,
            (selectedSize.widthDp * density).toInt(),
            (selectedSize.heightDp * density).toInt(),
            density,
        ).asImageBitmap()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text("Pin as Widget", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${selectedStyle.label} · ${selectedStyle.tagline}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Live wallpaper backdrop stage showing the exact non-M3 widget aesthetic
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1A2238), Color(0xFF2B1E3E), Color(0xFF112A36)),
                        ),
                    )
                    .padding(vertical = 18.dp, horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                val previewW = when (selectedSize) {
                    WidgetSizeClass.SMALL, WidgetSizeClass.TALL -> 172.dp
                    WidgetSizeClass.WIDE, WidgetSizeClass.LARGE -> 304.dp
                }
                val previewH = when (selectedSize) {
                    WidgetSizeClass.SMALL, WidgetSizeClass.WIDE -> 168.dp
                    WidgetSizeClass.TALL, WidgetSizeClass.LARGE -> 236.dp
                }

                Box(
                    modifier = Modifier
                        .width(previewW)
                        .heightIn(min = previewH, max = previewH)
                        .clip(RoundedCornerShape(palette.cornerDp.dp)),
                ) {
                    Image(
                        bitmap = backdropBmp,
                        contentDescription = "Widget preview shell",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.matchParentSize(),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                TokenResolver.icon(iconName),
                                contentDescription = null,
                                tint = Color(palette.accent),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (palette.useUppercaseHeaders) title.uppercase() else title,
                                color = Color(palette.textMuted),
                                fontSize = if (palette.useUppercaseHeaders) 10.sp else 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (previewTree != null) {
                            PreviewWidgetNode(previewTree, palette, selectedSize)
                        }
                    }
                }
            }

            // 5 Modern Non-M3 Style Picker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WidgetStyle.entries.forEach { st ->
                    FilterChip(
                        selected = selectedStyle == st,
                        onClick = { selectedStyle = st },
                        label = { Text(st.label) },
                    )
                }
            }

            // 4 Responsive Size Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WidgetSizeClass.entries.forEach { sc ->
                    FilterChip(
                        selected = selectedSize == sc,
                        onClick = { selectedSize = sc },
                        label = { Text(sc.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (hasBackgroundCapabilities) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Live background refresh", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Allow scheduled web fetches & AI briefings while pinned",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = allowRefresh, onCheckedChange = { allowRefresh = it })
                }
            }

            Button(
                onClick = { onConfirmPin(selectedStyle, hasBackgroundCapabilities && allowRefresh) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Add to Home Screen", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PreviewWidgetNode(w: W, p: WidgetPalette, sizeClass: WidgetSizeClass) {
    when (w) {
        is WidgetProfile.Stack -> {
            val mod = if (w.card) {
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(p.tileCornerDp.dp))
                    .background(Color(p.tileBg))
                    .border(1.dp, Color(p.tileBorder), RoundedCornerShape(p.tileCornerDp.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp)
            } else Modifier.fillMaxWidth()
            when (w.dir) {
                WidgetProfile.Dir.COLUMN -> Column(mod, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    w.children.take(5).forEach { PreviewWidgetNode(it, p, sizeClass) }
                }
                WidgetProfile.Dir.ROW -> Row(mod, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    w.children.take(3).forEach { Box(Modifier.weight(1f, fill = false)) { PreviewWidgetNode(it, p, sizeClass) } }
                }
                WidgetProfile.Dir.BOX -> Box(mod) {
                    w.children.firstOrNull()?.let { PreviewWidgetNode(it, p, sizeClass) }
                }
            }
        }
        is WidgetProfile.Label -> Text(
            text = w.text,
            color = w.tone?.let { Color(p.toneColor(it)) } ?: Color(if (w.style == WidgetProfile.Style.CAPTION) p.textMuted else p.textPrimary),
            fontSize = when (w.style) { WidgetProfile.Style.TITLE -> 14.sp; WidgetProfile.Style.CAPTION -> 10.5.sp; else -> 12.sp },
            fontWeight = if (w.style == WidgetProfile.Style.TITLE) FontWeight.Bold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        is WidgetProfile.Metric -> Column(
            Modifier
                .clip(RoundedCornerShape(p.tileCornerDp.dp))
                .background(Color(p.tileBg))
                .padding(horizontal = 9.dp, vertical = 6.dp),
        ) {
            Text(if (p.useUppercaseHeaders) w.label.uppercase() else w.label, color = Color(p.textMuted), fontSize = 9.5.sp, maxLines = 1)
            Text(w.value, color = Color(w.tone?.let { p.toneColor(it) } ?: p.textPrimary), fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        is WidgetProfile.Bar -> LinearProgressIndicator(
            progress = { w.fraction },
            color = Color(p.toneColor(w.tone)),
            trackColor = Color(p.tileBg),
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
        )
        is WidgetProfile.ChartCard -> {
            val bmp = remember(w, p) { WidgetBitmaps.chart(w.kind, w.values, p, w.tone, 420, 120).asImageBitmap() }
            Image(bmp, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(10.dp)))
        }
        is WidgetProfile.GaugeCard -> {
            val bmp = remember(w, p) { WidgetBitmaps.gauge(w.fraction, w.valueText, w.label, p, w.tone, 180).asImageBitmap() }
            Image(bmp, null, modifier = Modifier.size(64.dp))
        }
        is WidgetProfile.HeatGrid -> {
            val bmp = remember(w, p) { WidgetBitmaps.heatcal(w.values, p, w.tone, 360, 110).asImageBitmap() }
            Image(bmp, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxWidth().height(44.dp))
        }
        is WidgetProfile.CanvasCard -> {
            val bmp = remember(w, p) { WidgetBitmaps.canvasSnapshot(w.scene, p, 360, 180).asImageBitmap() }
            Image(bmp, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(10.dp)))
        }
        is WidgetProfile.Tap -> Box(
            Modifier
                .clip(CircleShape)
                .background(Color(if (w.tone != null) p.toneColor(w.tone) else p.pillBg))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(w.label, color = Color(p.pillFg), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        is WidgetProfile.CheckItem -> Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(p.tileBg))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier.size(14.dp).clip(CircleShape).background(Color(if (w.checked) p.accent else p.shellBorder)),
            )
            Text(w.label, color = Color(p.textPrimary), fontSize = 11.5.sp, maxLines = 1)
        }
        is WidgetProfile.StepControl -> Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(p.tileBg))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("−", color = Color(p.textPrimary), fontWeight = FontWeight.Bold)
            Text(w.valueText, color = Color(p.textPrimary), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            Text("+", color = Color(p.accent), fontWeight = FontWeight.Bold)
        }
        is WidgetProfile.QuickInput -> Box(
            Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(Color(p.accentSoft))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(w.placeholder, color = Color(p.textPrimary), fontSize = 11.sp, maxLines = 1)
        }
        is WidgetProfile.PagerDeck -> w.pages.getOrNull(w.initialIndex.coerceIn(0, (w.pages.lastIndex).coerceAtLeast(0)))?.let { PreviewWidgetNode(it, p, sizeClass) }
        is WidgetProfile.Items -> Column {
            w.lines.take(3).forEach { Text("• $it", color = Color(p.textPrimary), fontSize = 11.sp, maxLines = 1) }
        }
        is WidgetProfile.ClockCard -> {
            val bmp = remember(w, p) { WidgetBitmaps.clock(w.epochMs, p, 160, w.zoneId).asImageBitmap() }
            Image(bmp, w.label ?: "Clock", modifier = Modifier.size(64.dp))
        }
        is WidgetProfile.ShapeCard -> {
            val bmp = remember(w, p) { WidgetBitmaps.shape(w.shape, p, w.tone, w.label, 120).asImageBitmap() }
            Image(bmp, w.label, modifier = Modifier.size(48.dp))
        }
        is WidgetProfile.Spark -> {
            val bmp = remember(w) { WidgetBitmaps.spark(w.values, 260, 64, 4f).asImageBitmap() }
            Image(bmp, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxWidth().height(28.dp))
        }
        is WidgetProfile.Glyph -> Icon(
            TokenResolver.icon(w.name),
            contentDescription = null,
            tint = Color(p.toneColor(w.tone)),
            modifier = Modifier.size(20.dp),
        )
        is WidgetProfile.IconTap -> Box(
            Modifier.size(30.dp).clip(CircleShape).background(Color(p.tileBg)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(TokenResolver.icon(w.icon), contentDescription = w.label, tint = Color(p.toneColor(w.tone)), modifier = Modifier.size(16.dp))
        }
        WidgetProfile.Open -> Text("Open in EchoFlow →", color = Color(p.accent), fontSize = 11.sp, fontWeight = FontWeight.Medium)
        else -> Spacer(Modifier.height(2.dp))
    }
}
