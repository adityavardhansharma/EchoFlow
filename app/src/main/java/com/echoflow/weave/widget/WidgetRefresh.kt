package com.echoflow.weave.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.echoflow.data.AppDatabase
import com.echoflow.data.ClientSearchProviders
import com.echoflow.data.SettingsRepository
import com.echoflow.data.WebSearchService
import com.echoflow.weave.core.Limits
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.eval.weaveEquals
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.program.WeaveProgram
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.runtime.ModelLoop
import com.echoflow.weave.runtime.WeaveTool
import com.echoflow.weave.runtime.WeaveTools
import com.echoflow.weave.runtime.storage.WeaveLibraryRow

/**
 * A widget's background refresh (05 §16.3). A widget has no running block: every 15 minutes it
 * catches up the `every(≥ 15m)` effects due since the last refresh, runs the queries the user
 * allowed when pinning it, and saves the state back to the kept block.
 */
object WidgetRefresh {
    /** Tools a widget query may run in the background, after consent at pin time. */
    val TOOLS = setOf("web.search", "web.read")

    /** Shown in place of a query's value when it has never run in the widget. */
    const val NOT_LOADED = "Open EchoFlow to load"

    /** A session of [row] whose queries read [cache] and report what they ask for to [onQuery]. */
    fun session(
        row: WeaveLibraryRow,
        cache: Map<String, WValue>,
        onQuery: (stmt: String, tool: String, args: WValue, everyMs: Long?) -> Unit = { _, _, _, _ -> },
    ): Pair<WeaveProgram, Session> {
        val program = Compiler.compile(row.source, BuiltinCatalog)
        val ctx = EvalContext(queryValue = { stmt, tool, args, every ->
            onQuery(stmt, tool, args, every)
            ((cache[stmt] as? WRec)?.get("rec") as? WRec) ?: ModelLoop.queryRecord(WNull, false, NOT_LOADED)
        })
        val session = Session(program, ctx)
        session.restore(StateCodec.decodeState(program, row.stateJson))
        session.markAppeared()
        return program to session
    }

    /** Refreshes one kept block's widget data. Returns whether its state or query results changed. */
    suspend fun refresh(context: Context, libraryId: String, now: Long = System.currentTimeMillis(), tools: Map<String, WeaveTool> = defaultTools(context)): Boolean {
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val row = dao.get(libraryId) ?: return false
        val prefs = WeaveWidgets.prefs(context)
        val anchor = prefs.getLong("anchor:$libraryId", now)
        val last = prefs.getLong("last:$libraryId", anchor).coerceAtLeast(anchor)
        val cache = LinkedHashMap(WeaveWidgets.queryCache(context, libraryId).fields)
        val requests = LinkedHashMap<String, Triple<String, WValue, Long?>>()
        val (program, session) = session(row, cache) { stmt, tool, args, every -> requests[stmt] = Triple(tool, args, every) }

        val before = StateCodec.encodeState(program, session.state)
        session.catchUpEvery(last - anchor, now - anchor, WidgetProfile.MIN_EVERY_MS, WidgetProfile.MAX_CATCH_UP_RUNS)
        session.nodes() // evaluates the tree, which reports its queries

        val allowed = WeaveWidgets.consented(context, libraryId)
        var queried = false
        for ((stmt, req) in requests.entries.take(Limits.QUERIES_PER_BLOCK)) {
            val (toolName, args, every) = req
            val tool = tools[toolName]?.takeIf { toolName in allowed } ?: continue
            if (!due(cache[stmt] as? WRec, args, every, now)) continue
            if (toolName == "web.read" && !WeaveTools.readAllowed(args, knownText(row, cache))) continue
            val previous = ((cache[stmt] as? WRec)?.get("rec") as? WRec)?.get("value") ?: WNull
            val result = runCatching { tool.run(args) }
            if (result.exceptionOrNull() is kotlinx.coroutines.CancellationException) throw result.exceptionOrNull()!!
            val rec = result.fold({ ModelLoop.queryRecord(it, false, null) }, { ModelLoop.queryRecord(previous, false, it.message?.take(120) ?: "Failed") })
            cache[stmt] = WRec.of("args" to args, "rec" to rec, "at" to WNum.of(now.toDouble()))
            queried = true
        }

        val after = StateCodec.encodeState(program, session.state)
        if (after != before) dao.updateState(libraryId, after, now)
        if (queried) WeaveWidgets.saveQueryCache(context, libraryId, WRec(cache))
        prefs.edit().putLong("last:$libraryId", now).apply()
        return after != before || queried
    }

    /**
     * Whether a query runs on this refresh: never run, or its arguments changed (as in the app), or
     * it has `every` and a period has passed (at least 15 minutes in a widget).
     */
    fun due(cached: WRec?, args: WValue, everyMs: Long?, now: Long): Boolean {
        if (cached == null) return true
        if (!weaveEquals(cached["args"], args)) return true
        if (everyMs == null) return false
        val at = (cached["at"] as? WNum)?.v?.toLong() ?: return true
        // WorkManager runs a little early or late; a minute of slack keeps a 15m query on a 15m beat
        return now - at >= maxOf(everyMs, WidgetProfile.MIN_EVERY_MS) - 60_000L
    }

    /** What `web.read` may open (01 §6.5): links in the block's source or an earlier result. */
    private fun knownText(row: WeaveLibraryRow, cache: Map<String, WValue>) =
        row.source + "\n" + cache.values.joinToString("\n") { StateCodec.encode(it) }

    private fun defaultTools(context: Context): Map<String, WeaveTool> {
        val settings = SettingsRepository(context.applicationContext)
        return mapOf(
            "web.read" to WeaveTools.webRead,
            "web.search" to WeaveTools.webSearch { q ->
                val provider = settings.getWebSearchProviderDirect()
                val key = settings.getSearchApiKeyDirect(provider)
                if (!ClientSearchProviders.isReady(provider, key)) null
                else WebSearchService().search(provider, key, q).map { Triple(it.title, it.url, it.snippet) }
            },
        )
    }
}

/**
 * The widget worker: every 15 minutes it refreshes each pinned block (effects and queries) and
 * redraws; with [REDRAW_ONLY] it just redraws. It cancels itself once no widget is left.
 */
class WeaveWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (WeaveWidgets.widgetIds(context).isEmpty()) {
            WeaveWidgets.cancelRefresh(context)
            return Result.success()
        }
        if (!inputData.getBoolean(REDRAW_ONLY, false)) {
            for (id in WeaveWidgets.pinnedLibraryIds(context)) {
                try { WidgetRefresh.refresh(context, id) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { android.util.Log.w("WeaveWidget", "Refresh failed for $id", e) }
            }
        }
        WeaveWidget.redrawAll(context)
        return Result.success()
    }

    companion object {
        const val REDRAW_ONLY = "redrawOnly"
    }
}
