package com.echoflow.weave.core.eval

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.catalog.ParamSpec
import com.echoflow.weave.core.check.Diag
import com.echoflow.weave.core.check.TypeSpec
import com.echoflow.weave.core.parse.Call
import com.echoflow.weave.core.parse.Expr
import com.echoflow.weave.core.parse.Index
import com.echoflow.weave.core.parse.Member
import com.echoflow.weave.core.parse.StateRef

/**
 * Evaluates component and mark calls into [WNode]s: arguments coerced to their slots (03 §2.3),
 * defaults filled in, input leads bound to places, children flattened (02 §6.4).
 */
internal class NodeBuilder(private val ev: Evaluator) {

    fun component(c: Call, scope: Scope): WValue {
        val spec = ev.catalog.full.component(c.callee) ?: return WNull
        val marks = (spec.children as? com.echoflow.weave.core.catalog.ChildrenSpec.Marks)?.container
        return build(c, scope, spec.leads, { spec.param(it) ?: BuiltinCatalog.COMMON.firstOrNull { p -> p.name == it } }, spec.allParams, marks)
    }

    fun mark(c: Call, scope: Scope): WValue {
        // Chart and Canvas both have a `line` (and other shared names): use the parent's own mark
        val container = ev.markContainer
        val spec = container?.let { ev.catalog.full.mark(it, c.callee) }
            ?: ev.catalog.full.marks.firstOrNull { it.name == c.callee } ?: return WNull
        return build(c, scope, spec.leads, { spec.param(it) }, spec.allParams)
    }

    private fun build(
        // a mark (a Canvas `group`) keeps its container for its own children; a component passes its own
        c: Call, scope: Scope, leads: List<ParamSpec>, param: (String) -> ParamSpec?, all: List<ParamSpec>, marksOf: String? = ev.markContainer,
    ): WValue {
        val args = LinkedHashMap<String, WValue>()
        val anims = LinkedHashMap<String, AnimSpec>()
        val places = HashMap<String, Place>()
        var error: String? = null
        var readOnly = false
        val waiting = ev.withWaitingTracking {
            for ((i, e) in c.leads.withIndex()) {
                val p = leads.getOrNull(i) ?: continue
                if (p.type == TypeSpec.STATE) {
                    val place = place(e, scope)
                    if (place != null) {
                        places[p.name] = place
                        args[p.name] = Places.read(ev.state(place.state), place.path)
                    } else {
                        // 04 §7: a lead that is not a place shows its value read-only (the checker
                        // reports E210), so the control must not look writable
                        args[p.name] = ev.eval(e, scope).unwrapAnim()
                        readOnly = true
                    }
                    continue
                }
                val raw = ev.eval(e, scope)
                if (raw is WAnimated) anims[p.name] = raw.anim
                val r = ev.coerce.slot(raw, p.type)
                if (!r.ok) {
                    ev.report(Diag.badType(e.span, c.callee, p.name, p.type.display, "another type"))
                    error = "${c.callee} needs ${p.name}"
                } else args[p.name] = r.value
            }
            for ((k, e) in c.named) {
                val p = param(k) ?: continue
                if (p.type == TypeSpec.STATE) {
                    val pl = place(e, scope)
                    if (pl != null) { places[k] = pl; args[k] = Places.read(ev.state(pl.state), pl.path) }
                    else ev.report(Diag.badType(e.span, c.callee, k, "a state place", "a value"))
                    continue
                }
                val raw = ev.eval(e, scope)
                if (raw is WAnimated) anims[k] = raw.anim
                val r = ev.coerce.slot(raw, p.type)
                if (!r.ok) ev.report(Diag.badType(e.span, c.callee, k, p.type.display, raw.typeName)) else args[k] = r.value
            }
        }
        for (p in all) {
            val v = args[p.name]
            if ((v == null || v == WNull) && p.default != null) args[p.name] = p.default
            if (p.required && (args[p.name] == null || args[p.name] == WNull) && p.name !in places && error == null && !waiting) {
                ev.report(Diag.missingRequired(c.span, c.callee, p.name))
                error = "${c.callee} needs ${p.name}"
            }
        }
        if (readOnly) args["disabled"] = WBool.TRUE
        val children = ArrayList<WNode>()
        val outer = ev.markContainer
        ev.markContainer = marksOf
        try {
            c.children?.forEach { e -> flatten(ev.eval(e, scope), children) }
        } finally {
            ev.markContainer = outer
        }
        return WNode(c.callee, args, children, "", ev.currentStmt(), places, waiting, error, anims)
    }

    private fun flatten(v: WValue, out: MutableList<WNode>) {
        ev.charge()
        when (v) {
            is WNode -> out += v
            is WList -> v.items.forEach { flatten(it, out) }
            WNull -> {}
            is WAction, is WFn -> {}
            else -> out += WNode("Text", mapOf("content" to WStr(ev.f.auto(v))), emptyList(), "", ev.currentStmt())
        }
    }

    /** A place expression (03 §5.4), or null when [e] is not one. */
    fun place(e: Expr, scope: Scope): Place? = when (e) {
        is StateRef -> Place(e.name, emptyList())
        is Member -> place(e.target, scope)?.let { Place(it.state, it.path + WStr(e.name)) }
        is Index -> place(e.target, scope)?.let { Place(it.state, it.path + ev.eval(e.index, scope)) }
        else -> null
    }
}
