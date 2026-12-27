package com.echoflow.weave.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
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
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetProfile.W
import kotlinx.coroutines.sync.withLock

/** What one widget shows, loaded before Glance composes it (05 §16). */
data class WidgetModel(
    val libraryId: String?,
    val status: Status,
    val title: String = "",
    val icon: Bitmap? = null,
    val tree: W? = null,
    /** Bitmaps for [WidgetProfile.Glyph], [WidgetProfile.Spark] and [WidgetProfile.Picture] parts. */
    val bitmaps: Map<W, Bitmap> = emptyMap(),
    /** The app's palette; null follows the wallpaper (dynamic colour). */
    val colors: ColorProviders? = null,
) {
    enum class Status { EMPTY, REMOVED, BROKEN, READY }

    companion object {
        suspend fun load(context: Context, appWidgetId: Int): WidgetModel {
            val colors = WidgetTheme.colors(context)
            val libraryId = WeaveWidgets.libraryIdFor(context, appWidgetId) ?: return WidgetModel(null, Status.EMPTY, colors = colors)
            val row = AppDatabase.getDatabase(context).weaveLibraryDao().get(libraryId)
                ?: return WidgetModel(libraryId, Status.REMOVED, colors = colors)
            val tree = runCatching {
                val (_, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(context, libraryId).fields)
                session.root()?.let { WidgetProfile.fit(it, session) }
            }.getOrNull() ?: return WidgetModel(libraryId, Status.BROKEN, row.title, colors = colors)
            val density = context.resources.displayMetrics.density
            val bitmaps = LinkedHashMap<W, Bitmap>()
            var images = 0
            suspend fun walk(w: W) {
                when (w) {
                    is WidgetProfile.Stack -> w.children.forEach { walk(it) }
                    is WidgetProfile.Glyph -> bitmaps.getOrPut(w) { WidgetBitmaps.glyph(TokenResolver.icon(w.name), (24 * density).toInt()) }
                    is WidgetProfile.Spark -> bitmaps.getOrPut(w) { WidgetBitmaps.spark(w.values, (280 * density).toInt(), (32 * density).toInt(), 2 * density) }
                    is WidgetProfile.Picture -> if (w !in bitmaps && images < WidgetBitmaps.MAX_IMAGES) {
                        images++
                        WidgetBitmaps.image(w.url)?.let { bitmaps[w] = it }
                    }
                    else -> Unit
                }
            }
            walk(tree)
            val icon = WidgetBitmaps.glyph(TokenResolver.icon(row.icon), (16 * density).toInt())
            return WidgetModel(libraryId, Status.READY, row.title, icon, tree, bitmaps, colors)
        }
    }
}

/** Widget colours follow the app's palette and light/dark setting (05 §16.5), never a hex. */
object WidgetTheme {
    fun colors(context: Context): ColorProviders? {
        val settings = SettingsRepository(context.applicationContext)
        return colors(context, settings.getThemeColorDirect(), settings.getDarkModeDirect())
    }

    fun colors(context: Context, theme: String, darkMode: String): ColorProviders? {
        val (light, dark) = if (theme == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (darkMode == "system") return null // Glance's own dynamic colours follow the wallpaper and night mode
            androidx.compose.material3.dynamicLightColorScheme(context) to androidx.compose.material3.dynamicDarkColorScheme(context)
        } else paletteSchemes(theme)
        return when (darkMode) {
            "light" -> androidx.glance.material3.ColorProviders(light, light)
            "dark" -> androidx.glance.material3.ColorProviders(dark, dark)
            else -> androidx.glance.material3.ColorProviders(light, dark)
        }
    }
}

