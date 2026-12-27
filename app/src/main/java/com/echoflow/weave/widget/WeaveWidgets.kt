package com.echoflow.weave.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.echoflow.MainActivity
import com.echoflow.data.AppDatabase
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle
import com.echoflow.weave.runtime.storage.WeaveLibraryRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.asCoroutineDispatcher

/**
 * Home-screen widgets for kept blocks (05 §16): which block each widget shows, pinning, the
 * background-refresh consent, the query cache and the refresh schedule. Everything lives in one
 * SharedPreferences file, so widgets need no schema change:
 *
 * - `w:<appWidgetId>` → library id; `pending` → the block a pin request is for
 * - `anchor:<libraryId>` / `last:<libraryId>` → when its widget was pinned / last refreshed (epoch ms)
 * - `consent:<libraryId>` → tools its queries may run in the background, comma-separated
 * - `q:<libraryId>` → its query cache, `{stmt: {args, rec}}` as Weave JSON
 */
object WeaveWidgets {
    private const val PREFS = "weave_widgets"
    private const val PERIODIC = "weave-widgets"
    private const val NOW = "weave-widgets-now"
    private const val REDRAW = "weave-widgets-redraw"
    const val EXTRA_OPEN_LIBRARY = "com.echoflow.weave.OPEN_LIBRARY"

    /** One widget tap asking to open a kept block; every tap is a new request, even for the same block. */
    class OpenRequest(val libraryId: String)

    /** A kept block a widget asked to open; the navigation hub takes it to "Made for you" (05 §16.6). */
    val openRequest = MutableStateFlow<OpenRequest?>(null)

    /** One lock per kept block: a tap and a refresh never interleave their read and write. */
    private val locks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()
    fun lock(libraryId: String): kotlinx.coroutines.sync.Mutex = locks.getOrPut(libraryId) { kotlinx.coroutines.sync.Mutex() }

    fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun openIntent(context: Context, libraryId: String?): Intent = Intent(context, MainActivity::class.java)
        .setAction("com.echoflow.weave.OPEN_LIBRARY.${libraryId ?: "none"}")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(EXTRA_OPEN_LIBRARY, libraryId ?: "")

