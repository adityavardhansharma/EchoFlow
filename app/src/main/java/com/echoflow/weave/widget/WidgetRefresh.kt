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
import com.echoflow.weave.core.eval.Place
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WImage
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.eval.weaveEquals
import com.echoflow.weave.core.program.AiSchema
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.program.WeaveProgram
import com.echoflow.weave.core.prompt.HiddenPrompts
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.runtime.AiReply
import com.echoflow.weave.runtime.AiRequest
import com.echoflow.weave.runtime.ModelLoop
import com.echoflow.weave.runtime.WeaveAppAi
import com.echoflow.weave.runtime.WeaveTool
import com.echoflow.weave.runtime.WeaveTools
import com.echoflow.weave.runtime.storage.WeaveLibraryRow
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneOffset

/**
 * A widget's background refresh: every 15 minutes it catches up `every(≥ 15m)` effects due since
 * the last refresh, runs consented queries (`web.fetch`, `web.search`, `web.read`), runs consented
 * daily-capped `!ai(...)` briefings (via Cloud OR free offline On-Device LiteRT), and saves state.
 */
object WidgetRefresh {
    /** Tools & background capabilities a widget may run after consent at pin time. */
    val TOOLS = setOf("web.fetch", "web.search", "web.read", "ai.refresh")

    /** Daily safety caps for background scheduled `!ai(...)` widget refreshes. */
    const val MAX_CLOUD_AI_RUNS_PER_DAY = 12
    const val MAX_LOCAL_AI_RUNS_PER_DAY = 96
    const val MAX_AI_CHAIN = 4

    /** Shown in place of a query's value when it has never run in the widget. */
    const val NOT_LOADED = "Open EchoFlow to load"

    fun queryCacheKey(stmt: String, widgetSize: String?): String =
        if (widgetSize.isNullOrBlank()) stmt else "$stmt@$widgetSize"

    /** A session of [row] whose queries read [cache] and report what they ask for to [onQuery]. */
    fun session(
        row: WeaveLibraryRow,
        cache: Map<String, WValue>,
        widgetSize: String? = null,
        onQuery: (stmt: String, tool: String, args: WValue, everyMs: Long?) -> Unit = { _, _, _, _ -> },
    ): Pair<WeaveProgram, Session> {
        val program = Compiler.compile(row.source, BuiltinCatalog)
        val ctx = EvalContext(
            widgetSize = widgetSize,
            queryValue = { stmt, tool, args, every ->
                onQuery(stmt, tool, args, every)
                val sizedEntry = widgetSize?.let { cache[queryCacheKey(stmt, it)] as? WRec }
                val entry = sizedEntry ?: (cache[stmt] as? WRec)
                (entry?.get("rec") as? WRec) ?: ModelLoop.queryRecord(WNull, false, NOT_LOADED)
            },
        )
        val session = Session(program, ctx)
        session.restore(StateCodec.decodeState(program, row.stateJson))
        session.markAppeared()
        return program to session
    }