/** A kept block as a home-screen widget (01 §23.6, 05 §16). */
class WeaveWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val model = WidgetModel.load(context, GlanceAppWidgetManager(context).getAppWidgetId(id))
        provideContent { WidgetContent(model) }
    }

    companion object {
        suspend fun redrawAll(context: Context) = WeaveWidget().updateAll(context)

        /**
         * A widget button tap (05 §16.4): runs the button's local action on the kept block's saved
         * state and saves it. The button is found by its node key, so a refresh in between can't
         * send the tap to another button.
         */
        suspend fun tap(context: Context, libraryId: String, key: String, label: String? = null): Boolean = WeaveWidgets.lock(libraryId).withLock {
            val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
            val row = dao.get(libraryId) ?: return false
            val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(context, libraryId).fields)
            val node = WidgetProfile.findByKey(session, key) ?: return false
            // a key is structural: `if($on, Button("A"), Button("B"))` gives both the same one, so a
            // tap on a button the block has since replaced is dropped (the redraw shows the new one)
            if (node.type != "Button" || (label != null && node.args["label"]?.let { session.ctx.formatter.auto(it) } != label)) return false
            val action = node.args["onTap"]?.takeIf { WidgetProfile.isLocal(it) } ?: return false
            session.fire(action)
            val json = StateCodec.encodeState(program, session.state)
            dao.updateState(libraryId, json, System.currentTimeMillis())
            com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
            true
        }
    }
}

@Composable
fun WidgetContent(m: WidgetModel) {
    val colors = m.colors
    if (colors != null) GlanceTheme(colors = colors) { Frame(m) } else GlanceTheme { Frame(m) }
}

