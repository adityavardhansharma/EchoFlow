package com.echoflow.weave.core.eval

import com.echoflow.weave.core.Limits
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.catalog.Catalog
import com.echoflow.weave.core.check.Diag
import com.echoflow.weave.core.check.Diagnostic
import com.echoflow.weave.core.parse.Binding
import com.echoflow.weave.core.parse.BinaryOp
import com.echoflow.weave.core.parse.Call
import com.echoflow.weave.core.parse.CallKind
import com.echoflow.weave.core.parse.Effect
import com.echoflow.weave.core.parse.Expr
import com.echoflow.weave.core.parse.Index
import com.echoflow.weave.core.parse.InterpPart
import com.echoflow.weave.core.parse.Lambda
import com.echoflow.weave.core.parse.ListLit
import com.echoflow.weave.core.parse.Member
import com.echoflow.weave.core.parse.Name
import com.echoflow.weave.core.parse.Qualified
import com.echoflow.weave.core.parse.RecLit
import com.echoflow.weave.core.parse.Span
import com.echoflow.weave.core.parse.StateRef
import com.echoflow.weave.core.parse.Str
import com.echoflow.weave.core.parse.Ternary
import com.echoflow.weave.core.parse.Unary
import com.echoflow.weave.core.program.EditResult
import com.echoflow.weave.core.program.WeaveProgram

/** Something a deferred or outbound action asked the host to do (recorded; 03 §7.4). */
data class HostEffect(
    val kind: String,
    val args: List<WValue>,
    val named: Map<String, WValue>,
    val fromEffect: Boolean = false,
)

/**
 * A pure, single-threaded block runtime for the JVM: the part of `weave-runtime` (05 §4) that
 * needs no Android — state, transactions, local actions, history, change/appear/every effects with
 * the 8-firing cap, and a virtual clock for debounce, `every` and `!after`. Deferred actions are
 * recorded in [outbox] for the host. Used by the conformance tests and the eval harness.
 */