    /**
     * Drains and executes pending `HostEffect("ai", ...)` calls on [session], including any
     * follow-up `!ai(...)` calls enqueued by `then:`, `onError:`, or `on change` continuations
     * (capped at [MAX_AI_CHAIN]). Shared by Quick-Overlay and scheduled refresh.
     */
    suspend fun executePendingAi(
        session: Session,
        runAi: suspend (AiRequest, (String) -> Unit) -> AiReply,
        engineOverride: String = "auto",
        extraImageUri: String? = null,
        onPartial: (String) -> Unit = {},
        maxCalls: Int = MAX_AI_CHAIN,
    ): Int {
        var ran = 0
        while (ran < maxCalls) {
            val pending = session.outbox.filter { it.kind == "ai" }.toList()
            if (pending.isEmpty()) break
            session.outbox.removeAll { it.kind == "ai" }
            var progressed = false
            for (eff in pending) {
                if (ran >= maxCalls) break
                val prompt = (eff.args.getOrNull(0) ?: eff.named["prompt"])?.let { (it as? WStr)?.v }?.trim().orEmpty()
                if (prompt.isEmpty()) continue
                val intoRaw = (eff.named["into"] ?: eff.args.getOrNull(1))?.let { (it as? WStr)?.v } ?: continue
                val intoPlace = session.parsePlace(intoRaw) ?: Place(intoRaw.removePrefix("$"), emptyList())
                val schema = eff.named["schema"]?.takeIf { it != WNull }
                val customSys = (eff.named["system"] as? WStr)?.v
                val effEngine = when (val eng = eff.named["engine"]) {
                    is WSym -> eng.name
                    is WStr -> eng.v
                    else -> "auto"
                }
                val finalEngine = if (engineOverride != "auto") engineOverride else effEngine
                val imageUri = extraImageUri ?: when (val img = eff.named["image"]) {
                    is WImage -> img.uri
                    else -> null
                }
                val messages = ((eff.named["messages"] as? WList)?.items ?: emptyList()).mapNotNull { item ->
                    when (item) {
                        is WRec -> {
                            val role = (item["role"] as? WStr)?.v ?: (item["role"] as? WSym)?.name ?: "user"
                            val content = (item["content"] as? WStr)?.v ?: (item["text"] as? WStr)?.v ?: return@mapNotNull null
                            role to content
                        }
                        is WStr -> "user" to item.v
                        else -> null
                    }
                }
                val req = AiRequest(
                    prompt = prompt,
                    systemPrompt = HiddenPrompts.aiSystemPrompt(customSys, schema?.let { AiSchema.describe(it) }),
                    messages = messages,
                    imageUri = imageUri,
                    enginePreference = finalEngine,
                )
                val reply = runAi(req, onPartial)
                val rec = if (reply.error != null || reply.text == null) {
                    ModelLoop.aiRecord(WNull, "", false, reply.error ?: "AI failed", reply.engine)
                } else {
                    val checked = AiSchema.parseChecked(reply.text, schema, session.ctx.formatter)
                    if (checked.error != null) {
                        ModelLoop.aiRecord(WNull, reply.text.trim(), false, checked.error, reply.engine)
                    } else {
                        ModelLoop.aiRecord(checked.value, reply.text.trim(), false, null, reply.engine)
                    }
                }
                session.completeAsync(
                    intoPlace,
                    rec,
                    eff.named["then"]?.takeIf { it != WNull },
                    eff.named["onError"]?.takeIf { it != WNull },
                    fromEffect = eff.fromEffect,
                )
                ran++
                progressed = true
            }
            if (!progressed) break
        }
        session.outbox.removeAll { it.kind == "ai" }
        return ran
    }

    /** Per-block refresh serialization so overlapping periodic + manual refreshes never overwrite newer query results. */
    private val refreshLocks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()
    private fun refreshLock(libraryId: String): kotlinx.coroutines.sync.Mutex =
        refreshLocks.getOrPut(libraryId) { kotlinx.coroutines.sync.Mutex() }