@Composable
private fun Frame(m: WidgetModel) {
    val open = actionStartActivity(WeaveWidgets.openIntent(LocalContext.current, m.libraryId))
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp),
    ) {
        when (m.status) {
            WidgetModel.Status.EMPTY -> Message("Pin a block from Made for you", open)
            WidgetModel.Status.REMOVED -> Message("This block was removed from Made for you", open)
            WidgetModel.Status.BROKEN -> Message("This block can't be shown here. Open in EchoFlow", open)
            WidgetModel.Status.READY -> {
                Row(GlanceModifier.fillMaxWidth().clickable(open), verticalAlignment = Alignment.CenterVertically) {
                    m.icon?.let {
                        Image(ImageProvider(it), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
                        Spacer(GlanceModifier.width(6.dp))
                    }
                    Text(m.title, style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Medium, fontSize = 13.sp), maxLines = 1)
                }
                Spacer(GlanceModifier.height(6.dp))
                // a tall block scrolls inside the widget
                LazyColumn(GlanceModifier.fillMaxWidth()) {
                    item { m.tree?.let { Part(it, m, open) } }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, open: Action) {
    Text(text, style = TextStyle(color = GlanceTheme.colors.onSurface), modifier = GlanceModifier.clickable(open))
}

/** A tone (04 §1.4) as a Glance theme colour. */
@Composable
private fun tone(t: String?, default: ColorProvider): ColorProvider = when (t) {
    "primary", "success", "positive" -> GlanceTheme.colors.primary
    "secondary" -> GlanceTheme.colors.secondary
    "tertiary", "warning" -> GlanceTheme.colors.tertiary
    "error", "negative", "danger" -> GlanceTheme.colors.error
    "muted", "neutral" -> GlanceTheme.colors.onSurfaceVariant
    else -> default
}

@Composable
private fun Part(w: W, m: WidgetModel, open: Action) {
    val onSurface = GlanceTheme.colors.onSurface
    val variant = GlanceTheme.colors.onSurfaceVariant
    when (w) {
        is WidgetProfile.Stack -> when (w.dir) {
            // gaps are padding on each child's own box: a Spacer would be an eleventh child, past
            // Glance's limit of 10, and the last parts would be dropped
            WidgetProfile.Dir.COLUMN -> Column(GlanceModifier.fillMaxWidth()) {
                w.children.forEachIndexed { i, c -> Box(GlanceModifier.padding(top = if (i > 0) 6.dp else 0.dp)) { Part(c, m, open) } }
            }
            WidgetProfile.Dir.ROW -> Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                w.children.forEachIndexed { i, c -> Box(GlanceModifier.padding(start = if (i > 0) 8.dp else 0.dp)) { Part(c, m, open) } }
            }
            WidgetProfile.Dir.BOX -> Box { w.children.forEach { Part(it, m, open) } }
        }
        is WidgetProfile.Label -> {
            val style = when (w.style) {
                WidgetProfile.Style.TITLE -> TextStyle(color = tone(w.tone, onSurface), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                WidgetProfile.Style.CAPTION -> TextStyle(color = tone(w.tone, variant), fontSize = 12.sp)
                WidgetProfile.Style.BODY -> TextStyle(color = tone(w.tone, onSurface), fontSize = 14.sp)
            }
            Text(w.text, style = style, maxLines = w.maxLines)
        }
        is WidgetProfile.Metric -> Column {
            Text(w.label, style = TextStyle(color = variant, fontSize = 12.sp), maxLines = 1)
            Text(w.value, style = TextStyle(color = onSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
        is WidgetProfile.Bar -> LinearProgressIndicator(w.fraction, GlanceModifier.fillMaxWidth(), color = tone(w.tone, GlanceTheme.colors.primary), backgroundColor = GlanceTheme.colors.surfaceVariant)
        is WidgetProfile.Glyph -> m.bitmaps[w]?.let {
            Image(ImageProvider(it), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(tone(w.tone, onSurface)))
        }
        is WidgetProfile.Picture -> {
            val bmp = m.bitmaps[w]
            if (bmp != null) Image(ImageProvider(bmp), w.alt, GlanceModifier.fillMaxWidth().cornerRadius(12.dp), contentScale = ContentScale.Fit)
            else Text(w.alt, style = TextStyle(color = variant, fontSize = 12.sp), maxLines = 2)
        }
        is WidgetProfile.Spark -> m.bitmaps[w]?.let {
            Image(ImageProvider(it), null, GlanceModifier.fillMaxWidth().height(32.dp), contentScale = ContentScale.FillBounds, colorFilter = ColorFilter.tint(tone(w.tone, GlanceTheme.colors.primary)))
        }
        is WidgetProfile.Tap -> Button(
            w.label,
            if (w.local && m.libraryId != null) actionRunCallback<WidgetTap>(actionParametersOf(WidgetTap.LIBRARY to m.libraryId, WidgetTap.KEY to w.key, WidgetTap.LABEL to w.label))
            else open,
        )
        // the rows get a column of their own, so 10 rows and the "+N more" link fit Glance's limit
        is WidgetProfile.Items -> Column(GlanceModifier.fillMaxWidth()) {
            Column(GlanceModifier.fillMaxWidth()) { w.lines.forEach { Text("• $it", style = TextStyle(color = onSurface, fontSize = 14.sp), maxLines = 1) } }
            if (w.more > 0) Text("+${w.more} more in EchoFlow", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp), modifier = GlanceModifier.clickable(open))
        }
        WidgetProfile.Open -> Text("Open in EchoFlow", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 14.sp), modifier = GlanceModifier.clickable(open))
        else -> Text("Open in EchoFlow", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 14.sp), modifier = GlanceModifier.clickable(open))
    }
}

class WeaveWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeaveWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WeaveWidgets.scheduleRefresh(context)
        // a new widget's queries and effects run right away, not 15 minutes later
        WeaveWidgets.refreshSoon(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        // in WorkManager, so the cleanup finishes even if the process stops after this broadcast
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

/** A widget button tap: see [WeaveWidget.tap]. */
class WidgetTap : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[LIBRARY] ?: return
        val key = parameters[KEY] ?: return
        WeaveWidget.tap(context, id, key, parameters[LABEL])
        // redraw either way: a dropped tap means the widget was showing an old button
        WeaveWidget.redrawAll(context)
    }

    companion object {
        val LIBRARY = ActionParameters.Key<String>("library")
        val KEY = ActionParameters.Key<String>("key")
        val LABEL = ActionParameters.Key<String>("label")
    }
}
