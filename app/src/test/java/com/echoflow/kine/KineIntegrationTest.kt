package com.echoflow.kine

import com.echoflow.kine.compose.KineFoleyEngine
import com.echoflow.kine.runtime.KineCompiler
import com.echoflow.kine.showcase.KineShowcases
import com.echoflow.weave.compose.render.Registry
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.prompt.IntelligentUiLevel
import com.echoflow.weave.runtime.EchoUiPromptCache
import com.echoflow.weave.runtime.WeaveStudioTemplates
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KineIntegrationTest {

    @Test
    fun kineComponentRegisteredInCatalogAndRegistryAndPrompt() {
        assertNotNull("Kine must be in BuiltinCatalog", BuiltinCatalog.component("Kine"))
        assertTrue("Kine must be in Registry", "Kine" in Registry.renderers)
        val prompt = EchoUiPromptCache.section(tier = 3, level = IntelligentUiLevel.BALANCED)
        assertTrue("Prompt must teach KINE language", prompt.contains("Cinema Motion Language (KINE)"))
        assertTrue("Prompt must mention ```kine", prompt.contains("```kine"))
    }

    @Test
    fun everyKineStudioTemplateParsesInWeaveAndCompilesInKine() {
        val kineTemplates = WeaveStudioTemplates.all.filter { it.category == "KINE Cinema" }
        assertTrue("Expected 6 KINE Cinema templates, got ${kineTemplates.size}", kineTemplates.size == KineShowcases.all.size)

        val catalog = BuiltinCatalog.restrictedTo(4, 3)
        for (tpl in kineTemplates) {
            val program = Compiler.compile(tpl.source, catalog)
            val errors = program.diagnostics.filter { it.severity == com.echoflow.weave.core.check.Severity.ERROR }
            assertTrue("${tpl.id} Weave compile errors: $errors", errors.isEmpty())
            val session = Session(program, EvalContext())
            val root = session.root()
            assertNotNull("${tpl.id} root node", root)

            // Find the Kine node inside the evaluated tree and verify its source compiles in KineCompiler!
            val kineNode = findKineNode(root!!)
            assertNotNull("${tpl.id} should contain a Kine node", kineNode)
            val kineSrc = (kineNode!!.args["source"] as? WStr)?.v ?: ""
            assertTrue("${tpl.id} Kine source should be non-empty", kineSrc.length > 50)
            val compiled = KineCompiler.compile(kineSrc)
            assertFalse("${tpl.id} Kine compile errors: ${compiled.diagnostics}", compiled.hasErrors)
        }
    }

    @Test
    fun foleySynthProducesNonSilentPcmForAllNineStudioSounds() {
        val sounds = listOf("sub", "whoosh", "click", "tick", "chime", "thud", "pop", "shimmer", "spark")
        for (s in sounds) {
            val pcm = KineFoleyEngine.synthesize(s, gain = 0.8, pitch = 1.0)
            assertTrue("$s PCM non-empty", pcm.size >= 256)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("$s peak should be audible (> 500), got $peak", peak > 500)
        }
    }

    private fun findKineNode(node: WNode): WNode? {
        if (node.type == "Kine") return node
        for (c in node.children) {
            findKineNode(c)?.let { return it }
        }
        return null
    }
}