    /** Refreshes one kept block's widget data. Set [forceQueries] for manual 1-tap refresh to bypass query cache TTLs. */
    suspend fun refresh(
        context: Context,
        libraryId: String,
        now: Long = System.currentTimeMillis(),
        tools: Map<String, WeaveTool> = defaultTools(context),
        aiRunner: (suspend (AiRequest, (String) -> Unit) -> AiReply)? = null,
        forceQueries: Boolean = false,
    ): Boolean = refreshLock(libraryId).withLock {
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val prefs = WeaveWidgets.prefs(context)
        val cache = LinkedHashMap(WeaveWidgets.queryCache(context, libraryId).fields)
        val allowed = WeaveWidgets.consented(context, libraryId)

        val ranArgs = HashMap<String, WValue>()
        var totalQueriesRun = 0
        var querySucceeded = false
        val maxEntries = Limits.QUERIES_PER_BLOCK * (WidgetSizeClass.entries.size + 1)

        suspend fun runDueQueries(): Boolean {
            var didQuery = false
            while (totalQueriesRun < maxEntries) {
                val row = dao.get(libraryId) ?: break
                val requests = LinkedHashMap<String, Triple<String, WValue, Long?>>()
                val (prog, baseSession) = session(row, cache, widgetSize = WidgetSizeClass.LARGE.id) { stmt, tool, args, every ->
                    requests[stmt] = Triple(tool, args, every)
                }
                baseSession.nodes()
                if ("widget" in prog.bindings || row.source.contains("widgetSize")) {
                    for (sc in WidgetSizeClass.entries) {
                        val (_, ws) = session(row, cache, widgetSize = sc.id) { stmt, tool, args, every ->
                            val baseReq = requests[stmt]
                            // Store a separate size-keyed entry whenever widgetSize alters the query arguments or query only exists in widget
                            val key = if (baseReq == null || !weaveEquals(baseReq.second, args)) queryCacheKey(stmt, sc.id) else stmt
                            requests[key] = Triple(tool, args, every)
                        }
                        ws.widgetRoot()
                    }
                }
                val next = requests.entries.firstOrNull { (cacheKey, req) ->
                    val alreadyRanSameArgs = ranArgs[cacheKey]?.let { weaveEquals(it, req.second) } == true
                    !alreadyRanSameArgs && req.first in allowed && tools[req.first] != null &&
                        (forceQueries || due(cache[cacheKey] as? WRec, req.second, req.third, now))
                } ?: break
                val (cacheKey, req) = next.key to next.value
                ranArgs[cacheKey] = req.second
                totalQueriesRun++
                val (toolName, args, _) = req
                if (toolName == "web.read" && !WeaveTools.readAllowed(args, knownText(row, cache))) continue
                val previous = ((cache[cacheKey] as? WRec)?.get("rec") as? WRec)?.get("value") ?: WNull
                val result = runCatching { tools.getValue(toolName).run(args) }
                if (result.exceptionOrNull() is kotlinx.coroutines.CancellationException) throw result.exceptionOrNull()!!
                if (result.isSuccess) querySucceeded = true
                val rec = result.fold({ ModelLoop.queryRecord(it, false, null) }, { ModelLoop.queryRecord(previous, false, it.message?.take(120) ?: "Failed") })
                cache[cacheKey] = WRec.of("args" to args, "rec" to rec, "at" to WNum.of(now.toDouble()))
                didQuery = true
            }
            return didQuery
        }

        // 1. Run due queries FIRST so scheduled `!ai` briefings summarize fresh web data rather than stale cache
        var queried = runDueQueries()

        // 2. Effects (+ consented scheduled !ai refreshes), under the block's lock with device.isWidget == true
        val stateChanged = WeaveWidgets.lock(libraryId).withLock {
            val row = dao.get(libraryId) ?: return@withLock false
            val anchor = prefs.getLong("anchor:$libraryId", now)
            val last = prefs.getLong("last:$libraryId", anchor).coerceAtLeast(anchor)
            val (program, session) = session(row, cache, widgetSize = WidgetSizeClass.LARGE.id)
            val beforeState = LinkedHashMap(session.state)
            val before = StateCodec.encodeState(program, session.state)
            session.catchUpEvery(last - anchor, now - anchor, WidgetProfile.MIN_EVERY_MS, WidgetProfile.MAX_CATCH_UP_RUNS)
            if (forceQueries && "ai.refresh" in allowed && session.outbox.none { it.kind == "ai" }) {
                session.triggerScheduledEveryOnce(WidgetProfile.MIN_EVERY_MS)
            }

            if (session.outbox.any { it.kind == "ai" } && "ai.refresh" in allowed) {
                val dayKey = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate().toString()
                val cloudKey = "aicnt_cloud:$libraryId:$dayKey"
                val localKey = "aicnt_local:$libraryId:$dayKey"
                var cloudUsed = prefs.getInt(cloudKey, 0)
                var localUsed = prefs.getInt(localKey, 0)
                val appAi by lazy { WeaveAppAi(context) }
                val runner: suspend (AiRequest, (String) -> Unit) -> AiReply = aiRunner ?: { req, cb -> appAi.runAi(req, cb) }
                executePendingAi(
                    session = session,
                    runAi = { req, cb ->
                        // Resolve which engine will actually execute BEFORE charging daily cloud vs local budget
                        val effectiveEngine = if (aiRunner != null) {
                            if (req.enginePreference == "local") "local" else "cloud"
                        } else {
                            appAi.resolveModel(req.enginePreference)?.second ?: req.enginePreference
                        }
                        if (effectiveEngine == "local") {
                            if (localUsed >= MAX_LOCAL_AI_RUNS_PER_DAY) {
                                AiReply(null, "local", "Daily local widget AI refresh limit reached ($MAX_LOCAL_AI_RUNS_PER_DAY/day)")
                            } else {
                                localUsed++
                                prefs.edit().putInt(localKey, localUsed).apply()
                                runner(req, cb)
                            }
                        } else {
                            if (cloudUsed >= MAX_CLOUD_AI_RUNS_PER_DAY) {
                                AiReply(null, effectiveEngine, "Daily cloud widget AI refresh limit reached ($MAX_CLOUD_AI_RUNS_PER_DAY/day)")
                            } else {
                                cloudUsed++
                                prefs.edit().putInt(cloudKey, cloudUsed).apply()
                                val reply = runner(req, cb)
                                // If auto mode fell back to local execution, record against local quota too
                                if (reply.engine == "local" && effectiveEngine != "local") {
                                    localUsed++
                                    prefs.edit().putInt(localKey, localUsed).apply()
                                }
                                reply
                            }
                        }
                    },
                )
            } else {
                session.outbox.removeAll { it.kind == "ai" }
            }

            val after = StateCodec.encodeState(program, session.state)
            if (after != before) {
                // Re-read row in case an open Library block was edited while AI ran; merge only keys changed by this refresh
                val latest = dao.get(libraryId)
                val finalJson = if (latest != null && latest.stateJson != row.stateJson) {
                    val merged = LinkedHashMap(StateCodec.decodeState(program, latest.stateJson, session.ctx.formatter))
                    for ((k, v) in session.state) {
                        if (beforeState[k] != v) merged[k] = v
                    }
                    StateCodec.encodeState(program, merged)
                } else after
                dao.updateState(libraryId, finalJson, now)
                com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, finalJson)
            }
            prefs.edit().putLong("last:$libraryId", now).apply()
            after != before
        }

