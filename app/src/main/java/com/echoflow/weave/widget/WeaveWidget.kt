package com.echoflow.weave.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.echoflow.data.AppDatabase
import com.echoflow.data.SettingsRepository
import com.echoflow.ui.theme.paletteSchemes
import com.echoflow.weave.compose.tokens.TokenResolver
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.truthy
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetProfile.W
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle
import kotlinx.coroutines.sync.withLock

/** Per-size pre-rendered snapshot inside [WidgetModel] for Glance `SizeMode.Responsive`. */
data class WidgetSizeVariant(
    val sizeClass: WidgetSizeClass,
    val tree: W,
    val shellBackdrop: Bitmap,
    val bitmaps: Map<W, Bitmap>,
)

/** What one modern home-screen widget shows, loaded before Glance composes it. */
data class WidgetModel(
    val libraryId: String?,
    val status: Status,
    val title: String = "",
    val icon: Bitmap? = null,
    val tree: W? = null,
    val bitmaps: Map<W, Bitmap> = emptyMap(),
    val colors: ColorProviders? = null,
    val style: WidgetStyle = WidgetStyle.GLASS,
    val palette: WidgetPalette? = null,
    val variants: Map<WidgetSizeClass, WidgetSizeVariant> = emptyMap(),
    val pagerIndices: Map<String, Int> = emptyMap(),
    val canRefresh: Boolean = false,
    val lastRefreshedAt: Long = 0L,
) {
    enum class Status { EMPTY, REMOVED, BROKEN, READY }

    companion object {
        suspend fun load(context: Context, appWidgetId: Int): WidgetModel {
            val colors = WidgetTheme.colors(context)
            val libraryId = WeaveWidgets.libraryIdFor(context, appWidgetId)
                ?: return WidgetModel(null, Status.EMPTY, colors = colors)
            val row = AppDatabase.getDatabase(context).weaveLibraryDao().get(libraryId)
                ?: return WidgetModel(libraryId, Status.REMOVED, colors = colors)

            val queryCache = WeaveWidgets.queryCache(context, libraryId).fields
            val (program, baseSession) = runCatching {
                WidgetRefresh.session(row, queryCache, widgetSize = WidgetSizeClass.LARGE.id)
            }.getOrNull() ?: return WidgetModel(libraryId, Status.BROKEN, row.title, colors = colors)

            val style = WeaveWidgets.styleFor(context, libraryId, program.header.widgetStyle)
            val palette = WidgetStyleTokens.resolve(context, style)
            val density = context.resources.displayMetrics.density

            val responsive = row.source.contains("widgetSize") || "widget" in program.bindings
            val variants = LinkedHashMap<WidgetSizeClass, WidgetSizeVariant>()
            val pagerIndices = LinkedHashMap<String, Int>()

            suspend fun buildVariant(sc: WidgetSizeClass, reuseTree: W?): WidgetSizeVariant {
                val tree = reuseTree ?: run {
                    val (_, s) = WidgetRefresh.session(row, queryCache, widgetSize = sc.id)
                    WidgetProfile.fitSession(s, sc)
                } ?: WidgetProfile.Stack(WidgetProfile.Dir.COLUMN, emptyList())

                val bmps = LinkedHashMap<W, Bitmap>()
                var images = 0
                val chartW = ((sc.widthDp - 28) * density).toInt().coerceAtLeast(120)
                val chartH = (if (sc == WidgetSizeClass.SMALL) 54 else 76).let { (it * density).toInt() }
                val gaugeSz = (if (sc == WidgetSizeClass.SMALL) 72 else 94).let { (it * density).toInt() }

                suspend fun walk(w: W) {
                    when (w) {
                        is WidgetProfile.Stack -> w.children.forEach { walk(it) }
                        is WidgetProfile.PagerDeck -> {
                            pagerIndices[w.key] = WeaveWidgets.pagerIndex(context, libraryId, w.key)
                            w.pages.forEach { walk(it) }
                        }
                        is WidgetProfile.Glyph -> bmps.getOrPut(w) { WidgetBitmaps.glyph(TokenResolver.icon(w.name), (22 * density).toInt()) }
                        is WidgetProfile.IconTap -> bmps.getOrPut(w) { WidgetBitmaps.glyph(TokenResolver.icon(w.icon), (20 * density).toInt()) }
                        is WidgetProfile.Spark -> bmps.getOrPut(w) { WidgetBitmaps.spark(w.values, chartW, (34 * density).toInt(), 2.2f * density) }
                        is WidgetProfile.ChartCard -> bmps.getOrPut(w) { WidgetBitmaps.chart(w.kind, w.values, palette, w.tone, chartW, chartH) }
                        is WidgetProfile.GaugeCard -> bmps.getOrPut(w) { WidgetBitmaps.gauge(w.fraction, w.valueText, w.label, palette, w.tone, gaugeSz) }
                        is WidgetProfile.HeatGrid -> bmps.getOrPut(w) { WidgetBitmaps.heatcal(w.values, palette, w.tone, chartW, (56 * density).toInt()) }
                        is WidgetProfile.CanvasCard -> bmps.getOrPut(w) { WidgetBitmaps.canvasSnapshot(w.scene, palette, chartW, (chartH * 1.4f).toInt()) }
                        is WidgetProfile.ClockCard -> bmps.getOrPut(w) { WidgetBitmaps.clock(w.epochMs, palette, gaugeSz, w.zoneId) }
                        is WidgetProfile.ShapeCard -> bmps.getOrPut(w) { WidgetBitmaps.shape(w.shape, palette, w.tone, w.label, (68 * density).toInt()) }
                        is WidgetProfile.Picture -> if (w !in bmps && images < WidgetBitmaps.MAX_IMAGES) {
                            images++
                            WidgetBitmaps.image(w.url)?.let { bmps[w] = it }
                        }
                        else -> Unit
                    }
                }
                walk(tree)
                val shell = WidgetStyleTokens.shellBackdrop(palette, (sc.widthDp * density).toInt(), (sc.heightDp * density).toInt(), density)
                return WidgetSizeVariant(sc, tree, shell, bmps)
            }

            val defaultTree = WidgetProfile.fitSession(baseSession, WidgetSizeClass.LARGE)
                ?: return WidgetModel(libraryId, Status.BROKEN, row.title, colors = colors, style = style, palette = palette)

            for (sc in WidgetSizeClass.entries) {
                variants[sc] = buildVariant(sc, if (responsive) null else if (sc == WidgetSizeClass.LARGE) defaultTree else WidgetProfile.fitSession(baseSession, sc))
            }

            val largeVar = variants.getValue(WidgetSizeClass.LARGE)
            val icon = WidgetBitmaps.glyph(TokenResolver.icon(row.icon), (16 * density).toInt())
            val consentedTools = WeaveWidgets.consented(context, libraryId)
            val hasRefreshableTool = consentedTools.any { it != "ai.refresh" } ||
                ("ai.refresh" in consentedTools && program.effects.values.any { it.trigger.callee == "every" })
            val prefs = WeaveWidgets.prefs(context)
            val lastRefreshed = prefs.getLong("dataAt:$libraryId", 0L)
            return WidgetModel(
                libraryId = libraryId,
                status = Status.READY,
                title = row.title,
                icon = icon,
                tree = largeVar.tree,
                bitmaps = largeVar.bitmaps,
                colors = colors,
                style = style,
                palette = palette,
                variants = variants,
                pagerIndices = pagerIndices,
                canRefresh = hasRefreshableTool,
                lastRefreshedAt = lastRefreshed,
            )
        }
    }
}

