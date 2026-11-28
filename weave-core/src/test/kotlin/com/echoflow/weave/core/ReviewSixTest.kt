package com.echoflow.weave.core

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.catalog.CatalogExamples
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.program.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixes from the PR #270–#276 reviews. */
class ReviewSixTest {
    private fun session(src: String) = Session(Compiler.compile(src, BuiltinCatalog), EvalContext())

    @Test fun `an anchor names its binding instead of taking the node`() {
        val s = session(CatalogExamples.component("Popover")!!)
        assertEquals(WStr("info"), (s.binding("tip") as WNode).args["anchor"])
        val m = session(CatalogExamples.component("Menu")!!)
        assertEquals(WStr("more"), (m.binding("actions") as WNode).args["anchor"])
    }

    @Test fun `T-106c a deleted anchor keeps its E301 and is null`() {
        val base = Compiler.compile(CatalogExamples.component("Popover")!!, BuiltinCatalog)
        // the edit deletes `info` and names it as an anchor in the same breath
        val r = com.echoflow.weave.core.program.Edits.apply(base, "-info\ntip = Popover(info) [Text(\"x\")]", BuiltinCatalog)
        assertTrue(r.program.diagnostics.map { it.code }.toString(), r.program.diagnostics.any { it.code == "E301" })
        val tip = Session(r.program, EvalContext()).binding("tip") as WNode
        assertEquals(com.echoflow.weave.core.eval.WNull, tip.args["anchor"] ?: com.echoflow.weave.core.eval.WNull)
    }

    @Test fun `lazy keeps its named context`() {
        val p = Compiler.compile("\$budget = 5\nplan = lazy(\"Plan a trip\", budget: \$budget)\nroot = Column [plan]", BuiltinCatalog)
        assertTrue(p.diagnostics.map { it.code }.toString(), p.diagnostics.none { it.code == "W401" })
        val node = Session(p, EvalContext()).binding("plan") as WNode
        assertEquals(WNum(5.0), (node.args["context"] as WRec)["budget"])
    }
}
