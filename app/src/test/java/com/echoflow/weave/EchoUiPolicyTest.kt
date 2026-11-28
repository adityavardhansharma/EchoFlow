package com.echoflow.weave

import com.echoflow.data.SystemPrompts
import com.echoflow.weave.compose.WeaveEffects
import com.echoflow.weave.compose.components.Inputs
import com.echoflow.weave.core.prompt.IntelligentUiLevel
import com.echoflow.weave.core.prompt.WeaveDocs
import com.echoflow.weave.runtime.EchoUiPromptCache
import com.echoflow.weave.runtime.WeaveDocsTool
import com.echoflow.weave.runtime.WeaveRuntime
import com.echoflow.weave.runtime.tiers.EchoUiModelTiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** App-side Echo UI rules: prompt placement, tiers, levels, anti-spoofing. */
class EchoUiPolicyTest {

    @Test fun `T-505 the Weave section sits right before the freshness gate`() {
        val section = EchoUiPromptCache.section(2, IntelligentUiLevel.BALANCED)
        assertTrue(section.contains("```weave"))
        val prompt = SystemPrompts.build(false, "off", "Thursday, November 26, 2026", echoUi = section)
        val at = prompt.indexOf(section)
        assertTrue(at > 0)
        assertTrue("freshness gate must stay last", prompt.substring(at + section.length).trim().isNotEmpty())
        assertFalse(prompt.substring(at + section.length).contains("```weave"))
        assertEquals(SystemPrompts.build(false, "off", "Thursday, November 26, 2026"), SystemPrompts.build(false, "off", "Thursday, November 26, 2026", echoUi = ""))
    }

    @Test fun `T-611 tiers come from the table, local models are 0, overrides win`() {
        // a local model's effective tier is 0, so the turn gets no Weave section
        assertEquals(0, EchoUiModelTiers.plan(IntelligentUiLevel.IMMERSIVE, EchoUiModelTiers.tierFor("local/gemma", isLocal = true, override = null), "make me a chart").tier)
        assertEquals(0, EchoUiModelTiers.tierFor("local/gemma", isLocal = true, override = 3))
        // flagships start at 2; a measured model has the tier it passed (01 §31.2)
        assertEquals(2, EchoUiModelTiers.tierFor("anthropic/claude-x", isLocal = false, override = null))
        assertEquals(3, EchoUiModelTiers.tierFor("openai/gpt-6-luna", isLocal = false, override = null))
        assertEquals(4, EchoUiModelTiers.tierFor("google/gemini-4-hydrogen", isLocal = false, override = null))
        // a direct provider passes the bare id: the measured tier still applies
        assertEquals(3, EchoUiModelTiers.tierFor("gpt-6-luna", isLocal = false, override = null))
        assertEquals(4, EchoUiModelTiers.tierFor("gemini-4-hydrogen", isLocal = false, override = null))
        assertEquals(1, EchoUiModelTiers.tierFor("openai/gpt-4o-mini", isLocal = false, override = null))
        assertEquals(2, EchoUiModelTiers.tierFor("someone/new-model", isLocal = false, override = null))
        assertEquals(1, EchoUiModelTiers.tierFor("someone/new-model", isLocal = false, override = 1))
        assertEquals(2, EchoUiModelTiers.tierFor("openai/gpt-6-luna", isLocal = false, override = null, downgraded = true))
    }

    @Test fun `levels decide the prompt and the block limit`() {
        val off = EchoUiModelTiers.plan(IntelligentUiLevel.OFF, 3, "what is the capital of France?")
        assertEquals(0, off.tier); assertEquals(0, off.maxBlocks)
        val explicit = EchoUiModelTiers.plan(IntelligentUiLevel.OFF, 3, "make me a tip calculator")
        assertTrue(explicit.tier > 0); assertEquals(IntelligentUiLevel.BALANCED, explicit.level); assertEquals(1, explicit.maxBlocks)
        assertEquals(3, EchoUiModelTiers.plan(IntelligentUiLevel.IMMERSIVE, 4, "hi").maxBlocks)
    }