/** Widget colours follow the app's palette and light/dark setting, never a raw hex. */
object WidgetTheme {
    fun colors(context: Context): ColorProviders? {
        val settings = SettingsRepository(context.applicationContext)
        return colors(context, settings.getThemeColorDirect(), settings.getDarkModeDirect())
    }

    fun colors(context: Context, theme: String, darkMode: String): ColorProviders? {
        val (light, dark) = if (theme == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (darkMode == "system") return null
            androidx.compose.material3.dynamicLightColorScheme(context) to androidx.compose.material3.dynamicDarkColorScheme(context)
        } else paletteSchemes(theme)
        return when (darkMode) {
            "light" -> androidx.glance.material3.ColorProviders(light, light)
            "dark" -> androidx.glance.material3.ColorProviders(dark, dark)
            else -> androidx.glance.material3.ColorProviders(light, dark)
        }
    }
}

/** A kept block as a modern, responsive, non-M3 home-screen widget. */
class WeaveWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(150.dp, 150.dp),
            DpSize(310.dp, 150.dp),
            DpSize(150.dp, 310.dp),
            DpSize(310.dp, 310.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val model = WidgetModel.load(context, GlanceAppWidgetManager(context).getAppWidgetId(id))
        provideContent { WidgetContent(model) }
    }

    companion object {
        const val ACTION_QUICK_OVERLAY = "com.echoflow.weave.ACTION_WIDGET_QUICK_OVERLAY"
        const val EXTRA_LIBRARY_ID = "library_id"
        const val EXTRA_NODE_KEY = "node_key"
        const val EXTRA_PLACE_STATE = "place_state"
        const val EXTRA_INPUT_MODE = "input_mode"
        const val EXTRA_LABEL = "label"
        const val EXTRA_WIDGET_SIZE = "widget_size"

        suspend fun redrawAll(context: Context) = WeaveWidget().updateAll(context)

        /** Runs a Button or IconButton local action on saved state. */
        suspend fun tap(
            context: Context,
            libraryId: String,
            key: String,
            label: String? = null,
            widgetSize: String? = null,
            expectedType: String? = null,
        ): Boolean {
            if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) return false
            return WeaveWidgets.lock(libraryId).withLock {
            val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
            val row = dao.get(libraryId) ?: return@withLock false
            val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(context, libraryId).fields, widgetSize = widgetSize)
            val node = WidgetProfile.findByKey(session, key) ?: return@withLock false
            if (node.type != "Button" && node.type != "IconButton") return@withLock false
            if (expectedType != null && node.type != expectedType) return@withLock false
            if (node.args["disabled"]?.truthy() == true) return@withLock false
            if (label != null) {
                val actualLabel = when (node.type) {
                    "Button" -> node.args["label"]?.let { session.ctx.formatter.auto(it) }
                    "IconButton" -> node.args["label"]?.let { session.ctx.formatter.auto(it) }?.takeIf { it.isNotBlank() }
                        ?: (node.args["icon"] as? com.echoflow.weave.core.eval.WSym)?.name
                        ?: (node.args["icon"] as? com.echoflow.weave.core.eval.WStr)?.v
                        ?: "Action"
                    else -> null
                }
                if (actualLabel != label) return@withLock false
            }
            val action = node.args["onTap"]?.takeIf { WidgetProfile.isLocal(it) } ?: return@withLock false
            session.fire(action)
            if (session.outbox.any { it.kind == "ai" }) {
                val ai = com.echoflow.weave.runtime.WeaveAppAi(context)
                WidgetRefresh.executePendingAi(session, runAi = { req, cb -> ai.runAi(req, cb) })
            }
            val json = StateCodec.encodeState(program, session.state)
            dao.updateState(libraryId, json, System.currentTimeMillis())
            com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
            true
        }
        }

        /** Toggles a `Check` or `Toggle` widget control directly in place (and runs any triggered `!ai`). */
        suspend fun toggleControl(
            context: Context,
            libraryId: String,
            key: String,
            widgetSize: String? = null,
            expectedPlace: String? = null,
        ): Boolean {
            if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) return false
            return WeaveWidgets.lock(libraryId).withLock {
            val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
            val row = dao.get(libraryId) ?: return@withLock false
            val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(context, libraryId).fields, widgetSize = widgetSize)
            val node = WidgetProfile.findByKey(session, key) ?: return@withLock false
            if (node.type != "Check" && node.type != "Toggle") return@withLock false
            if (node.args["disabled"]?.truthy() == true) return@withLock false
            val place = node.places["value"] ?: return@withLock false
            if (expectedPlace != null && place.state != expectedPlace) return@withLock false
            val next = !(node.args["value"]?.truthy() ?: false)
            session.input(place, WBool.of(next), node.args["onChange"])
            if (session.outbox.any { it.kind == "ai" }) {
                val ai = com.echoflow.weave.runtime.WeaveAppAi(context)
                WidgetRefresh.executePendingAi(session, runAi = { req, cb -> ai.runAi(req, cb) })
            }
            val json = StateCodec.encodeState(program, session.state)
            dao.updateState(libraryId, json, System.currentTimeMillis())
            com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
            true
        }
        }

        /** Increments or decrements a `Stepper` widget control directly in place (honoring only declared min/max & triggered `!ai`). */
        suspend fun stepControl(
            context: Context,
            libraryId: String,
            key: String,
            direction: Int,
            widgetSize: String? = null,
            expectedPlace: String? = null,
        ): Boolean {
            if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) return false
            return WeaveWidgets.lock(libraryId).withLock {
            val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
            val row = dao.get(libraryId) ?: return@withLock false
            val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(context, libraryId).fields, widgetSize = widgetSize)
            val node = WidgetProfile.findByKey(session, key) ?: return@withLock false
            if (node.type != "Stepper") return@withLock false
            if (node.args["disabled"]?.truthy() == true) return@withLock false
            val place = node.places["value"] ?: return@withLock false
            if (expectedPlace != null && place.state != expectedPlace) return@withLock false
            val cur = (node.args["value"] as? WNum)?.v ?: 0.0
            val mn = (node.args["min"] as? WNum)?.v
            val mx = (node.args["max"] as? WNum)?.v
            val step = ((node.args["step"] as? WNum)?.v ?: 1.0).coerceAtLeast(1e-6)
            var next = cur + step * direction
            if (mn != null && next < mn) next = mn
            if (mx != null && next > mx) next = mx
            session.input(place, WNum.of(next), node.args["onChange"])
            if (session.outbox.any { it.kind == "ai" }) {
                val ai = com.echoflow.weave.runtime.WeaveAppAi(context)
                WidgetRefresh.executePendingAi(session, runAi = { req, cb -> ai.runAi(req, cb) })
            }
            val json = StateCodec.encodeState(program, session.state)
            dao.updateState(libraryId, json, System.currentTimeMillis())
            com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
            true
        }
        }

        /** Advances a bound `Pager($idx)` control in place on saved state (mapping over visible child indices so hidden pages never shift saved values). */
        suspend fun stepPagerControl(
            context: Context,
            libraryId: String,
            key: String,
            direction: Int,
            count: Int,
            bound: Boolean,
            widgetSize: String? = null,
        ): Boolean {
            if (!bound) {
                WeaveWidgets.stepPager(context, libraryId, key, direction, count)
                return true
            }
            if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) return false
            return WeaveWidgets.lock(libraryId).withLock {
                val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
                val row = dao.get(libraryId) ?: return@withLock false
                val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(context, libraryId).fields, widgetSize = widgetSize)
                val node = WidgetProfile.findByKey(session, key) ?: return@withLock false
                if (node.type != "Pager") return@withLock false
                val place = node.places["index"] ?: return@withLock false
                val visibleIndices = node.children.take(6).mapIndexedNotNull { origIdx, child ->
                    if (!child.args.containsKey("show") || (child.args["show"] ?: WBool.TRUE).truthy()) origIdx else null
                }
                if (visibleIndices.isEmpty()) return@withLock false
                val curOrig = (node.args["index"] as? WNum)?.v?.toInt() ?: visibleIndices.first()
                val curPos = visibleIndices.indexOf(curOrig).takeIf { it >= 0 }
                    ?: visibleIndices.indexOfFirst { it >= curOrig }.takeIf { it >= 0 }
                    ?: 0
                val nextPos = ((curPos + direction) % visibleIndices.size + visibleIndices.size) % visibleIndices.size
                session.input(place, WNum.of(visibleIndices[nextPos]), node.args["onChange"])
                if (session.outbox.any { it.kind == "ai" }) {
                    val ai = com.echoflow.weave.runtime.WeaveAppAi(context)
                    WidgetRefresh.executePendingAi(session, runAi = { req, cb -> ai.runAi(req, cb) })
                }
                val json = StateCodec.encodeState(program, session.state)
                dao.updateState(libraryId, json, System.currentTimeMillis())
                com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
                true
            }
        }
    }
}

