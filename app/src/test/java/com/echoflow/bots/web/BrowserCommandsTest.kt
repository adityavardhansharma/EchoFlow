package com.echoflow.bots.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserCommandsTest {
    @Test
    fun tokensFollowShellQuoting() {
        assertEquals(listOf("fill", "@e3", "pegasus 41"), BrowserCommands.tokens("fill @e3 \"pegasus 41\""))
        assertEquals(listOf("fill", "@e3", "it's \"ok\""), BrowserCommands.tokens("fill @e3 \"it's \\\"ok\\\"\""))
        assertEquals(listOf("type", "@e1", "a b"), BrowserCommands.tokens("type @e1 'a b'"))
        assertNull(BrowserCommands.tokens("fill @e3 \"open"))
    }

    @Test
    fun onlyPageCommandsPassAndEveryTokenIsQuoted() {
        assertEquals("'press' 'Enter'", BrowserCommands.prepare("agent-browser press Enter").getOrThrow())
        assertEquals("'fill' '@e1' 'x'\\''; ls'", BrowserCommands.prepare("fill @e1 \"x'; ls\"").getOrThrow())
        listOf("eval alert(1)", "cookies get", "upload @e1 /etc/hosts", "network route x", "open file:///etc/hosts", "")
            .forEach { assertTrue(it, BrowserCommands.prepare(it).isFailure) }
    }

    @Test
    fun typedTextIsWhatGoesIntoThePage() {
        assertEquals("place order now", BrowserCommands.typedText("fill @e2 \"place order now\""))
        assertEquals("", BrowserCommands.typedText("click @e9"))
    }

    @Test
    fun stepsUseElementNamesFromTheSnapshot() {
        val names = BrowserSteps.elements(
            """
            - link "Sign In" [ref=e62]
            - menuitem "Help menu" [expanded=false, ref=e69]
            - searchbox "Search Products" [ref=e79]
            """.trimIndent(),
        )
        assertEquals(mapOf("e62" to "Sign In", "e69" to "Help menu", "e79" to "Search Products"), names)
        assertEquals("Clicked “Sign In”", BrowserSteps.describe("click @e62", names))
        assertEquals("Typed “size 10” into “Search Products”", BrowserSteps.describe("fill @e79 \"size 10\"", names))
        assertEquals("Opened nike.com", BrowserSteps.describe("open https://www.nike.com/w", names))
        assertEquals("Clicked @e5", BrowserSteps.describe("click @e5", names))
    }
}