    @Test fun `T-400 secret-shaped text fields are refused, addresses are not`() {
        for (l in listOf("Password", "ATM PIN", "ATM PIN code", "UPI PIN", "PIN number", "OTP", "Card number", "CVV")) assertTrue(l, Inputs.isSecretShaped(l, null))
        for (l in listOf("Pincode", "PIN code", "Postal code", "Spinner", "Pinned notes", "Name")) assertFalse(l, Inputs.isSecretShaped(l, null))
    }

    @Test fun `T-459 confirm sheet bolds the registrable domain`() {
        assertEquals("example.com", WeaveEffects.registrableDomain("login.secure.example.com"))
        assertEquals("bank.co.in", WeaveEffects.registrableDomain("netbanking.bank.co.in"))
        assertEquals("localhost", WeaveEffects.registrableDomain("localhost"))
    }

    @Test fun `stored sources always carry the block id`() {
        assertEquals("@weave 1 id: b2\nroot = Text(\"x\")", WeaveRuntime.withHeaderId("root = Text(\"x\")", "b2"))
        assertEquals("@weave 1 id: b3 title: \"T\"\nroot = Text(\"x\")", WeaveRuntime.withHeaderId("@weave 1 title: \"T\"\nroot = Text(\"x\")", "b3"))
        assertEquals("@weave 1 id: loan\nroot = Text(\"x\")", WeaveRuntime.withHeaderId("@weave 1 id: loan\nroot = Text(\"x\")", "loan"))
        // `id:` inside a quoted title is text, not the header id
        assertEquals("@weave 1 id: b4 title: \"id: loan\"\nroot = Text(\"x\")", WeaveRuntime.withHeaderId("@weave 1 title: \"id: loan\"\nroot = Text(\"x\")", "b4"))
        // a reused id the thread replaced: the stored header names the id the row is stored under
        assertEquals("@weave 1 id: b2 title: \"T\"\nroot = Text(\"x\")", WeaveRuntime.withHeaderId("@weave 1 id: loan title: \"T\"\nroot = Text(\"x\")", "b2"))
    }

    @Test fun `tier 3 and 4 prompts offer the later phases this build renders`() {
        val t3 = EchoUiPromptCache.section(3, IntelligentUiLevel.BALANCED)
        val t4 = EchoUiPromptCache.section(4, IntelligentUiLevel.IMMERSIVE)
        assertTrue(t3.contains("!ask") && t3.contains("lazy"))
        assertTrue(t4.contains("Canvas") && t4.contains("Quiz"))
        assertTrue("tier 4 prompt is ${t4.length} chars", t4.length < 60_000)
        println("Echo UI prompt sizes: tier 3 ${t3.length / 4} tokens, tier 4 ${t4.length / 4} tokens (approx.)")
    }

    @Test fun `every name in the trimmed prompt's index is answered by weave_docs`() {
        for (tier in 3..4) {
            if (!EchoUiPromptCache.usesDocsIndex(tier, toolUse = true)) continue
            val trimmed = EchoUiPromptCache.section(tier, IntelligentUiLevel.BALANCED, docsIndex = true)
            val index = trimmed.substringAfter("### Reference index\n").substringBefore("\n\n").lines().drop(1)
            assertTrue(index.isNotEmpty())
            val tool = WeaveDocsTool(tier)
            val names = index.flatMap { it.substringAfter(": ").split(' ') }
            for (chunk in names.chunked(WeaveDocs.MAX_NAMES)) {
                val answer = WeaveDocs.answer(chunk, tier, EchoUiPromptCache.catalog(tier))
                assertFalse("tier $tier: ${answer.lines().filter { it.startsWith("unknown:") }}", answer.contains("unknown:"))
            }
            assertTrue(tool.handles("weave_docs"))
            assertTrue(tool.execute("{\"names\": [\"${names.first()}\"]}").startsWith(names.first()))
        }
    }

    @Test fun `weave_docs stops after its per-reply limit and when disabled`() {
        val tool = WeaveDocsTool(4)
        repeat(WeaveDocsTool.MAX_CALLS) { assertFalse(tool.execute("{\"names\": [\"Text\"]}").contains("limit reached")) }
        assertTrue(tool.execute("{\"names\": [\"Text\"]}").contains("limit reached"))
        tool.enabled = false
        assertFalse(tool.handles("weave_docs"))
        assertTrue(tool.schemas().isEmpty())
    }
}