@Composable
internal fun WidgetContent(m: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val sizeClass = WidgetSizeClass.forDp(size.width.value, size.height.value)
    val palette = m.palette ?: WidgetStyleTokens.resolve(context, m.style)
    val open = actionStartActivity(WeaveWidgets.openIntent(context, m.libraryId))
    val variant = m.variants[sizeClass]

    GlanceTheme(colors = m.colors ?: GlanceTheme.colors) {
        Box(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(palette.cornerDp.dp),
        ) {
            // Razor-sharp non-M3 outer shell (frosted glass sheen, OLED hairline, dot-matrix micro-grid, editorial paper)
            if (variant != null) {
                Image(
                    provider = ImageProvider(variant.shellBackdrop),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxSize(),
                )
            } else {
                Box(GlanceModifier.fillMaxSize().background(Color(palette.shellBg))) {}
            }

            Column(
                GlanceModifier
                    .fillMaxSize()
                    .padding(horizontal = 13.dp, vertical = 12.dp),
            ) {
                when (m.status) {
                    WidgetModel.Status.EMPTY -> StatusView("Open EchoFlow and pin any app or dashboard here.", palette, open)
                    WidgetModel.Status.REMOVED -> StatusView("This block was removed from Made for you.", palette, open)
                    WidgetModel.Status.BROKEN -> StatusView("${m.title} — tap to open in EchoFlow.", palette, open)
                    WidgetModel.Status.READY -> {
                        val activeTree = variant?.tree ?: m.tree
                        val activeBitmaps = variant?.bitmaps ?: m.bitmaps
                        // Sleek modern non-M3 header bar with optional freshness pill & 1-tap refresh
                        Row(
                            GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                GlanceModifier.defaultWeight().clickable(open),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                m.icon?.let {
                                    Image(
                                        ImageProvider(it),
                                        null,
                                        GlanceModifier.size(14.dp),
                                        colorFilter = ColorFilter.tint(ColorProvider(Color(palette.accent))),
                                    )
                                    Spacer(GlanceModifier.width(6.dp))
                                }
                                val headerText = if (palette.useUppercaseHeaders) m.title.uppercase() else m.title
                                Text(
                                    text = headerText,
                                    style = TextStyle(
                                        color = ColorProvider(Color(palette.textMuted)),
                                        fontSize = if (palette.useUppercaseHeaders) 10.sp else 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    maxLines = 1,
                                )
                            }
                            if (m.canRefresh && m.libraryId != null) {
                                if (sizeClass != WidgetSizeClass.SMALL && m.lastRefreshedAt > 0L) {
                                    val updatedLabel = android.text.format.DateFormat.getTimeFormat(context)
                                        .format(java.util.Date(m.lastRefreshedAt))
                                    Text(
                                        text = updatedLabel,
                                        style = TextStyle(color = ColorProvider(Color(palette.textMuted)), fontSize = 9.5.sp),
                                        maxLines = 1,
                                    )
                                    Spacer(GlanceModifier.width(5.dp))
                                }
                                val refreshAction = actionRunCallback<WidgetManualRefresh>(
                                    actionParametersOf(WidgetManualRefresh.LIBRARY to m.libraryId),
                                )
                                Box(
                                    GlanceModifier
                                        .size(20.dp)
                                        .background(Color(palette.tileBg))
                                        .cornerRadius(99.dp)
                                        .clickable(refreshAction),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "↻",
                                        style = TextStyle(color = ColorProvider(Color(palette.accent)), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                        Spacer(GlanceModifier.height(if (sizeClass == WidgetSizeClass.SMALL) 6.dp else 8.dp))
                        if (activeTree != null) {
                            LazyColumn(GlanceModifier.defaultWeight().fillMaxWidth()) {
                                item {
                                    Part(activeTree, m, palette, activeBitmaps, sizeClass, open, context)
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
private fun StatusView(message: String, palette: WidgetPalette, open: Action) {
    Column(
        GlanceModifier.fillMaxSize().clickable(open),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            message,
            style = TextStyle(color = ColorProvider(Color(palette.textMuted)), fontSize = 12.5.sp),
            maxLines = 3,
        )
    }
}

@Composable
private fun Part(
    w: W,
    m: WidgetModel,
    p: WidgetPalette,
    bitmaps: Map<W, Bitmap>,
    sizeClass: WidgetSizeClass,
    open: Action,
    context: Context,
) {
    val primaryText = ColorProvider(Color(p.textPrimary))
    val mutedText = ColorProvider(Color(p.textMuted))
    val accentColor = ColorProvider(Color(p.accent))

    when (w) {
        is WidgetProfile.Stack -> {
            val baseMod = if (w.card) {
                GlanceModifier
                    .fillMaxWidth()
                    .background(Color(p.tileBg))
                    .cornerRadius(p.tileCornerDp.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            } else GlanceModifier.fillMaxWidth()

            when (w.dir) {
                WidgetProfile.Dir.COLUMN -> Column(baseMod) {
                    w.children.forEachIndexed { i, c ->
                        Box(GlanceModifier.fillMaxWidth().padding(top = if (i > 0) 6.dp else 0.dp)) {
                            Part(c, m, p, bitmaps, sizeClass, open, context)
                        }
                    }
                }
                WidgetProfile.Dir.ROW -> Row(baseMod, verticalAlignment = Alignment.CenterVertically) {
                    w.children.forEachIndexed { i, c ->
                        Box(GlanceModifier.padding(start = if (i > 0) 8.dp else 0.dp)) {
                            Part(c, m, p, bitmaps, sizeClass, open, context)
                        }
                    }
                }
                WidgetProfile.Dir.BOX -> Box(baseMod) {
                    w.children.forEach { Part(it, m, p, bitmaps, sizeClass, open, context) }
                }
            }
        }

        is WidgetProfile.Label -> {
            val col = w.tone?.let { ColorProvider(Color(p.toneColor(it))) }
                ?: if (w.style == WidgetProfile.Style.CAPTION) mutedText else primaryText
            val style = when (w.style) {
                WidgetProfile.Style.TITLE -> TextStyle(color = col, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                WidgetProfile.Style.CAPTION -> TextStyle(color = col, fontSize = 11.sp)
                WidgetProfile.Style.BODY -> TextStyle(color = col, fontSize = 13.sp)
            }
            Text(w.text, style = style, maxLines = w.maxLines)
        }

        is WidgetProfile.Metric -> Column(
            GlanceModifier
                .background(Color(p.tileBg))
                .cornerRadius(p.tileCornerDp.dp)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            val lbl = if (p.useUppercaseHeaders) w.label.uppercase() else w.label
            Text(lbl, style = TextStyle(color = mutedText, fontSize = 10.5.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            val valColor = w.tone?.let { ColorProvider(Color(p.toneColor(it))) } ?: primaryText
            Text(
                w.value,
                style = TextStyle(
                    color = valColor,
                    fontSize = if (sizeClass == WidgetSizeClass.SMALL) 20.sp else 23.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            w.delta?.let { d ->
                Text(d, style = TextStyle(color = ColorProvider(Color(p.positive)), fontSize = 10.5.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }

        is WidgetProfile.Bar -> Column(GlanceModifier.fillMaxWidth()) {
            w.label?.let {
                Text(it, style = TextStyle(color = mutedText, fontSize = 10.5.sp), maxLines = 1)
                Spacer(GlanceModifier.height(3.dp))
            }
            LinearProgressIndicator(
                progress = w.fraction,
                modifier = GlanceModifier.fillMaxWidth().height(6.dp).cornerRadius(99.dp),
                color = ColorProvider(Color(p.toneColor(w.tone))),
                backgroundColor = ColorProvider(Color(p.tileBg)),
            )
        }

        is WidgetProfile.Glyph -> bitmaps[w]?.let {
            Image(
                ImageProvider(it),
                null,
                GlanceModifier.size(22.dp),
                colorFilter = ColorFilter.tint(ColorProvider(Color(p.toneColor(w.tone)))),
            )
        }

        is WidgetProfile.Picture -> {
            val bmp = bitmaps[w]
            if (bmp != null) Image(ImageProvider(bmp), w.alt, GlanceModifier.fillMaxWidth().cornerRadius(12.dp), contentScale = ContentScale.Fit)
            else Text(w.alt, style = TextStyle(color = mutedText, fontSize = 11.5.sp), maxLines = 2)
        }

        is WidgetProfile.Spark -> bitmaps[w]?.let {
            Image(
                ImageProvider(it),
                null,
                GlanceModifier.fillMaxWidth().height(34.dp),
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(ColorProvider(Color(p.toneColor(w.tone)))),
            )
        }

        is WidgetProfile.ChartCard -> bitmaps[w]?.let {
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .background(Color(p.tileBg))
                    .cornerRadius(p.tileCornerDp.dp)
                    .padding(6.dp),
            ) {
                Image(
                    ImageProvider(it),
                    null,
                    GlanceModifier.fillMaxWidth().height(if (sizeClass == WidgetSizeClass.SMALL) 54.dp else 76.dp),
                    contentScale = ContentScale.FillBounds,
                )
            }
        }

        is WidgetProfile.GaugeCard -> bitmaps[w]?.let {
            Image(
                ImageProvider(it),
                w.label,
                GlanceModifier.size(if (sizeClass == WidgetSizeClass.SMALL) 72.dp else 94.dp),
                contentScale = ContentScale.Fit,
            )
        }

        is WidgetProfile.HeatGrid -> bitmaps[w]?.let {
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .background(Color(p.tileBg))
                    .cornerRadius(p.tileCornerDp.dp)
                    .padding(6.dp),
            ) {
                Image(
                    ImageProvider(it),
                    "Activity",
                    GlanceModifier.fillMaxWidth().height(56.dp),
                    contentScale = ContentScale.FillBounds,
                )
            }
        }

        is WidgetProfile.CanvasCard -> bitmaps[w]?.let {
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .background(Color(p.tileBg))
                    .cornerRadius(p.tileCornerDp.dp)
                    .clickable(open)
                    .padding(4.dp),
            ) {
                Image(
                    ImageProvider(it),
                    w.alt,
                    GlanceModifier.fillMaxWidth().height(if (sizeClass == WidgetSizeClass.SMALL) 74.dp else 108.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }

        is WidgetProfile.ClockCard -> bitmaps[w]?.let {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(ImageProvider(it), w.label ?: "Clock", GlanceModifier.size(if (sizeClass == WidgetSizeClass.SMALL) 72.dp else 92.dp))
                w.label?.let { lbl ->
                    Text(lbl, style = TextStyle(color = mutedText, fontSize = 10.sp), maxLines = 1)
                }
            }
        }

        is WidgetProfile.ShapeCard -> bitmaps[w]?.let {
            Image(ImageProvider(it), w.label, GlanceModifier.size(58.dp), contentScale = ContentScale.Fit)
        }

        // Custom sleek modern Bento Pill button (replaces clunky stock Glance M3 button!)
        is WidgetProfile.Tap -> {
            val action = if (w.local && m.libraryId != null) {
                actionRunCallback<WidgetTap>(
                    actionParametersOf(
                        WidgetTap.LIBRARY to m.libraryId,
                        WidgetTap.KEY to w.key,
                        WidgetTap.LABEL to w.label,
                        WidgetTap.NODE_TYPE to "Button",
                        WidgetTap.SIZE to sizeClass.id,
                    ),
                )
            } else open
            val bg = if (w.disabled) Color(p.tileBg) else if (w.tone != null) Color(p.toneColor(w.tone)) else Color(p.pillBg)
            val fg = if (w.disabled) Color(p.textMuted) else if (w.tone != null && p.dark) Color(0xFF0A0A0D) else Color(p.pillFg)
            val tapMod = GlanceModifier
                .background(bg)
                .cornerRadius(99.dp)
                .let { if (w.disabled) it else it.clickable(action) }
                .padding(horizontal = 12.dp, vertical = 7.dp)
            Box(
                tapMod,
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    w.label,
                    style = TextStyle(color = ColorProvider(fg), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }

        is WidgetProfile.IconTap -> {
            val action = if (w.local && m.libraryId != null) {
                actionRunCallback<WidgetTap>(
                    actionParametersOf(
                        WidgetTap.LIBRARY to m.libraryId,
                        WidgetTap.KEY to w.key,
                        WidgetTap.LABEL to w.label,
                        WidgetTap.NODE_TYPE to "IconButton",
                        WidgetTap.SIZE to sizeClass.id,
                    ),
                )
            } else open
            val iconTapMod = GlanceModifier
                .size(34.dp)
                .background(Color(p.tileBg))
                .cornerRadius(99.dp)
                .let { if (w.disabled) it else it.clickable(action) }
            Box(
                iconTapMod,
                contentAlignment = Alignment.Center,
            ) {
                bitmaps[w]?.let { bmp ->
                    Image(
                        ImageProvider(bmp),
                        w.label,
                        GlanceModifier.size(18.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(Color(p.toneColor(w.tone)))),
                    )
                }
            }
        }

        is WidgetProfile.CheckItem -> {
            val action = if (m.libraryId != null) {
                actionRunCallback<WidgetToggle>(
                    actionParametersOf(
                        WidgetToggle.LIBRARY to m.libraryId,
                        WidgetToggle.KEY to w.key,
                        WidgetToggle.PLACE to (w.placeState ?: ""),
                        WidgetToggle.SIZE to sizeClass.id,
                    ),
                )
            } else open
            val checkMod = GlanceModifier
                .fillMaxWidth()
                .background(Color(p.tileBg))
                .cornerRadius(12.dp)
                .let { if (w.disabled) it else it.clickable(action) }
                .padding(horizontal = 10.dp, vertical = 7.dp)
            Row(
                checkMod,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    GlanceModifier
                        .size(18.dp)
                        .background(if (w.checked) Color(p.accent) else Color(p.shellBorder))
                        .cornerRadius(if (w.isToggle) 99.dp else 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (w.checked) "✓" else "",
                        style = TextStyle(color = ColorProvider(Color(p.pillFg)), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    )
                }
                Spacer(GlanceModifier.width(8.dp))
                Text(w.label, style = TextStyle(color = primaryText, fontSize = 12.5.sp), maxLines = 1)
            }
        }

        is WidgetProfile.StepControl -> {
            val decAction = if (m.libraryId != null) {
                actionRunCallback<WidgetStep>(
                    actionParametersOf(
                        WidgetStep.LIBRARY to m.libraryId,
                        WidgetStep.KEY to w.key,
                        WidgetStep.DIR to -1,
                        WidgetStep.PLACE to (w.placeState ?: ""),
                        WidgetStep.SIZE to sizeClass.id,
                    ),
                )
            } else open
            val incAction = if (m.libraryId != null) {
                actionRunCallback<WidgetStep>(
                    actionParametersOf(
                        WidgetStep.LIBRARY to m.libraryId,
                        WidgetStep.KEY to w.key,
                        WidgetStep.DIR to 1,
                        WidgetStep.PLACE to (w.placeState ?: ""),
                        WidgetStep.SIZE to sizeClass.id,
                    ),
                )
            } else open
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .background(Color(p.tileBg))
                    .cornerRadius(14.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    GlanceModifier.size(28.dp).background(Color(p.pillBg)).cornerRadius(99.dp).let { if (w.disabled) it else it.clickable(decAction) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("−", style = TextStyle(color = ColorProvider(if (w.disabled) Color(p.textMuted) else Color(p.pillFg)), fontSize = 15.sp, fontWeight = FontWeight.Bold))
                }
                Column(GlanceModifier.defaultWeight().padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (w.label.isNotBlank()) Text(w.label, style = TextStyle(color = mutedText, fontSize = 10.sp), maxLines = 1)
                    Text(w.valueText, style = TextStyle(color = if (w.disabled) mutedText else primaryText, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
                Box(
                    GlanceModifier.size(28.dp).background(if (w.disabled) Color(p.tileBg) else Color(p.accent)).cornerRadius(99.dp).let { if (w.disabled) it else it.clickable(incAction) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+", style = TextStyle(color = ColorProvider(if (w.disabled) Color(p.textMuted) else Color(0xFF0A0A0D)), fontSize = 15.sp, fontWeight = FontWeight.Bold))
                }
            }
        }

        is WidgetProfile.QuickInput -> {
            val quickIntent = Intent(WeaveWidget.ACTION_QUICK_OVERLAY)
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(WeaveWidget.EXTRA_LIBRARY_ID, m.libraryId ?: "")
                .putExtra(WeaveWidget.EXTRA_NODE_KEY, w.key)
                .putExtra(WeaveWidget.EXTRA_PLACE_STATE, w.placeState ?: "")
                .putExtra(WeaveWidget.EXTRA_INPUT_MODE, w.mode.name)
                .putExtra(WeaveWidget.EXTRA_LABEL, w.label)
                .putExtra(WeaveWidget.EXTRA_WIDGET_SIZE, sizeClass.id)
            val prefix = when (w.mode) {
                WidgetProfile.InputMode.VOICE -> "🎙 "
                WidgetProfile.InputMode.PHOTO -> "📷 "
                WidgetProfile.InputMode.TEXT -> "✎ "
            }
            val inputMod = GlanceModifier
                .fillMaxWidth()
                .background(if (w.disabled) Color(p.tileBg) else Color(p.accentSoft))
                .cornerRadius(99.dp)
                .let { if (w.disabled) it else it.clickable(actionStartActivity(quickIntent)) }
                .padding(horizontal = 12.dp, vertical = 8.dp)
            Row(
                inputMod,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$prefix${w.placeholder}",
                    style = TextStyle(color = if (w.disabled) mutedText else primaryText, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }

        is WidgetProfile.PagerDeck -> {
            val rawIdx = if (w.hasBoundIndex) w.initialIndex else (m.pagerIndices[w.key] ?: w.initialIndex)
            val idx = rawIdx.coerceIn(0, (w.pages.lastIndex).coerceAtLeast(0))
            val prev = if (m.libraryId != null) {
                actionRunCallback<WidgetPageStep>(
                    actionParametersOf(
                        WidgetPageStep.LIBRARY to m.libraryId,
                        WidgetPageStep.KEY to w.key,
                        WidgetPageStep.DIR to -1,
                        WidgetPageStep.COUNT to w.pages.size,
                        WidgetPageStep.BOUND to w.hasBoundIndex,
                        WidgetPageStep.SIZE to sizeClass.id,
                    ),
                )
            } else open
            val next = if (m.libraryId != null) {
                actionRunCallback<WidgetPageStep>(
                    actionParametersOf(
                        WidgetPageStep.LIBRARY to m.libraryId,
                        WidgetPageStep.KEY to w.key,
                        WidgetPageStep.DIR to 1,
                        WidgetPageStep.COUNT to w.pages.size,
                        WidgetPageStep.BOUND to w.hasBoundIndex,
                        WidgetPageStep.SIZE to sizeClass.id,
                    ),
                )
            } else open
            Column(GlanceModifier.fillMaxWidth()) {
                w.pages.getOrNull(idx)?.let { page ->
                    Part(page, m, p, bitmaps, sizeClass, open, context)
                }
                if (w.pages.size > 1) {
                    Spacer(GlanceModifier.height(6.dp))
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(GlanceModifier.background(Color(p.tileBg)).cornerRadius(99.dp).clickable(prev).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            Text("◀", style = TextStyle(color = mutedText, fontSize = 10.sp))
                        }
                        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                            Text("${idx + 1}/${w.pages.size}", style = TextStyle(color = mutedText, fontSize = 10.sp))
                        }
                        Box(GlanceModifier.background(Color(p.tileBg)).cornerRadius(99.dp).clickable(next).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            Text("▶", style = TextStyle(color = mutedText, fontSize = 10.sp))
                        }
                    }
                }
            }
        }

        is WidgetProfile.Items -> Column(GlanceModifier.fillMaxWidth()) {
            Column(GlanceModifier.fillMaxWidth()) {
                w.lines.forEach {
                    Text("• $it", style = TextStyle(color = primaryText, fontSize = 12.5.sp), maxLines = 1)
                }
            }
            if (w.more > 0) {
                Text("+${w.more} more", style = TextStyle(color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.clickable(open))
            }
        }

        WidgetProfile.Open -> Text(
            "Open in EchoFlow →",
            style = TextStyle(color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.clickable(open),
        )
    }
}

class WeaveWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeaveWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WeaveWidgets.scheduleRefresh(context)
        WeaveWidgets.refreshSoon(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        androidx.work.WorkManager.getInstance(context).enqueue(
            androidx.work.OneTimeWorkRequestBuilder<WeaveWidgetWorker>()
                .setInputData(androidx.work.workDataOf(WeaveWidgetWorker.FORGET to appWidgetIds))
                .build(),
        )
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WeaveWidgets.cancelRefresh(context)
    }
}

class WidgetTap : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val libraryId = parameters[LIBRARY] ?: return
        val key = parameters[KEY] ?: return
        if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) {
            context.startActivity(WeaveWidgets.openIntent(context, libraryId))
            return
        }
        WeaveWidget.tap(context, libraryId, key, parameters[LABEL], parameters[SIZE], parameters[NODE_TYPE])
        WeaveWidget.redrawAll(context)
    }

    companion object {
        val LIBRARY = ActionParameters.Key<String>("library")
        val KEY = ActionParameters.Key<String>("key")
        val LABEL = ActionParameters.Key<String>("label")
        val NODE_TYPE = ActionParameters.Key<String>("node_type")
        val SIZE = ActionParameters.Key<String>("size")
    }
}

class WidgetToggle : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val libraryId = parameters[LIBRARY] ?: return
        val key = parameters[KEY] ?: return
        if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) {
            context.startActivity(WeaveWidgets.openIntent(context, libraryId))
            return
        }
        val place = parameters[PLACE]?.takeIf { it.isNotEmpty() }
        WeaveWidget.toggleControl(context, libraryId, key, parameters[SIZE], place)
        WeaveWidget.redrawAll(context)
    }

    companion object {
        val LIBRARY = ActionParameters.Key<String>("library")
        val KEY = ActionParameters.Key<String>("key")
        val PLACE = ActionParameters.Key<String>("place")
        val SIZE = ActionParameters.Key<String>("size")
    }
}

class WidgetStep : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val libraryId = parameters[LIBRARY] ?: return
        val key = parameters[KEY] ?: return
        if (com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) {
            context.startActivity(WeaveWidgets.openIntent(context, libraryId))
            return
        }
        val dir = parameters[DIR] ?: 1
        val place = parameters[PLACE]?.takeIf { it.isNotEmpty() }
        WeaveWidget.stepControl(context, libraryId, key, dir, parameters[SIZE], place)
        WeaveWidget.redrawAll(context)
    }

    companion object {
        val LIBRARY = ActionParameters.Key<String>("library")
        val KEY = ActionParameters.Key<String>("key")
        val DIR = ActionParameters.Key<Int>("dir")
        val PLACE = ActionParameters.Key<String>("place")
        val SIZE = ActionParameters.Key<String>("size")
    }
}

class WidgetPageStep : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val libraryId = parameters[LIBRARY] ?: return
        val key = parameters[KEY] ?: return
        val bound = parameters[BOUND] ?: false
        if (bound && com.echoflow.ui.lock.AppLockState.isCurrentlyLocked(context)) {
            context.startActivity(WeaveWidgets.openIntent(context, libraryId))
            return
        }
        val dir = parameters[DIR] ?: 1
        val count = parameters[COUNT] ?: 1
        WeaveWidget.stepPagerControl(context, libraryId, key, dir, count, bound, parameters[SIZE])
        WeaveWidget.redrawAll(context)
    }

    companion object {
        val LIBRARY = ActionParameters.Key<String>("library")
        val KEY = ActionParameters.Key<String>("key")
        val DIR = ActionParameters.Key<Int>("dir")
        val COUNT = ActionParameters.Key<Int>("count")
        val BOUND = ActionParameters.Key<Boolean>("bound")
        val SIZE = ActionParameters.Key<String>("size")
    }
}

class WidgetManualRefresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val libraryId = parameters[LIBRARY] ?: return
        // Offload potentially slow web/AI refreshes to WorkManager so Glance's broadcast timeout is never hit
        val req = androidx.work.OneTimeWorkRequestBuilder<WeaveWidgetWorker>()
            .setInputData(androidx.work.workDataOf(WeaveWidgetWorker.MANUAL_LIBRARY_ID to libraryId))
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
            "weave_widget_manual_$libraryId",
            androidx.work.ExistingWorkPolicy.REPLACE,
            req,
        )
    }

    companion object {
        val LIBRARY = ActionParameters.Key<String>("library")
    }
}
