package com.echoflow.weave.runtime

import com.echoflow.BuildConfig
import com.echoflow.data.AppDatabase
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.catalog.Catalog
import com.echoflow.weave.core.eval.HostEffect
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.Edits
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.program.WeaveProgram
import com.echoflow.weave.runtime.storage.WeaveBlockRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Where a block's deferred and outbound actions go (03 §7.4). Implemented by the chat screen's
 * Compose host: toasts, haptics, the clipboard, the confirm sheet for outbound actions, `!say`
 * as a user message, and full-screen mode.
 */
/** Hidden model requests for `!ask`, `lazy`, remix, repair and `!regen` (05 §8). */
interface WeaveModelLoop {
    fun handle(block: WeaveBlockController, effect: HostEffect)
}

interface WeaveHost {
    fun perform(block: WeaveBlockController, effect: HostEffect)
    fun rejectHaptic() {}
}

/**
 * One per chat screen (05 §4.1). Holds the block controllers in an LRU of 64 keyed by
 * `(messageId, blockKey)`, the catalog this build renders, and storage. Thread scope (01 §6.5):
 * blocks read each other's exports through [exportOf].
 */
class WeaveRuntime(
    private val db: AppDatabase,
    val registry: Set<String>,
    var host: WeaveHost? = null,
    /** One-shot markers (`appear`) of kept blocks, which have no `weave_blocks` row to hold them. */
    private val libraryFired: android.content.SharedPreferences? = null,
) {
    var modelLoop: WeaveModelLoop? = null

    /** Called with a kept block's id after its source, state or lazy parts are written: its widget redraws (05 §16.4). */
    var onLibraryChanged: (libraryId: String) -> Unit = {}

    /** Called after a chat `weave edit` is accepted so live-linked pinned widgets update immediately. */
    var onChatBlockEdited: (chatId: String, blockId: String, newSource: String, newTitle: String?, resetStates: Set<String>) -> Unit = { _, _, _, _, _ -> }

    /** "Script functions" (03 §10.12): read on every `js fn` call, so turning it off applies at once. */
    @Volatile var scriptsEnabled: () -> Boolean = { true }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val io = Dispatchers.IO
    /**
     * Storage writes outlive the screen: [close] flushes every controller and then cancels [scope],
     * so the final writes must not run on it or leaving within the save delay would drop them.
     */
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao = db.weaveBlockDao()
    private val storage = db.weaveStorageDao()
    /**
     * Block-id allocation is serialised for the whole process, not per runtime: two screens can
     * hold runtimes for the same chat (a navigation transition), and both must see each other's ids.
     */
    private val idLock = ID_LOCK

    /** The catalog this build can render: phase-filtered and limited to registered renderers (05 §3.3). */
    val catalog: Catalog = BuiltinCatalog.restrictedTo(4, BuildConfig.ECHO_UI_PHASE).registeredOnly(registry)

    init { synchronized(LIVE) { LIVE += this } }

    /** A widget wrote a kept block's state: an open Library copy takes it, so its next save keeps it. */
    private fun reloadLibrary(libraryId: String, stateJson: String) {
        controllers.values.filter { it.messageId == LIBRARY + libraryId }.forEach { it.reloadState(stateJson) }
    }

    /** A linked chat edit updated a kept block's source/state: an open Library copy reloads its program and state. */
    private fun reloadLibrarySource(libraryId: String, source: String, stateJson: String) {
        controllers.values.filter { it.messageId == LIBRARY + libraryId }.forEach { it.reloadLibraryRow(source, stateJson) }
    }

    private val controllers = object : LinkedHashMap<String, WeaveBlockController>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WeaveBlockController>): Boolean {
            val evict = size > 64
            if (evict) { eldest.value.close(); forgetStored(eldest.value.chatId) }
            return evict
        }
    }

    /** The same controller across recompositions while it stays in the LRU (05 §4.1). */
    fun controller(messageId: String?, chatId: String?, blockKey: Int): WeaveBlockController {
        val key = "${messageId ?: "live"}:$blockKey"
        return controllers.getOrPut(key) { WeaveBlockController(messageId, chatId, blockKey, this) }.also { c ->
            if (chatId != null && c.chatId == null) c.chatId = chatId
        }
    }

    /** Re-evaluates every live block (the Script functions setting changed). */
    fun redrawAll() {
        storedExports.clear() // an export may come from a script function
        controllers.values.forEach { it.redraw() }
    }

    /**
     * The block that runs `frame` effects (01 §15.4, T-452): the most visible composed block that
     * has any. Ties go to the earlier block.
     */
    fun frameOwner(): WeaveBlockController? = controllers.values
        .filter { it.onScreen && it.visibleFraction > 0f && it.session?.hasFrameEffects == true }
        .maxWithOrNull(compareBy<WeaveBlockController> { it.visibleFraction }.thenByDescending { it.blockKey })

    /** Live controllers of a chat, for exports and edits. */
    private fun live(chatId: String) = controllers.values.filter { it.chatId == chatId }

    /**
     * `id::name` from an earlier block's `export` (01 §6.5). A block on screen answers from its live
     * session; one that isn't composed (scrolled away, evicted, or not reached yet when a long chat
     * opens at the bottom) answers from its stored row, loaded once per chat.
     */
    fun exportOf(chatId: String?, blockId: String, name: String): WValue? {
        chatId ?: return null
        val c = live(chatId).firstOrNull { it.blockId == blockId }
        c?.session?.let { return exportFrom(it, name) }
        // a stored row is a fixed snapshot, so its exports are evaluated once and remembered until
        // the chat's rows are reloaded: a chain of blocks each reading the previous export twice
        // stays linear instead of re-evaluating every link on every read
        val key = "$chatId/$blockId::$name"
        if (key in storedExports) return storedExports[key]
        val s = storedSession(chatId, blockId) ?: return null
        val cuts = cycleCuts
        val v = exportFrom(s, name)
        // a value that passed through a cut cycle is partial: don't remember it
        if (cycleCuts == cuts) storedExports[key] = v
        return v
    }

    /** Bumped each time the cycle guard cuts a read short. */
    private var cycleCuts = 0

    /** Stored-row export values (see [exportOf]); cleared with the chat's stored rows. */
    private val storedExports = HashMap<String, WValue?>()

    private fun exportFrom(s: com.echoflow.weave.core.eval.Session, name: String): WValue? {
        val p = s.program
        return when {
            name.startsWith("$") && name.removePrefix("$") in p.exports.map { it.removePrefix("$") } -> s.state[name.removePrefix("$")]
            name in p.exports -> runCatching { s.binding(name) }.getOrNull()
            else -> null
        }
    }

    /** Stored rows per chat, for exports of blocks that aren't composed. */
    private val storedRows = HashMap<String, List<WeaveBlockRow>>()
    private val loadingRows = HashSet<String>()
    /** Sessions rebuilt from stored rows, by row id, with the row's `updatedAt`; least recently used go first. */
    private val storedSessions = object : LinkedHashMap<String, Pair<Long, com.echoflow.weave.core.eval.Session>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, com.echoflow.weave.core.eval.Session>>) = size > 32
    }
    /** Exports being resolved from stored rows, so `a::x` ↔ `b::y` can't recurse forever. */
    private val resolving = HashSet<String>()

    private fun storedSession(chatId: String, blockId: String): com.echoflow.weave.core.eval.Session? {
        val rows = storedRows[chatId]
        if (rows == null) {
            if (loadingRows.add(chatId)) scope.launch {
                val loaded = runCatching { withContext(io) { dao.forChat(chatId) } }.getOrDefault(emptyList())
                storedRows[chatId] = loaded
                // values worked out while the rows were missing are stale now
                storedExports.keys.removeAll { it.startsWith("$chatId/") }
                loadingRows.remove(chatId)
                exportsChanged(chatId, null)
            }
            return null
        }
        val row = rows.lastOrNull { it.blockId == blockId } ?: return null
        storedSessions[row.id]?.let { (at, s) -> if (at == row.updatedAt) return s }
        val program = Compiler.compile(row.source, catalog)
        // this block's own `id::name` reads resolve like a live block's, through the runtime
        val ctx = com.echoflow.weave.core.eval.EvalContext(exports = { b, n -> exportGuarded(chatId, b, n) }, js = storedJs)
        val s = runCatching {
            com.echoflow.weave.core.eval.Session(program, ctx, catalog).also { it.restore(StateCodec.decodeState(program, row.stateJson)) }
        }.getOrNull() ?: return null
        storedSessions[row.id] = row.updatedAt to s
        return s
    }

    /**
     * `js fn` for blocks that aren't on screen but whose exports are read. One QuickJS runtime
     * serves them all: its globals are frozen, so no call can leave state for another (03 §10.12).
     */
    private var storedQuickJs: com.echoflow.weave.js.QuickJsHost? = null
    private val storedJs = object : com.echoflow.weave.core.eval.JsHost {
        override fun call(name: String, params: List<String>, source: String, argsJson: String): com.echoflow.weave.core.eval.JsResult {
            if (!scriptsEnabled()) return com.echoflow.weave.core.eval.JsResult.Ok("null")
            val host = synchronized(this) { storedQuickJs ?: com.echoflow.weave.js.QuickJsHost().also { storedQuickJs = it } }
            return host.call(name, params, source, argsJson)
        }
        override fun close() { synchronized(this) { storedQuickJs?.close(); storedQuickJs = null } }
    }

    private fun exportGuarded(chatId: String, blockId: String, name: String): WValue? {
        val key = "$chatId/$blockId::$name"
        if (!resolving.add(key)) { cycleCuts++; return null }
        try { return exportOf(chatId, blockId, name) } finally { resolving.remove(key) }
    }

    /**
     * An exporting block changed (or stored rows arrived): blocks of the chat that read `id::name`
     * re-evaluate. [from] is the block that changed, skipped.
     */
    fun exportsChanged(chatId: String?, from: WeaveBlockController?) {
        chatId ?: return
        // a remembered stored export may read the block that just changed (`a::$amount * 2`)
        storedExports.keys.removeAll { it.startsWith("$chatId/") }
        live(chatId).forEach { if (it !== from) it.exportsChanged() }
    }

    /** A controller left the cache: its stored row is now the latest copy, so reload rows. */
    private fun forgetStored(chatId: String?) {
        chatId ?: return
        storedRows.remove(chatId)?.forEach { storedSessions.remove(it.id) }
        storedExports.keys.removeAll { it.startsWith("$chatId/") }
    }

    private val library = db.weaveLibraryDao()

    /**
     * The stored row for a block. A `library:<id>` key is a kept block (01 §23.5): it comes back
     * as an in-memory row whose state saves go to `weave_library`.
     */
    suspend fun loadRow(messageId: String, blockKey: Int): WeaveBlockRow? = if (isArchived(messageId)) null else withContext(io) {
        if (messageId.startsWith(LIBRARY)) {
            val l = library.get(messageId.removePrefix(LIBRARY)) ?: return@withContext null
            WeaveBlockRow(
                id = messageId, chatId = "", messageId = messageId, blockKey = blockKey, blockId = "b1", version = 1, form = "source",
                source = l.source, stateJson = l.stateJson, historyJson = "[]", lazyJson = l.lazyJson, queryJson = "{}", consentJson = "{}",
                firedJson = libraryFired?.getString(messageId, null) ?: "{}", askLogJson = "[]", uiStateJson = "{}",
                createdAt = l.createdAt, updatedAt = l.updatedAt,
            )
        } else dao.get(messageId, blockKey)
    }

    /** "Keep in Library" (01 §23.5): source and state of the current version (preserving widget state when updating an existing linked row). */
    fun keep(controller: WeaveBlockController, context: android.content.Context? = null): String? {
        val p = controller.program ?: return null
        val s = controller.session ?: return null
        val now = System.currentTimeMillis()
        val chatId = controller.chatId
        val blockId = controller.blockId
        val appCtx = context?.applicationContext
        val existingLinked = if (appCtx != null && chatId != null && blockId != null) {
            com.echoflow.weave.widget.WeaveWidgets.linkedLibraryIds(appCtx, chatId, blockId).firstOrNull()
        } else null
        val id = existingLinked ?: java.util.UUID.randomUUID().toString()
        val source = controller.source()
        val title = p.header.title ?: "Block"
        val icon = p.header.icon ?: "widgets"
        val encodedState = StateCodec.encodeState(p, s.state)
        val lazyJson = controller.lazyJson()
        writes.launch {
            com.echoflow.weave.widget.WeaveWidgets.lock(id).withLock {
                val existing = if (existingLinked != null) library.get(id) else null
                val row = if (existing != null) {
                    existing.copy(
                        title = title,
                        icon = icon,
                        source = source,
                        lazyJson = lazyJson,
                        updatedAt = now,
                    )
                } else {
                    com.echoflow.weave.runtime.storage.WeaveLibraryRow(
                        id = id,
                        title = title,
                        icon = icon,
                        source = source,
                        stateJson = encodedState,
                        lazyJson = lazyJson,
                        pinnedWidgetId = null,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
                library.upsert(row)
                if (appCtx != null && chatId != null && blockId != null) {
                    com.echoflow.weave.widget.WeaveWidgets.linkChatBlock(appCtx, chatId, blockId, id)
                }
            }
        }
        return id
    }

    fun observeLibrary() = library.observeAll()
    fun deleteFromLibrary(id: String) {
        val prefix = LIBRARY + id + ":"
        controllers.keys.filter { it.startsWith(prefix) }.forEach { k -> controllers.remove(k)?.close() }
        writes.launch { library.delete(id); onLibraryChanged(id) }
    }

    /** Inserts the row for a block whose fence just closed (05 §9.3); returns the stored row. */
    suspend fun createRow(controller: WeaveBlockController, program: WeaveProgram, source: String): WeaveBlockRow? {
        val messageId = controller.messageId ?: return null
        // The reply row may not be written yet when the fence closes: wait for it (FK, 05 §9.1).
        repeat(20) { attempt ->
            val chatId = controller.chatId
            if (chatId != null) {
                val row = runCatching { insertRow(controller, messageId, chatId, program, source) }.getOrNull()
                if (row != null) return row
            }
            kotlinx.coroutines.delay(500L + attempt * 250L)
        }
        return null
    }

    private suspend fun insertRow(controller: WeaveBlockController, messageId: String, chatId: String, program: WeaveProgram, source: String): WeaveBlockRow? {
        return idLock.withLock {
            withContext(io) {
                dao.get(messageId, controller.blockKey)?.let { return@withContext it }
                val used = dao.blockIds(chatId).toSet()
                val id = program.header.id?.takeIf { it !in used } ?: generateSequence(1) { it + 1 }.map { "b$it" }.first { it !in used }
                val now = System.currentTimeMillis()
                val row = WeaveBlockRow(
                    id = java.util.UUID.randomUUID().toString(), chatId = chatId, messageId = messageId,
                    blockKey = controller.blockKey, blockId = id, version = 1, form = "source",
                    source = withHeaderId(source, id),
                    stateJson = StateCodec.encodeState(program, controller.session?.state ?: emptyMap()),
                    historyJson = "[]", lazyJson = "{}", queryJson = "{}", consentJson = "{}",
                    firedJson = "{}", askLogJson = "[]", uiStateJson = "{}", createdAt = now, updatedAt = now,
                )
                if (storage.createBlock(row)) row else dao.get(messageId, controller.blockKey)
            }
        }
    }

    fun saveState(rowId: String, stateJson: String) {
        writes.launch {
            if (rowId.startsWith(LIBRARY)) {
                library.updateState(rowId.removePrefix(LIBRARY), stateJson, System.currentTimeMillis())
                onLibraryChanged(rowId.removePrefix(LIBRARY))
            } else dao.updateState(rowId, stateJson, "[]", System.currentTimeMillis())
        }
    }

    fun saveFired(rowId: String, firedJson: String) {
        if (rowId.startsWith(LIBRARY)) { libraryFired?.edit()?.putString(rowId, firedJson)?.apply(); return }
        writes.launch { dao.updateFired(rowId, firedJson, System.currentTimeMillis()) }
    }

    fun saveUiState(rowId: String, uiJson: String) {
        writes.launch { dao.updateUiState(rowId, uiJson, System.currentTimeMillis()) }
    }

    fun saveAskLog(rowId: String, json: String) { writes.launch { dao.updateAskLog(rowId, json, System.currentTimeMillis()) } }
    fun saveLazy(rowId: String, json: String) {
        writes.launch {
            if (rowId.startsWith(LIBRARY)) {
                library.updateLazy(rowId.removePrefix(LIBRARY), json, System.currentTimeMillis())
                onLibraryChanged(rowId.removePrefix(LIBRARY))
            } else dao.updateLazy(rowId, json, System.currentTimeMillis())
        }
    }
    fun saveQueries(rowId: String, json: String) { writes.launch { dao.updateQueries(rowId, json, System.currentTimeMillis()) } }
    fun saveConsent(rowId: String, json: String) { writes.launch { dao.updateConsent(rowId, json, System.currentTimeMillis()) } }

    fun saveVersion(rowId: String, version: Int, source: String, cause: String) {
        if (rowId.startsWith(LIBRARY)) {
            writes.launch {
                library.updateSource(rowId.removePrefix(LIBRARY), source, System.currentTimeMillis())
                onLibraryChanged(rowId.removePrefix(LIBRARY))
            }
            return
        }
        writes.launch { storage.newVersion(rowId, version, source, cause, System.currentTimeMillis()) }
    }

    suspend fun versions(rowId: String) = withContext(io) { db.weaveVersionDao().forBlock(rowId) }

    /**
     * Applies an edit fence (02 §11, 05 §5.2) from message [fromMessageId] to the chat's block
     * [targetId] once, when the fence closes. Returns the target's title, or null when no block
     * matched or the edit was rejected.
     */
    suspend fun applyEdit(chatId: String, targetId: String, body: String, fromMessageId: String, fenceKey: Int): EditOutcome {
        val mark = "edit:$fromMessageId:$fenceKey"
        val row = withContext(io) { dao.forChat(chatId).lastOrNull { it.blockId == targetId } } ?: return EditOutcome.NoTarget
        val title = Compiler.compile(row.source, catalog).header.title ?: targetId
        if (row.firedJson.contains("\"$mark\"")) return EditOutcome.Applied(title)
        val liveCtl = live(chatId).firstOrNull { it.blockId == targetId }
        val base = liveCtl?.session?.program ?: Compiler.compile(row.source, catalog)
        val r = withContext(Dispatchers.Default) { Edits.apply(base, body, catalog) }
        val fired = addFlag(row.firedJson, mark)
        withContext(io) { dao.updateFired(row.id, fired, System.currentTimeMillis()) }
        if (!r.accepted) return EditOutcome.Rejected(title, r.rejection ?: "rejected")
        val source = withHeaderId(r.program.print(catalog), targetId)
        withContext(io) { storage.newVersion(row.id, row.version + 1, source, "edit", System.currentTimeMillis()) }
        // `reset` applies once, when the edit is accepted (02 §11.3): clear the stored values now,
        // so a block that isn't on screen re-initialises them and later changes are kept
        // (also when the block's controller exists but hasn't loaded its session yet)
        if (liveCtl?.session == null && r.resetStates.isNotEmpty()) {
            val stored = StateCodec.decode(row.stateJson) as? com.echoflow.weave.core.eval.WRec
            if (stored != null && r.resetStates.any { it in stored.fields }) {
                val kept = com.echoflow.weave.core.eval.WRec(LinkedHashMap(stored.fields.filterKeys { it !in r.resetStates }))
                withContext(io) { dao.updateState(row.id, StateCodec.encode(kept), row.historyJson, System.currentTimeMillis()) }
            }
        }
        liveCtl?.applyEdit(r, row.version + 1, fired)
        onChatBlockEdited(chatId, targetId, source, r.program.header.title, r.resetStates)
        // stored copies of this chat's rows are now stale: reload them, and let readers of the
        // edited block's exports re-evaluate
        forgetStored(chatId)
        exportsChanged(chatId, null)
        return EditOutcome.Applied(title)
    }

    sealed interface EditOutcome {
        data object NoTarget : EditOutcome
        data class Applied(val title: String) : EditOutcome
        data class Rejected(val title: String, val why: String) : EditOutcome
    }

    fun dispatch(controller: WeaveBlockController, effect: HostEffect) {
        // hidden model requests go to the model loop; everything else to the UI host
        if (effect.kind in MODEL_ACTIONS) {
            val loop = modelLoop
            // the Library (and any host without a model) can't run hidden requests: say so
            if (loop == null) controller.flashChip("Live updates work in chat") else loop.handle(controller, effect)
        } else host?.perform(controller, effect)
    }

    fun close() {
        synchronized(LIVE) { LIVE -= this }
        controllers.values.forEach { it.close() }
        controllers.clear()
        storedJs.close()
        scope.cancel()
    }

    companion object {
        private val ID_LOCK = Mutex()

        /** Runtimes on screen now, so a widget's write reaches an open Library block (05 §16.4). */
        private val LIVE = java.util.Collections.newSetFromMap(java.util.WeakHashMap<WeaveRuntime, Boolean>())

        /** Called after a widget saves a kept block's state; delivered on the main thread. */
        fun libraryStateWritten(libraryId: String, stateJson: String) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                synchronized(LIVE) { LIVE.toList() }.forEach { it.reloadLibrary(libraryId, stateJson) }
            }
        }

        /** Called after a linked chat edit updates a kept block's source/state; delivered on the main thread. */
        fun libraryRowUpdated(libraryId: String, source: String, stateJson: String) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                synchronized(LIVE) { LIVE.toList() }.forEach { it.reloadLibrarySource(libraryId, source, stateJson) }
            }
        }
        private const val ARCHIVED = "#version:"

        /** The controller key for an older answer version: it never gets or reads a stored row. */
        fun archivedKey(messageId: String, version: Int) = "$messageId$ARCHIVED$version"
        fun isArchived(messageId: String?) = messageId?.contains(ARCHIVED) == true
        const val LIBRARY = "library:"
        private val MODEL_ACTIONS = setOf("ask", "refresh", "regen", "tool", "ai")
        private val HEADER = Regex("""^@weave\s+(\d+)([^\n]*)""")

        /** Ensures the stored source's header carries the thread id, so later edits can target it. */
        /** 02 §7: a header id is `[a-z][a-z0-9_]{0,31}`. */
        fun validBlockId(id: String) = Regex("[a-z][a-z0-9_]{0,31}").matches(id)

        /**
         * 02 §11.1 (T-107): the body of an edit fence whose target the thread doesn't have,
         * as a new block with that id. `-name` deletions have nothing to delete and are dropped.
         */
        /**
         * 02 §11.4 (T-107): an edit for a block the thread doesn't have. With a `root` it is that new
         * block, its deletions dropped (they name nothing yet); without one it stays a code fence
         * (null). Statements are read with the parser, so a raw string line that starts with `-` is
         * kept.
         */
        fun newBlockFromEdit(body: String, id: String): String? {
            val stmts = com.echoflow.weave.core.program.Compiler.parseLines(com.echoflow.weave.core.lex.Normalize.body(body)).mapNotNull { it.stmt }
            if (stmts.none { it is com.echoflow.weave.core.parse.Binding && it.name == "root" }) return null
            val base = com.echoflow.weave.core.program.Compiler.compile("@weave 1 id: $id", com.echoflow.weave.core.catalog.BuiltinCatalog)
            val built = com.echoflow.weave.core.program.Edits.apply(base, body, com.echoflow.weave.core.catalog.BuiltinCatalog).program
            return withHeaderId(built.print(com.echoflow.weave.core.catalog.BuiltinCatalog), id)
        }

        fun withHeaderId(source: String, id: String): String {
            val m = HEADER.find(source)
            if (m == null) return "@weave 1 id: $id\n$source"
            val attrs = m.groupValues[2]
            val existing = headerIdRange(attrs)
            // the thread may have given this block a different id than the model wrote (a reused
            // id); the stored header must name the id the row is stored under, or later edits
            // would target the other block
            if (existing != null) {
                if (attrs.substring(existing) == id) return source
                val fixed = attrs.replaceRange(existing, id)
                return source.replaceRange(m.range, "@weave ${m.groupValues[1]}$fixed")
            }
            return source.replaceRange(m.range, "@weave ${m.groupValues[1]} id: $id$attrs")
        }

        /** The range of the `id:` value in header attributes, skipping quoted text (a title saying "id: x"). */
        private fun headerIdRange(attrs: String): IntRange? {
            var i = 0
            var quote: Char? = null
            while (i < attrs.length) {
                val c = attrs[i]
                when {
                    quote != null -> { if (c == '\\') i++ else if (c == quote) quote = null }
                    c == '"' || c == '\'' -> quote = c
                    attrs.startsWith("id", i) && (i == 0 || !attrs[i - 1].isLetterOrDigit() && attrs[i - 1] != '_') -> {
                        var k = i + 2
                        while (k < attrs.length && attrs[k] == ' ') k++
                        if (k < attrs.length && attrs[k] == ':') {
                            k++
                            while (k < attrs.length && attrs[k] == ' ') k++
                            val start = k
                            while (k < attrs.length && (attrs[k].isLetterOrDigit() || attrs[k] == '_' || attrs[k] == '-')) k++
                            if (k > start) return start until k
                        }
                    }
                }
                i++
            }
            return null
        }

        fun addFlag(json: String, flag: String): String {
            val rec = StateCodec.decode(json) as? com.echoflow.weave.core.eval.WRec ?: com.echoflow.weave.core.eval.WRec(LinkedHashMap())
            val m = LinkedHashMap(rec.fields); m[flag] = com.echoflow.weave.core.eval.WBool.TRUE
            return StateCodec.encode(com.echoflow.weave.core.eval.WRec(m))
        }

        fun hasFlag(json: String, flag: String) = (StateCodec.decode(json) as? com.echoflow.weave.core.eval.WRec)?.fields?.get(flag) == com.echoflow.weave.core.eval.WBool.TRUE
    }
}