        // 3. If scheduled effects changed state, re-check for any newly due state-dependent queries
        if (stateChanged && runDueQueries()) {
            queried = true
        }
        if (queried) WeaveWidgets.saveQueryCache(context, libraryId, WRec(cache))
        if (stateChanged || querySucceeded) {
            prefs.edit().putLong("dataAt:$libraryId", now).apply()
        }
        stateChanged || queried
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
        return now - at >= maxOf(everyMs, WidgetProfile.MIN_EVERY_MS) - 60_000L
    }

    private fun knownText(row: WeaveLibraryRow, cache: Map<String, WValue>) =
        row.source + "\n" + cache.values.joinToString("\n") { ((it as? WRec)?.get("rec") as? WRec)?.get("value")?.let { v -> StateCodec.encode(v) } ?: "" }

    private fun defaultTools(context: Context): Map<String, WeaveTool> {
        val settings = SettingsRepository(context.applicationContext)
        return mapOf(
            "web.fetch" to WeaveTools.webFetch,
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
 * The widget worker: every 15 minutes it refreshes each pinned block (effects, queries, and
 * consented AI briefings) and redraws; with [REDRAW_ONLY] it just redraws.
 */
class WeaveWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        inputData.getIntArray(FORGET)?.let { ids ->
            WeaveWidgets.forget(context, ids)
            return Result.success()
        }
        if (WeaveWidgets.widgetIds(context).isEmpty()) {
            WeaveWidgets.cancelRefresh(context)
            return Result.success()
        }
        val manualId = inputData.getString(MANUAL_LIBRARY_ID)
        if (!manualId.isNullOrBlank()) {
            try { WidgetRefresh.refresh(context, manualId, forceQueries = true) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { android.util.Log.w("WeaveWidget", "Manual refresh failed for $manualId", e) }
            WeaveWidget.redrawAll(context)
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
        const val FORGET = "forget"
        const val MANUAL_LIBRARY_ID = "manualLibraryId"
    }
}