class Session(
    program: WeaveProgram,
    val ctx: EvalContext = EvalContext(),
    val catalog: Catalog = BuiltinCatalog,
) {
    var program: WeaveProgram = program
        private set
    val state = LinkedHashMap<String, WValue>()
    val diagnostics = ArrayList<Diagnostic>()
    val outbox = ArrayList<HostEffect>()
    /** History entries: state maps before and after (03 §7.5). */
    private val undo = ArrayDeque<Pair<Map<String, WValue>, Map<String, WValue>>>()
    private val redo = ArrayDeque<Pair<Map<String, WValue>, Map<String, WValue>>>()
    val historySize get() = undo.size
    val redoSize get() = redo.size
    /** Gesture transactions discarded because they read a waiting state; the host gives the reject haptic. */
    var rejectedTaps = 0
        private set
    private var effectLoopReported = false
    private var appeared = false

    /** Virtual time in ms, advanced by [advance]. */
    var clock = 0L
        private set
    private data class Timer(val at: Long, val id: String, val run: () -> Unit, val repeat: Long = 0)
    private val timers = ArrayList<Timer>()

    init {
        sync(program)
    }

    /**
     * Takes a newer version of a streaming block (05 §4.2 `StateStore.sync`). While the block is
     * incomplete, a declared state is initialised only once everything its initial expression
     * reaches has arrived (03 §7.1); until then it is *waiting* (absent). At fence close every
     * remaining state is initialised and states no longer declared are dropped. During streaming
     * states are only ever added.
     */
    fun sync(next: WeaveProgram) {
        program = next
        if (next.complete) {
            for (n in state.keys.toList()) if (n !in next.states) state.remove(n)
            initStates(next.states.keys.toList())
            return
        }
        // only a frozen declaration whose inputs are all frozen may initialise: `$n = 1` may still
        // grow into `$n = 1 + 2`, and a stored value would never be recomputed (03 §7.1)
        val frozen = next.frozenNames ?: emptySet()
        while (true) {
            val ready = next.states.keys.filter {
                it !in state && "$$it" in frozen && missingNames(next.states.getValue(it).init).isEmpty()
            }
            if (ready.isEmpty()) break
            initStates(ready)
            if (ready.none { it in state }) break
        }
    }

    /**
     * Restores stored values (03 §7.1 step 2): each must name a declared state and is already
     * coerced to its type (see `StateCodec.decodeState`). Restored writes make no history.
     */
    fun restore(values: Map<String, WValue>) {
        for ((k, v) in values) {
            val decl = program.states[k] ?: continue
            // JSON has no dates, times or durations: an untyped state whose initial value is one
            // takes that type back, so `$day = date("2026-12-01")` restores as a date, not text
            // only a stored string is revived; a stored number or list is the state's runtime value
            // (an untyped state may have been written with another type) and is kept as it is
            val t = if (decl.type != null || v !is WStr) null else when (state[k]) {
                is WDate -> com.echoflow.weave.core.check.WType.DATE
                is WTime -> com.echoflow.weave.core.check.WType.TIME
                is WDateTime -> com.echoflow.weave.core.check.WType.DATETIME
                is WDur -> com.echoflow.weave.core.check.WType.DUR
                else -> null
            }
            state[k] = if (t == null) v else Coercion(ctx.formatter).toType(v, t).takeIf { it.ok }?.value ?: continue
        }
    }

    /** Whether any timer (debounce, `!after`, `every`) is pending; the host ticks [advance] only then. */
    val hasTimers: Boolean get() = timers.isNotEmpty()

    /** Ms until the next timer is due, or null when none is pending. */
    fun nextTimerIn(): Long? = timers.minOfOrNull { it.at }?.let { maxOf(0L, it - clock) }

    /** True once `appear` has fired for this block (persisted in `firedJson`). */
    val hasAppeared: Boolean get() = appeared

    /** A block whose `appear` already fired in an earlier session: don't fire it again (03 §8.2). */
    fun markAppeared() { appeared = true }

    /** States declared but not initialised yet (03 §7.1). */
    val waitingStates: Set<String> get() = program.states.keys - state.keys

    /**
     * Names an expression reaches that haven't arrived: undeclared bindings and functions, and
     * states that are undeclared or still waiting. Empty means the expression is ready.
     */
    /** A declared binding or function that can no longer change (always true once complete). */
    private fun frozenName(n: String): Boolean {
        // a streaming program that didn't say what is frozen is treated as having nothing frozen
        val frozen = program.frozenNames ?: if (program.complete) return true else emptySet()
        return (n !in program.bindings && n !in program.functions) || n in frozen
    }

    fun missingNames(e: Expr): Set<String> {
        val out = HashSet<String>()
        val seen = HashSet<String>()
        fun walk(x: Expr, bound: Set<String>) {
            when (x) {
                is StateRef -> if (x.name !in state) out += "$" + x.name
                is Name -> when {
                    x.name in bound -> {}
                    // a binding or function still streaming may change: it hasn't arrived yet
                    !frozenName(x.name) -> out += x.name
                    x.name in program.bindings -> if (seen.add(x.name)) walk(program.bindings.getValue(x.name).expr, emptySet())
                    x.name in program.functions -> if (seen.add(x.name)) program.functions.getValue(x.name).let { f -> f.body?.let { walk(it, f.params.toSet()) } }
                    catalog.full.function(x.name) != null || x.name in CONTEXT_NAMES -> {}
                    else -> out += x.name
                }
                is Call -> {
                    if (x.kind == CallKind.FUNCTION) when {
                        x.callee in bound -> {}
                        x.callee in program.functions && !frozenName(x.callee) -> out += x.callee
                        x.callee in program.functions -> if (seen.add(x.callee)) program.functions.getValue(x.callee).let { f -> f.body?.let { walk(it, f.params.toSet()) } }
                        catalog.full.function(x.callee) != null -> {}
                        else -> out += x.callee
                    }
                    x.leads.forEach { walk(it, bound) }; x.named.forEach { walk(it.second, bound) }; x.children?.forEach { walk(it, bound) }
                }
                is Member -> walk(x.target, bound)
                is Index -> { walk(x.target, bound); walk(x.index, bound) }
                is Unary -> walk(x.operand, bound)
                is BinaryOp -> { walk(x.left, bound); walk(x.right, bound) }
                is Ternary -> { walk(x.cond, bound); walk(x.then, bound); walk(x.otherwise, bound) }
                is ListLit -> x.items.forEach { walk(it, bound) }
                is RecLit -> x.fields.forEach { walk(it.second, bound) }
                is Lambda -> walk(x.body, bound + x.params)
                is Str -> x.parts.forEach { if (it is InterpPart) walk(it.expr, bound) }
                else -> {}
            }
        }
        walk(e, emptySet())
        return out
    }

    private fun report(d: Diagnostic) {
        if (diagnostics.none { it.code == d.code && it.message == d.message }) diagnostics += d
    }

    fun evaluator(): Evaluator = Evaluator(program, HashMap(state), ctx, catalog).also { ev -> }

    fun root(): WNode? {
        val ev = evaluator()
        val r = ev.root()
        ev.diagnostics.forEach { report(it) }
        return r
    }

    /** Dedicated home-screen `widget = ...` tree if present, else [root]. */
    fun widgetRoot(): WNode? {
        val ev = evaluator()
        val r = ev.widgetRoot()
        ev.diagnostics.forEach { report(it) }
        return r
    }

    fun binding(name: String): WValue {
        val ev = evaluator()
        return ev.binding(name).also { ev.diagnostics.forEach { d -> report(d) } }
    }

    // ---- state initialisation, 03 §7.1 ----------------------------------------------------------

    /** Initialises [names] (absent states only) in dependency order; cycles start as null (E302). */
    fun initStates(names: List<String>) {
        val todo = names.filter { it !in state && it in program.states }
        if (todo.isEmpty()) return
        val deps = todo.associateWith { stateDeps(program.states.getValue(it).init) }
        val done = HashSet<String>()
        val order = ArrayList<String>()
        val visiting = HashSet<String>()
        val cyclic = HashSet<String>()
        fun visit(n: String, path: List<String>) {
            if (n in done || n !in deps) return
            if (n in visiting) { cyclic += path.subList(path.indexOf(n), path.size); return }
            visiting += n
            for (d in deps.getValue(n).filter { it in deps }.sortedBy { todo.indexOf(it) }) visit(d, path + d)
            visiting -= n
            done += n
            order += n
        }
        for (n in todo) visit(n, listOf(n))
        if (cyclic.isNotEmpty()) {
            val decl = program.states.getValue(cyclic.first())
            report(Diag.cycle(decl.span, program.states.keys.filter { it in cyclic }.joinToString(", ") { "$$it" }))
        }
        for (n in order) {
            val decl = program.states.getValue(n)
            if (n in cyclic) { state[n] = WNull; continue }
            val ev = evaluator()
            var v = ev.topLevel(decl.init, name = "$$n")
            ev.diagnostics.forEach { report(it) }
            decl.type?.let { t ->
                val c = Coercion(ctx.formatter).toType(v, t)
                if (!c.ok) report(Diag.badType(decl.span, "$$n", "type", t.keyword, v.typeName))
                v = if (c.ok) c.value else WNull
            }
            state[n] = v
            if (stateBytes() > Limits.STATE_BYTES) {
                state[n] = WNull
                report(Diag.limit(decl.span, "state"))
            }
        }
    }

    fun stateBytes(): Int = ctx.formatter.json(WRec(LinkedHashMap(state))).toByteArray(Charsets.UTF_8).size

    /** States an expression depends on, through bindings and functions (03 §7.1). */
    fun stateDeps(e: Expr): Set<String> {
        val out = HashSet<String>()
        val seen = HashSet<String>()
        fun walk(x: Expr) {
            when (x) {
                is StateRef -> out += x.name
                is Name -> if (seen.add(x.name)) {
                    program.bindings[x.name]?.let { walk(it.expr) }
                    program.functions[x.name]?.body?.let { walk(it) }
                }
                is Call -> {
                    if (x.kind == CallKind.FUNCTION && seen.add(x.callee)) program.functions[x.callee]?.body?.let { walk(it) }
                    x.leads.forEach { walk(it) }; x.named.forEach { walk(it.second) }; x.children?.forEach { walk(it) }
                }
                is Member -> walk(x.target)
                is Index -> { walk(x.target); walk(x.index) }
                is Unary -> walk(x.operand)
                is BinaryOp -> { walk(x.left); walk(x.right) }
                is Ternary -> { walk(x.cond); walk(x.then); walk(x.otherwise) }
                is ListLit -> x.items.forEach { walk(it) }
                is RecLit -> x.fields.forEach { walk(it.second) }
                is Lambda -> walk(x.body)
                is Str -> x.parts.forEach { if (it is InterpPart) walk(it.expr) }
                else -> {}
            }
        }
        walk(e)
        return out
    }

    // ---- edits, 02 §11.3 ------------------------------------------------------------------------

    fun applyEdit(r: EditResult) {
        if (!r.accepted) return
        val old = program
        program = r.program
        // history snapshots belong to the old declarations: an undo across an edit could bring
        // back removed states or put an old value into a retyped one, so an edit starts afresh
        undo.clear(); redo.clear()
        for (n in state.keys.toList()) if (n !in program.states) state.remove(n)
        for ((n, decl) in program.states) {
            if (n in r.resetStates) { state.remove(n); continue }
            val prevType = old.states[n]?.type
            if (n in state && decl.type != null && decl.type != prevType) {
                val c = Coercion(ctx.formatter).toType(state.getValue(n), decl.type)
                if (c.ok) state[n] = c.value else state.remove(n)
            }
        }
        initStates(program.states.keys.toList())
        // Callbacks belong to the version that scheduled them: an edit cancels pending
        // debounce, `!after` and `every` timers, then installs the new version's `every` effects.
        timers.clear()
        if (appeared) startEvery()
    }

    // ---- events and transactions, 03 §7.2 -------------------------------------------------------

    /** A deferred action with its arguments already evaluated inside the transaction (03 §7.2). */
    private class Deferred(val a: WAction, val args: List<WValue>, val named: Map<String, WValue>)

    private class Tx(val work: LinkedHashMap<String, WValue>, val deferred: ArrayList<Deferred>, val fromEffect: Boolean) {
        var undid = false
        /** Host effects and history moves are staged, and kept only if the transaction commits. */
        val effects = ArrayList<HostEffect>()
        var undoView: ArrayDeque<Pair<Map<String, WValue>, Map<String, WValue>>>? = null
        var redoView: ArrayDeque<Pair<Map<String, WValue>, Map<String, WValue>>>? = null
        val evaluators = ArrayList<Evaluator>()
        /** True when anything this transaction evaluated read a waiting state (03 §7.1). */
        val readWaiting get() = evaluators.any { it.sawWaiting }
    }

    private fun txEvaluator(tx: Tx) = Evaluator(program, HashMap(tx.work), ctx, catalog).also { tx.evaluators += it }

    /** Fires [action] (an action, a list of actions, or a handler fn) with optional event [data]. */
    fun fire(action: WValue, data: WValue? = null) {
        val chain = intArrayOf(0)
        runEvent(action, data, fromEffect = false, chain = chain)
    }

    /** Writes during one continuous drag merge into a single history entry (03 §7.5). */
    private var dragOpen = false
    private var dragging = false

    /** Ends a continuous drag: the next drag write starts a new history entry. */
    fun endDrag() { dragOpen = false }

    /** An input writes its bound place (then its `onChange`), in one transaction (04 §7). */
    fun input(place: Place, value: WValue, onChange: WValue? = null, drag: Boolean = false) {
        dragging = drag
        try { inputTx(place, value, onChange) } finally { dragging = false }
    }

    private fun inputTx(place: Place, value: WValue, onChange: WValue?, fromEffect: Boolean = false) {
        val chain = intArrayOf(0)
        val tx = Tx(LinkedHashMap(state), ArrayList(), fromEffect)
        val before = LinkedHashMap(state)
        writePlace(tx, place, value)
        if (onChange != null) {
            val ev = txEvaluator(tx)
            val a = if (onChange is WFn) ev.safeCall(onChange, listOf(Places.read(tx.work[place.state] ?: WNull, place.path))) else onChange
            runIn(tx, a)
        }
        commit(tx, before, chain)
    }

    private fun runEvent(action: WValue, data: WValue?, fromEffect: Boolean, chain: IntArray) {
        val before = LinkedHashMap(state)
        val tx = Tx(LinkedHashMap(state), ArrayList(), fromEffect)
        var a = action
        if (a is WFn) {
            val ev = txEvaluator(tx)
            a = ev.safeCall(a, listOfNotNull(data))
        }
        runIn(tx, a)
        commit(tx, before, chain)
    }

    private fun runIn(tx: Tx, a: WValue) {
        when (a) {
            is WList -> a.items.forEach { runIn(tx, it) }
            is WAction -> perform(tx, a)
            else -> {}
        }
    }

    private fun perform(tx: Tx, a: WAction) {
        if (tx.fromEffect && a.kind in BuiltinCatalog.OUTBOUND) {
            report(Diag.tier(a.origin, "outbound action from effect"))
            return
        }
        // arguments are evaluated now, inside the transaction (they see earlier writes)
        val ev = txEvaluator(tx)
        val nb = NodeBuilder(ev)
        fun arg(i: Int) = a.args.getOrNull(i)?.let { ev.topLevel(it, a.scope) } ?: WNull
        fun named(k: String) = a.named.firstOrNull { it.first == k }?.second?.let { ev.topLevel(it, a.scope) }
        fun place(i: Int): Place? {
            val e = a.args.getOrNull(i) ?: return null
            val p = nb.place(e, a.scope)
            if (p == null || p.state !in program.states) {
                report(Diag.missingRef(e.span, if (e is StateRef) "$" + e.name else "place"))
                return null
            }
            return p
        }
        fun cur(p: Place) = Places.read(tx.work[p.state] ?: WNull, p.path)
        when (a.kind) {
            "set" -> place(0)?.let { writePlace(tx, it, arg(1)) }
            "inc", "dec" -> place(0)?.let { p ->
                val by = (named("by") as? WNum)?.v ?: (a.args.getOrNull(1)?.let { (ev.topLevel(it, a.scope) as? WNum)?.v }) ?: 1.0
                var v = ((cur(p) as? WNum)?.v ?: 0.0) + if (a.kind == "inc") by else -by
                (named("min") as? WNum)?.let { v = maxOf(v, it.v) }
                (named("max") as? WNum)?.let { v = minOf(v, it.v) }
                writePlace(tx, p, WNum.of(v))
            }
            "toggle" -> place(0)?.let { writePlace(tx, it, WBool.of(!cur(it).truthy())) }
            "reset" -> a.args.forEach { e -> (e as? StateRef)?.let { tx.work[it.name] = reinit(it.name, tx) } }
            "resetAll" -> program.states.keys.forEach { tx.work[it] = reinit(it, tx) }
            "push" -> place(0)?.let { p -> val l = cur(p); writePlace(tx, p, if (l is WList) WList(l.items + arg(1)) else WList(listOf(arg(1)))) }
            "insert" -> place(0)?.let { p ->
                val l = (cur(p) as? WList)?.items ?: emptyList()
                val ix = ((named("index") ?: arg(1)) as? WNum)?.v?.toInt()?.coerceIn(0, l.size) ?: l.size
                val item = named("item") ?: arg(2)
                writePlace(tx, p, WList(l.toMutableList().apply { add(ix, item) }))
            }
            "remove" -> place(0)?.let { p ->
                val l = (cur(p) as? WList)?.items ?: return@let
                val ix = Places.listIndex(l.size, ((named("index") ?: arg(1)) as? WNum)?.v ?: return@let) ?: return@let
                writePlace(tx, p, WList(l.toMutableList().apply { removeAt(ix) }))
            }
            "removeWhere" -> place(0)?.let { p ->
                val l = (cur(p) as? WList)?.items ?: return@let
                val pred = named("pred") ?: arg(1)
                val kept = ArrayList<WValue>(l.size)
                var stop: Diagnostic? = null
                // Its own evaluator, so the step budget is one running total for the whole removal.
                val predEv = txEvaluator(tx)
                for ((i, it) in l.withIndex()) {
                    try {
                        if (!predEv.safeCallItem(pred, it, i).truthy()) kept += it
                    } catch (x: BudgetExceeded) {
                        // The rest of the list is untouched once the shared budget runs out.
                        kept += l.subList(i, l.size)
                        stop = Diag.budget(Span.NONE, "removeWhere")
                        break
                    } catch (x: LimitExceeded) {
                        kept += l.subList(i, l.size)
                        stop = Diag.limit(Span.NONE, x.what)
                        break
                    }
                }
                // Keep predEv recorded: a waiting read before the stop must still discard the
                // whole gesture (03 §7.1). The diagnostic itself does not set that flag.
                stop?.let { report(it) }
                writePlace(tx, p, WList(kept))
            }
            "move" -> place(0)?.let { p ->
                val l = (cur(p) as? WList)?.items?.toMutableList() ?: return@let
                if (l.isEmpty()) return@let
                val from = (((named("from") ?: arg(1)) as? WNum)?.v ?: 0.0).toInt().coerceIn(0, l.size - 1)
                val to = (((named("to") ?: arg(2)) as? WNum)?.v ?: 0.0).toInt().coerceIn(0, l.size - 1)
                l.add(to, l.removeAt(from))
                writePlace(tx, p, WList(l))
            }
            "patch" -> place(0)?.let { p ->
                val r = cur(p) as? WRec ?: WRec(LinkedHashMap())
                val add = arg(1) as? WRec ?: return@let
                writePlace(tx, p, WRec(LinkedHashMap(r.fields).apply { putAll(add.fields) }))
            }
            "undo" -> {
                val u = tx.undoView ?: ArrayDeque(undo).also { tx.undoView = it }
                val r = tx.redoView ?: ArrayDeque(redo).also { tx.redoView = it }
                u.lastOrNull()?.let { (before, _) -> tx.work.clear(); tx.work.putAll(before); r.addLast(u.removeLast()); tx.undid = true }
            }
            "redo" -> {
                val u = tx.undoView ?: ArrayDeque(undo).also { tx.undoView = it }
                val r = tx.redoView ?: ArrayDeque(redo).also { tx.redoView = it }
                r.lastOrNull()?.let { (_, after) -> tx.work.clear(); tx.work.putAll(after); u.addLast(r.removeLast()); tx.undid = true }
            }
            "if" -> {
                val cond = arg(0)
                val branch = if (cond.truthy()) a.args.getOrNull(1) else (a.args.getOrNull(2) ?: a.named.firstOrNull { it.first == "else" }?.second)
                branch?.let { runIn(tx, ev.topLevel(it, a.scope)) }
            }
            "open", "close", "go", "focus", "scrollTo", "refresh" -> tx.effects += HostEffect(a.kind, a.args.map { (it as? Name)?.let { n -> WStr(n.name) } ?: ev.topLevel(it, a.scope) }, emptyMap())
            // arguments are evaluated now, so a waiting read discards the whole transaction (T-279b)
            else -> tx.deferred += deferredArgs(a, ev)
        }
    }

    private fun reinit(name: String, tx: Tx): WValue {
        val decl = program.states[name] ?: return WNull
        val ev = txEvaluator(tx)
        var v = ev.topLevel(decl.init, name = "$$name")
        decl.type?.let { t -> val c = Coercion(ctx.formatter).toType(v, t); v = if (c.ok) c.value else WNull }
        return v
    }

    private fun writePlace(tx: Tx, p: Place, value: WValue) {
        val decl = program.states[p.state] ?: run { report(Diag.missingRef(Span.NONE, "$" + p.state)); return }
        val root = tx.work[p.state] ?: WNull
        var v = value
        if (p.path.isEmpty() && decl.type != null) {
            val c = Coercion(ctx.formatter).toType(v, decl.type)
            if (!c.ok) { report(Diag.badType(decl.span, "$" + p.state, "value", decl.type.keyword, v.typeName)); return }
            v = c.value
        }
        val next = Places.write(root, p.path, v)
        if (next == null) { report(Diag.badType(decl.span, "$" + p.state, "path", "a valid index", "out of range")); return }
        tx.work[p.state] = next
    }

    private fun commit(tx: Tx, before: Map<String, WValue>, chain: IntArray) {
        // A gesture that read a waiting value is discarded whole: no writes, no deferred
        // actions, no history (03 §7.1, T-279b).
        if (!tx.fromEffect && tx.readWaiting) { rejectedTaps++; return }
        // STATE_BYTES: an over-size commit rolls back (05 §13.3)
        val bytes = ctx.formatter.json(WRec(LinkedHashMap(tx.work))).toByteArray(Charsets.UTF_8).size
        if (bytes > Limits.STATE_BYTES) {
            report(Diag.limit(Span.NONE, "state"))
            return
        }
        val changed = tx.work != state
        state.clear(); state.putAll(tx.work)
        // staged history moves and host effects land only now that the transaction is kept
        tx.undoView?.let { undo.clear(); undo.addAll(it) }
        tx.redoView?.let { redo.clear(); redo.addAll(it) }
        outbox += tx.effects
        if (changed && !tx.undid && dragging && dragOpen && undo.isNotEmpty()) {
            undo.addLast(undo.removeLast().first to LinkedHashMap(tx.work))
            redo.clear()
        } else if (changed && !tx.undid) {
            dragOpen = dragging
            undo.addLast(LinkedHashMap(before) to LinkedHashMap(tx.work))
            while (undo.size > Limits.HISTORY_ENTRIES) undo.removeFirst()
            redo.clear()
        }
        // deferred queue, in order (03 §7.2 step 6)
        for (d in tx.deferred) deferred(d, tx.fromEffect, chain)
        if (changed) changeEffects(before, chain)
    }

    private fun deferredArgs(a: WAction, ev: Evaluator): Deferred {
        // Names and places the host needs as names, not values: `!ask(update: [a, b])`,
        // `!tool(into: $x)`, `!ai(..., into: $x)` (03 §9.2, §13.2).
        fun asNames(e: Expr): WValue = when (e) {
            is ListLit -> WList(e.items.map { (it as? Name)?.let { n -> WStr(n.name) } ?: ev.topLevel(it, a.scope) })
            is Name -> WList(listOf(WStr(e.name)))
            else -> ev.topLevel(e, a.scope)
        }
        val nb = NodeBuilder(ev)
        fun formatPlace(p: Place): String = buildString {
            append('$').append(p.state)
            for (seg in p.path) {
                when (seg) {
                    is WNum -> {
                        val i = seg.v.toLong()
                        append('[').append(if (seg.v == i.toDouble()) i.toString() else seg.v.toString()).append(']')
                    }
                    is WStr -> {
                        if (seg.v.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) append('.').append(seg.v)
                        else append("[\"").append(seg.v.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"]")
                    }
                    else -> append('[').append(seg.toString()).append(']')
                }
            }
        }
        fun asPlace(e: Expr): WValue = nb.place(e, a.scope)?.let { WStr(formatPlace(it)) }
            ?: (e as? StateRef)?.let { WStr("$" + it.name) }
            ?: ev.topLevel(e, a.scope)
        val args = a.args.mapIndexed { i, e ->
            when {
                a.kind == "ask" && i == 1 -> asNames(e)
                a.kind == "tool" && i == 2 -> asPlace(e)
                a.kind == "ai" && i == 1 -> asPlace(e)
                else -> ev.topLevel(e, a.scope)
            }
        }
        val named = a.named.associate { (k, v) ->
            k to when {
                a.kind == "ask" && k == "update" -> asNames(v)
                (a.kind == "tool" || a.kind == "ai") && k == "into" -> asPlace(v)
                else -> ev.topLevel(v, a.scope)
            }
        }
        return Deferred(a, args, named)
    }

    /**
     * Parses a serialized place string such as `$result`, `$form.output`, or `$items[0].text` back into a [Place].
     */
    fun parsePlace(raw: String): Place? {
        val clean = raw.trim().removePrefix("$")
        if (clean.isEmpty()) return null
        val path = ArrayList<WValue>()
        var i = 0
        val rootStart = i
        while (i < clean.length && clean[i] != '.' && clean[i] != '[') i++
        val root = clean.substring(rootStart, i)
        if (root.isEmpty()) return null
        while (i < clean.length) {
            when (clean[i]) {
                '.' -> {
                    i++
                    val s = i
                    while (i < clean.length && clean[i] != '.' && clean[i] != '[') i++
                    val seg = clean.substring(s, i)
                    if (seg.isNotEmpty()) path += WStr(seg)
                }
                '[' -> {
                    i++
                    if (i < clean.length && (clean[i] == '"' || clean[i] == '\'')) {
                        val q = clean[i++]
                        val sb = StringBuilder()
                        while (i < clean.length && clean[i] != q) {
                            if (clean[i] == '\\' && i + 1 < clean.length) i++
                            sb.append(clean[i++])
                        }
                        if (i < clean.length && clean[i] == q) i++
                        while (i < clean.length && clean[i] != ']') i++
                        if (i < clean.length && clean[i] == ']') i++
                        path += WStr(sb.toString())
                    } else {
                        val s = i
                        while (i < clean.length && clean[i] != ']') i++
                        val inner = clean.substring(s, i).trim()
                        if (i < clean.length && clean[i] == ']') i++
                        val num = inner.toDoubleOrNull()
                        path += if (num != null) WNum.of(num) else WStr(inner)
                    }
                }
                else -> i++
            }
        }
        return Place(root, path)
    }

    /**
     * Writes an async AI/tool completion result into [place] and runs [thenAction] (on success) or
     * [onErrorAction] (on error) in a single transaction, preserving [fromEffect] restrictions.
     */
    fun completeAsync(
        place: Place,
        result: WRec,
        thenAction: WValue? = null,
        onErrorAction: WValue? = null,
        fromEffect: Boolean = false,
    ) {
        val hasError = result["error"] != WNull && result["error"].truthy()
        val followUp = if (hasError) onErrorAction else thenAction
        dragging = false
        inputTx(place, result, onChange = followUp, fromEffect = fromEffect)
    }

    private fun deferred(d: Deferred, fromEffect: Boolean, chain: IntArray) {
        val a = d.a
        val args = d.args
        val named = d.named
        if (a.kind == "after") {
            val delay = ((args.getOrNull(0) as? WDur)?.ms ?: 0L).coerceAtMost(600_000L)
            val act = args.getOrNull(1) ?: named["action"] ?: return
            // The callback keeps the origin of the event that scheduled it, so an effect can't
            // launder an outbound action through a timer (03 §7.4).
            // ...and the event's effect chain, so `on change($n) -> !after(0ms, !inc($n))` stops at
            // the chain limit instead of rescheduling itself forever
            schedule(delay, "after@${a.origin.start}@$clock") { runEvent(act, null, fromEffect = fromEffect, chain = chain) }
            return
        }
        outbox += HostEffect(a.kind, args, named, fromEffect = fromEffect)
    }

    // ---- effects, 03 §8 -------------------------------------------------------------------------

    private fun triggerTarget(e: Effect): Expr? = if (e.trigger.callee == "change") e.trigger.leads.firstOrNull() else null

    private fun valueOf(target: Expr, snapshot: Map<String, WValue>): WValue {
        val ev = Evaluator(program, HashMap(snapshot), ctx, catalog)
        return when (target) {
            is StateRef -> snapshot[target.name] ?: WNull
            is Name -> ev.binding(target.name)
            is Qualified -> ctx.exports(target.block, target.name) ?: WNull
            else -> ev.topLevel(target)
        }
    }

    private fun changeEffects(before: Map<String, WValue>, chain: IntArray) {
        val firing = ArrayList<Pair<Effect, WValue>>()
        for (e in program.effects.values) {
            val t = triggerTarget(e) ?: continue
            val prev = valueOf(t, before)
            val now = valueOf(t, state)
            if (weaveEquals(prev, now)) continue
            val debounce = e.trigger.named.firstOrNull { it.first == "debounce" }?.second
            if (debounce != null) {
                val ms = (Evaluator(program, HashMap(state), ctx, catalog).topLevel(debounce) as? WDur)?.ms ?: 0L
                schedule(ms, "debounce:${e.key}") { runEffect(e, prev, intArrayOf(0)) }
            } else firing += e to prev
        }
        for ((e, prev) in firing) runEffect(e, prev, chain)
    }

    private fun runEffect(e: Effect, prev: WValue, chain: IntArray) {
        if (chain[0] >= Limits.EFFECT_CHAIN) {
            if (!effectLoopReported) { report(Diag.effectLoop(e.span)); effectLoopReported = true }
            return
        }
        chain[0]++
        val vars = HashMap<String, WValue>()
        if (e.trigger.callee == "change") vars["prev"] = prev
        val scope = Scope(vars, null)
        val ev = Evaluator(program, HashMap(state), ctx, catalog)
        if (e.condition != null && !ev.topLevel(e.condition, scope).truthy()) return
        val action = ev.topLevel(e.action, scope)
        val before = LinkedHashMap(state)
        val tx = Tx(LinkedHashMap(state), ArrayList(), fromEffect = true)
        runIn(tx, action)
        commit(tx, before, chain)
    }

    /** Fires `appear` once per block lifetime (03 §8.2) and starts `every` timers. */
    fun appear() {
        if (!appeared) {
            appeared = true
            program.effects.values.filter { it.trigger.callee == "appear" }.forEach { runEffect(it, WNull, intArrayOf(0)) }
        }
        startEvery()
    }

    /** Whether the program has `frame` effects (tier 4); the host then drives [frame] per frame. */
    val hasFrameEffects: Boolean get() = program.effects.values.any { it.trigger.callee == "frame" }
    val hasMotionEffects: Boolean get() = program.effects.values.any { it.trigger.callee == "tilt" || it.trigger.callee == "shake" }

    /** One display frame (03 §8.2 `frame`): `dt` is seconds since the last frame, capped at 0.1. */
    fun frame(dtMs: Long) {
        val dt = (dtMs.coerceIn(0, 100)) / 1000.0
        for (e in program.effects.values.filter { it.trigger.callee == "frame" }) runEffectWith(e, mapOf("dt" to WNum.of(dt)))
    }

    /** Device tilt (03 §8.2 `tilt`): `x`, `y` in -1..1. */
    fun tilt(x: Double, y: Double) {
        for (e in program.effects.values.filter { it.trigger.callee == "tilt" }) runEffectWith(e, mapOf("x" to WNum.of(x.coerceIn(-1.0, 1.0)), "y" to WNum.of(y.coerceIn(-1.0, 1.0))))
    }

    fun shake() {
        for (e in program.effects.values.filter { it.trigger.callee == "shake" }) runEffectWith(e, emptyMap())
    }

    private fun runEffectWith(e: Effect, vars: Map<String, WValue>) {
        val scope = Scope(vars, null)
        val ev = Evaluator(program, HashMap(state), ctx, catalog)
        if (e.condition != null && !ev.topLevel(e.condition, scope).truthy()) return
        val action = ev.topLevel(e.action, scope)
        val before = LinkedHashMap(state)
        val tx = Tx(LinkedHashMap(state), ArrayList(), fromEffect = true)
        runIn(tx, action)
        // frame-rate writes don't fill history (03 §7.5)
        val undoBefore = undo.size
        commit(tx, before, intArrayOf(0))
        while (undo.size > undoBefore) undo.removeLast()
    }

    /**
     * A home-screen widget's background refresh (05 §16.3). The widget has no running clock: its
     * timeline starts at 0 when it is pinned, and each refresh runs every `every` effect with a
     * period of at least [minPeriodMs] once for each period boundary in (`fromMs`, `toMs`], in time
     * order, at most [maxRuns] runs in all. Shorter periods don't run in a widget. Returns the runs.
     */
    fun catchUpEvery(fromMs: Long, toMs: Long, minPeriodMs: Long, maxRuns: Int): Int {
        if (toMs <= fromMs) return 0
        val due = ArrayList<Pair<Long, Effect>>()
        for (e in program.effects.values.filter { it.trigger.callee == "every" }) {
            val iv = (Evaluator(program, HashMap(state), ctx, catalog).topLevel(e.trigger.leads.firstOrNull() ?: continue) as? WDur)?.ms ?: continue
            val period = maxOf(iv, Limits.MIN_TIMER_MS)
            if (period < minPeriodMs) continue
            // each effect brings its earliest runs; the cap is applied across effects in time order
            var t = (fromMs / period + 1) * period
            var mine = 0
            while (t <= toMs && mine < maxRuns) { due += t to e; t += period; mine++ }
        }
        val runs = due.sortedBy { it.first }.take(maxRuns)
        for ((_, e) in runs) runEffect(e, WNull, intArrayOf(0))
        return runs.size
    }

    /** Fires each widget-eligible `every` effect containing an `!ai` call (directly or via bindings/helpers) once immediately. */
    fun triggerScheduledEveryOnce(minPeriodMs: Long): Int {
        fun hasAiAction(expr: Expr, visited: MutableSet<String>): Boolean = when (expr) {
            is Call -> (expr.kind == CallKind.ACTION && expr.callee == "ai") ||
                expr.leads.any { hasAiAction(it, visited) } ||
                expr.named.any { hasAiAction(it.second, visited) } ||
                (expr.children?.any { hasAiAction(it, visited) } == true) ||
                (visited.add("fn:${expr.callee}") && program.functions[expr.callee]?.body?.let { hasAiAction(it, visited) } == true)
            is Name -> (visited.add("b:${expr.name}") && program.bindings[expr.name]?.expr?.let { hasAiAction(it, visited) } == true) ||
                (visited.add("fn:${expr.name}") && program.functions[expr.name]?.body?.let { hasAiAction(it, visited) } == true)
            is ListLit -> expr.items.any { hasAiAction(it, visited) }
            is RecLit -> expr.fields.any { hasAiAction(it.second, visited) }
            is Ternary -> hasAiAction(expr.cond, visited) || hasAiAction(expr.then, visited) || hasAiAction(expr.otherwise, visited)
            is Lambda -> hasAiAction(expr.body, visited)
            else -> false
        }
        var ran = 0
        for (e in program.effects.values.filter { it.trigger.callee == "every" && hasAiAction(it.action, HashSet()) }) {
            val iv = (Evaluator(program, HashMap(state), ctx, catalog).topLevel(e.trigger.leads.firstOrNull() ?: continue) as? WDur)?.ms ?: continue
            val period = maxOf(iv, Limits.MIN_TIMER_MS)
            if (period < minPeriodMs) continue
            runEffect(e, WNull, intArrayOf(0))
            ran++
        }
        return ran
    }

    private fun startEvery() {
        for (e in program.effects.values.filter { it.trigger.callee == "every" }) {
            val iv = (Evaluator(program, HashMap(state), ctx, catalog).topLevel(e.trigger.leads.firstOrNull() ?: continue) as? WDur)?.ms ?: continue
            val period = maxOf(iv, Limits.MIN_TIMER_MS)
            schedule(period, "every:${e.key}", repeat = period) { runEffect(e, WNull, intArrayOf(0)) }
        }
    }

    private fun schedule(delay: Long, id: String, repeat: Long = 0, run: () -> Unit) {
        timers.removeAll { it.id == id }
        timers += Timer(clock + delay, id, run, repeat)
    }

    /** Advances the virtual clock, firing due timers in time order. */
    fun advance(ms: Long) {
        val end = clock + ms
        var fired = 0
        while (true) {
            val next = timers.filter { it.at <= end }.minByOrNull { it.at } ?: break
            // a callback that keeps scheduling itself at the same instant (a 0ms debounce or
            // `!after`) must not hang the clock: one advance runs a bounded number of callbacks
            if (++fired > MAX_CALLBACKS_PER_ADVANCE) {
                if (!effectLoopReported) { report(Diag.effectLoop(Span.NONE)); effectLoopReported = true }
                break
            }
            timers.remove(next)
            // an overdue timer left by an earlier bounded advance runs at the current time, so the
            // clock never goes back and nothing is scheduled in the past
            clock = maxOf(clock, next.at)
            if (next.repeat > 0) timers += next.copy(at = next.at + next.repeat)
            next.run()
        }
        clock = end
    }

    // ---- queries for tests and the harness ------------------------------------------------------

    /**
     * Every node in the rendered tree: nodes with a falsy `show` are skipped, `List` rows are
     * produced through `render` (or the default `Item`, 04 §8), and only the selected page of
     * `Tabs` is included unless [allPages] (pages the user can reach with a tap).
     */
    fun nodes(allPages: Boolean = false): List<WNode> {
        val out = ArrayList<WNode>()
        val ev = evaluator()
        fun walk(n: WNode) {
            if (n.args.containsKey("show") && !(n.args["show"] ?: WBool.TRUE).truthy()) return
            out += n
            when (n.type) {
                "Tabs" -> if (allPages) n.children.forEach { walk(it) } else {
                    val i = ((n.args["index"] as? WNum)?.v ?: 0.0).toInt()
                    n.children.getOrNull(i.coerceIn(0, maxOf(0, n.children.size - 1)))?.let { walk(it) }
                }
                "List" -> listRows(n, ev).forEach { walk(it) }
                else -> n.children.forEach { walk(it) }
            }
        }
        root()?.let { walk(it) }
        ev.diagnostics.forEach { report(it) }
        return out
    }

    /** The rows a `List` node shows (04 §8), for hosts that draw lists themselves (widgets). */
    fun rows(n: WNode): List<WNode> = evaluator().let { ev -> listRows(n, ev).also { ev.diagnostics.forEach { d -> report(d) } } }

    /** The rows a `List` shows (04 §8): `render(item, index)` or an `Item` titled by the item. */
    private fun listRows(n: WNode, ev: Evaluator): List<WNode> {
        val items = (n.args["items"] as? WList)?.items ?: return n.children
        val render = n.args["render"] as? WFn
        return items.mapIndexed { i, item ->
            val v = if (render != null) runCatching { ev.callItem(render, item, i) }.getOrDefault(WNull) else WNull
            val row = v as? WNode
            if (row == null) defaultItem(item, "${n.key}/$i", n.sourceStmt)
            else withKey(row, "${n.key}/${explicitKey(row) ?: i.toString()}")
        }
    }

    /**
     * A row's identity is its `key` prop, or its index (04 §2.5). Descendants are scoped under
     * that key even when they already have one, so two rows never share a key.
     */
    private fun withKey(n: WNode, key: String): WNode {
        val kids = n.children.mapIndexed { i, ch -> withKey(ch, "$key/${explicitKey(ch) ?: i.toString()}") }
        return WNode(n.type, n.args, kids, key, n.sourceStmt, n.places, n.waiting, n.error, n.anims)
    }

    private fun explicitKey(n: WNode): String? =
        n.args["key"]?.let { keyText(it) }

    /** 04 §8 default row: title = first string field, subtitle = the second one (spec 1.3). */
    fun defaultItem(item: WValue, key: String, stmt: String): WNode {
        val args = LinkedHashMap<String, WValue>()
        args["title"] = WStr(defaultTitle(item))
        if (item is WRec) item.fields.values.filterIsInstance<WStr>().getOrNull(1)?.let { args["subtitle"] = it }
        return WNode("Item", args, emptyList(), key, stmt)
    }

    private fun defaultTitle(item: WValue): String = when (item) {
        is WRec -> item.fields.values.firstOrNull { it is WStr }?.let { (it as WStr).v } ?: ctx.formatter.auto(item)
        else -> ctx.formatter.auto(item)
    }

    fun plainText(n: WNode) = PlainText.of(n, ctx.formatter)

    @Suppress("unused")
    private fun unused(b: Binding) = b

    private companion object {
        /** Timer callbacks one [advance] may run; far above any real block (an hour of `every(1s)`). */
        const val MAX_CALLBACKS_PER_ADVANCE = 10_000
        /** Context values (03 §4.3) and event variables that are always defined. */
        val CONTEXT_NAMES = setOf("device", "block", "user", "item", "index", "prev", "event", "value", "pi", "e")
    }
}

/**
 * A key segment (04 §2.5). Only scalar values (text, symbols, numbers, booleans, dates, times and
 * durations) are encoded, with their type, so a number and the same text stay different and a node
 * or list is never walked. Anything else is no key.
 */
internal fun keyText(v: WValue): String? {
    val raw = when (v) {
        is WStr -> "s:" + v.v
        is WSym -> "y:" + v.name
        is WNum -> "n:" + com.echoflow.weave.core.parse.CanonicalPrinter.number(v.v)
        is WBool -> "b:" + v.v
        is WDur -> "d:" + v.ms
        is WDate -> "D:" + v.v
        is WTime -> "t:" + v.v
        is WDateTime -> "T:" + v.v
        else -> return null
    }
    if (raw.length <= 200) return raw
    // a 32-bit hash collides on crafted text ("…Aa" / "…BB"); a SHA-256 digest does not in practice
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return raw.take(120) + "#" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