    /** Reads a widget's open request from an activity intent. */
    fun readOpen(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_OPEN_LIBRARY) ?: return
        intent.removeExtra(EXTRA_OPEN_LIBRARY)
        openRequest.value = OpenRequest(id)
    }

    /**
     * The kept block behind a widget. Assignments are stored per widget, so pinning the same block
     * twice gives two widgets that both find it; the row's single `pinnedWidgetId` is only a
     * fallback for widgets pinned before this map existed.
     */
    suspend fun rowFor(context: Context, appWidgetId: Int): WeaveLibraryRow? = libraryIdFor(context, appWidgetId)?.let {
        AppDatabase.getDatabase(context).weaveLibraryDao().get(it)
    }

    /** The library id a widget shows, even when that block has since been removed. */
    suspend fun libraryIdFor(context: Context, appWidgetId: Int): String? {
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val prefs = prefs(context)
        prefs.getString("w:$appWidgetId", null)?.let { ensureClock(prefs, it); return it }
        dao.forWidget(appWidgetId)?.let { row ->
            prefs.edit().putString("w:$appWidgetId", row.id).apply()
            ensureClock(prefs, row.id)
            return row.id
        }
        // a freshly pinned widget takes the block the user asked to pin
        val pending = prefs.getString("pending", null) ?: return null
        val now = System.currentTimeMillis()
        prefs.edit().remove("pending").putString("w:$appWidgetId", pending)
            .apply { if (!prefs.contains("anchor:$pending")) putLong("anchor:$pending", now).putLong("last:$pending", now) }
            .apply()
        dao.setWidget(pending, appWidgetId)
        return pending
    }

    /** A widget pinned before widgets had clocks starts its clock now, so its timers run from here on. */
    private fun ensureClock(prefs: android.content.SharedPreferences, libraryId: String) {
        if (prefs.contains("anchor:$libraryId")) return
        val now = System.currentTimeMillis()
        prefs.edit().putLong("anchor:$libraryId", now).putLong("last:$libraryId", now).apply()
    }

    /** Library ids that have at least one widget on the home screen. */
    suspend fun pinnedLibraryIds(context: Context): Set<String> =
        widgetIds(context).toList().mapNotNull { libraryIdFor(context, it) }.toSet()

    fun widgetIds(context: Context): IntArray = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, WeaveWidgetReceiver::class.java))
    }.getOrDefault(IntArray(0))

    /** Widgets the user removed: forget them, and the block's widget data once no widget shows it. */
    suspend fun forget(context: Context, appWidgetIds: IntArray) {
        val prefs = prefs(context)
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val ids = appWidgetIds.toList().mapNotNull { w -> prefs.getString("w:$w", null)?.let { w to it } }
        prefs.edit().apply { appWidgetIds.forEach { remove("w:$it") } }.apply()
        val stillShown = pinnedLibraryIds(context)
        for ((w, lib) in ids) {
            dao.get(lib)?.takeIf { it.pinnedWidgetId == w }?.let { dao.setWidget(lib, null) }
            if (lib !in stillShown) prefs.edit().remove("anchor:$lib").remove("last:$lib").remove("dataAt:$lib").remove("consent:$lib").remove("q:$lib").apply()
        }
    }

    // ---- background-refresh consent (05 §16.3) ---------------------------------------------------

    fun consented(context: Context, libraryId: String): Set<String> =
        prefs(context).getString("consent:$libraryId", null)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    fun setConsent(context: Context, libraryId: String, tools: Set<String>) {
        prefs(context).edit().putString("consent:$libraryId", tools.sorted().joinToString(",")).apply()
    }

    /**
     * Exact background capabilities requested by [source], evaluated across all responsive
     * [WidgetSizeClass] views + canonical parsed program so variable-named and size-branched
     * queries are discovered accurately without over-granting.
     */
    fun requestedBackgroundTools(source: String): Set<String> {
        val tools = LinkedHashSet<String>()
        val canonical = runCatching {
            val program = Compiler.compile(source, BuiltinCatalog)
            val baseSession = Session(program, EvalContext(queryValue = { _, tool, _, _ -> tools += tool; null }))
            baseSession.nodes()
            for (sc in WidgetSizeClass.entries) {
                val ws = Session(program, EvalContext(widgetSize = sc.id, queryValue = { _, tool, _, _ -> tools += tool; null }))
                ws.widgetRoot()
            }
            program.print(BuiltinCatalog)
        }.getOrDefault(source)
        val combined = "$source\n$canonical"
        Regex("""\bquery\s*\(\s*"([A-Za-z_.]+)"""").findAll(combined).forEach { m ->
            val name = m.groupValues[1]
            if (name in WidgetRefresh.TOOLS) tools += name
        }
        if (Regex("""!ai\s*\(""").containsMatchIn(combined)) tools += "ai.refresh"
        return tools.filter { it in WidgetRefresh.TOOLS }.toSet()
    }

    /**
     * The tools a kept block's queries call, evaluated across `root` and every responsive `widget`
     * size class plus canonical source fallback.
     */
    fun queryTools(row: WeaveLibraryRow): Set<String> = runCatching {
        val tools = LinkedHashSet<String>()
        val program = Compiler.compile(row.source, BuiltinCatalog)
        val canonical = program.print(BuiltinCatalog)
        Regex("""\bquery\s*\(\s*"([A-Za-z_.]+)"""").findAll("${row.source}\n$canonical").forEach { tools += it.groupValues[1] }
        val state = StateCodec.decodeState(program, row.stateJson)
        val session = Session(program, EvalContext(queryValue = { _, tool, _, _ -> tools += tool; null }))
        session.restore(state)
        session.nodes()
        for (sc in WidgetSizeClass.entries) {
            val ws = Session(program, EvalContext(widgetSize = sc.id, queryValue = { _, tool, _, _ -> tools += tool; null }))
            ws.restore(state)
            ws.widgetRoot()
        }
        tools.filter { it in WidgetRefresh.TOOLS }.toSet()
    }.getOrDefault(emptySet())

    // ---- query cache -----------------------------------------------------------------------------

    fun queryCache(context: Context, libraryId: String): WRec =
        prefs(context).getString("q:$libraryId", null)?.let { StateCodec.decode(it) as? WRec } ?: WRec(LinkedHashMap())

    fun saveQueryCache(context: Context, libraryId: String, cache: WRec) {
        prefs(context).edit().putString("q:$libraryId", StateCodec.encode(cache)).apply()
    }

    // ---- modern non-M3 widget style & local pager state ------------------------------------------

    /** Monotonic counter bumped whenever any widget style changes so UI pickers stay synchronized. */
    val styleVersion = MutableStateFlow(0)

    /** Resolves the user's chosen visual style for [libraryId], falling back to the block header hint or GLASS. */
    fun styleFor(context: Context, libraryId: String, headerStyleHint: String? = null): WidgetStyle {
        val saved = prefs(context).getString("style:$libraryId", null)
        return WidgetStyle.fromId(saved ?: headerStyleHint)
    }

    fun setStyle(context: Context, libraryId: String, style: WidgetStyle) {
        prefs(context).edit().putString("style:$libraryId", style.id).apply()
        styleVersion.value = styleVersion.value + 1
        redrawSoon(context)
    }

    fun pagerIndex(context: Context, libraryId: String, key: String): Int =
        prefs(context).getInt("page:$libraryId:$key", 0).coerceAtLeast(0)

    fun stepPager(context: Context, libraryId: String, key: String, delta: Int, count: Int): Int {
        if (count <= 1) return 0
        val cur = pagerIndex(context, libraryId, key)
        val next = ((cur + delta) % count + count) % count
        prefs(context).edit().putInt("page:$libraryId:$key", next).apply()
        return next
    }

    // ---- live-linked chat edits → pinned widgets -------------------------------------------------

    /** Links a chat block `(chatId, blockId)` to a kept [libraryId] so later `weave edit`s sync live to its widgets. */
    fun linkChatBlock(context: Context, chatId: String, blockId: String, libraryId: String) {
        val key = "link:$chatId:$blockId"
        val cur = linkedLibraryIds(context, chatId, blockId).toMutableSet()
        cur += libraryId
        prefs(context).edit().putString(key, cur.sorted().joinToString(",")).apply()
    }

    fun linkedLibraryIds(context: Context, chatId: String, blockId: String): Set<String> =
        prefs(context).getString("link:$chatId:$blockId", null)
            ?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    /** Process-scoped single-threaded scope preserving exact acceptance order of linked chat edits even after a chat screen closes. */
    private val editSyncScope = CoroutineScope(
        SupervisorJob() + Executors.newSingleThreadExecutor { r ->
            Thread(r, "weave-widget-edit-sync").apply { isDaemon = true }
        }.asCoroutineDispatcher(),
    )

    fun enqueueLinkedChatEdit(
        context: Context,
        chatId: String,
        blockId: String,
        newSource: String,
        newTitle: String? = null,
        resetStates: Set<String> = emptySet(),
    ) {
        val appCtx = context.applicationContext
        editSyncScope.launch {
            runCatching {
                syncLinkedChatEdit(appCtx, chatId, blockId, newSource, newTitle, resetStates)
            }
        }
    }

    /**
     * Propagates an accepted chat `weave edit` directly to every linked kept block & pinned widget,
     * applying any `reset` state declarations under lock so the home-screen widget stays live-synced.
     */
    suspend fun syncLinkedChatEdit(
        context: Context,
        chatId: String,
        blockId: String,
        newSource: String,
        newTitle: String? = null,
        resetStates: Set<String> = emptySet(),
    ): Int {
        val ids = linkedLibraryIds(context, chatId, blockId)
        if (ids.isEmpty()) return 0
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val now = System.currentTimeMillis()
        var updated = 0
        for (libId in ids) {
            lock(libId).withLock {
                val existing = dao.get(libId) ?: return@withLock
                val nextStateJson = if (resetStates.isNotEmpty()) {
                    val stored = StateCodec.decode(existing.stateJson) as? WRec
                    if (stored != null && resetStates.any { it in stored.fields }) {
                        StateCodec.encode(WRec(LinkedHashMap(stored.fields.filterKeys { it !in resetStates })))
                    } else existing.stateJson
                } else existing.stateJson
                val next = existing.copy(
                    source = newSource,
                    title = newTitle?.takeIf { it.isNotBlank() } ?: existing.title,
                    stateJson = nextStateJson,
                    updatedAt = now,
                )
                dao.upsert(next)
                com.echoflow.weave.runtime.WeaveRuntime.libraryRowUpdated(libId, newSource, nextStateJson)
                updated++
            }
        }
        if (updated > 0) redrawSoon(context)
        return updated
    }

    // ---- pinning and scheduling ------------------------------------------------------------------

    /** Asks the launcher to pin a widget for a kept block (API 26+). */
    fun requestPin(context: Context, libraryId: String) {
        prefs(context).edit().putString("pending", libraryId).apply()
        val mgr = AppWidgetManager.getInstance(context)
        if (android.os.Build.VERSION.SDK_INT < 26 || !mgr.isRequestPinAppWidgetSupported) {
            android.widget.Toast.makeText(context, "Add the EchoFlow block widget from your home screen", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        mgr.requestPinAppWidget(ComponentName(context, WeaveWidgetReceiver::class.java), null, null)
    }

    /** The 15-minute refresh (05 §16.3): `every(≥ 15m)` effects and queries. Runs only while a widget exists. */
    fun scheduleRefresh(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WeaveWidgetWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    fun cancelRefresh(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** Refreshes every widget's effects and queries now (a widget was just added). */
    fun refreshSoon(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WeaveWidgetWorker>().setInitialDelay(2, TimeUnit.SECONDS).build(),
        )
    }

    /**
     * Redraws every widget soon, without running effects or queries: after the kept block changed in
     * the app, or the app's palette did. Coalesced, so a slider drag redraws once.
     */
    fun redrawSoon(context: Context) {
        if (widgetIds(context).isEmpty()) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            REDRAW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WeaveWidgetWorker>()
                .setInitialDelay(1, TimeUnit.SECONDS)
                .setInputData(androidx.work.workDataOf(WeaveWidgetWorker.REDRAW_ONLY to true))
                .build(),
        )
    }
}
