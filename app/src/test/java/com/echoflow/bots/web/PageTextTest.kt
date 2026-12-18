package com.echoflow.bots.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTextTest {
    @Test
    fun cleanDropsImagesEmptyLinksAndTrackingQueries() {
        val md = "![logo](https://x.com/a.png)\n[](https://x.com)\n\n\n\n[Pegasus](https://nike.com/t/pegasus?" +
            "a=1".repeat(30) + ") [js](javascript:void(0)\n"
        val out = PageText.clean(md)
        assertFalse(out.contains("logo"))
        assertTrue(out, out.contains("[Pegasus](https://nike.com/t/pegasus)"))
        assertFalse(out.contains("\n\n\n"))
    }

    @Test
    fun partsSplitAtParagraphsAndCoverEverything() {
        val text = (1..500).joinToString("\n\n") { "Paragraph number $it." }
        val parts = PageText.parts(text, size = 1_000)
        assertTrue(parts.size > 5)
        assertTrue(parts.all { it.length <= 1_000 })
        assertTrue(parts.all { it.startsWith("Paragraph") })
        assertEquals(500, parts.sumOf { p -> p.split("\n\n").size })
    }

    @Test
    fun findPrefersThePhraseThenAllWords() {
        val text = (1..300).joinToString("\n\n") { "Item $it is blue" } + "\n\nThe Pegasus 41 costs \$140 in size 10"
        val exact = PageText.find(text, "pegasus 41", size = 1_000)
        assertEquals(1, exact.size)
        assertTrue(exact.single().startsWith("(part "))
        assertTrue(exact.single().contains("\$140"))
        val words = PageText.find(text, "size pegasus", size = 1_000)
        assertTrue(words.single().contains("\$140"))
        assertTrue(PageText.find(text, "vomero").isEmpty())
    }

    @Test
    fun renderExplainsEmptyAndErrorPages() {
        val empty = PageText.render(WebPage("https://a.com", "", ""))
        assertTrue(empty.contains("no readable text"))
        val error = PageText.render(WebPage("https://a.com/x", "Not found", "Sorry", status = 404))
        assertTrue(error.contains("HTTP 404"))
    }

    @Test
    fun onlyWebAddressesAreRead() {
        assertTrue(PageText.isWebUrl("https://www.nike.com/w"))
        assertTrue(PageText.isWebUrl("http://example.com"))
        assertFalse(PageText.isWebUrl("file:///etc/hosts"))
        assertFalse(PageText.isWebUrl("nike.com"))
        assertFalse(PageText.isWebUrl("javascript:alert(1)"))
    }
}
