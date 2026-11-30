package com.echoflow.ui.screens

import com.echoflow.ui.screens.chat.StreamingTextPacer
import java.text.BreakIterator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingTextPacerTest {
    @Test fun `does not force a character when a frame has no reveal budget`() {
        val pacer = StreamingTextPacer()
        val text = "a".repeat(100)
        pacer.advance(text, 0L)
        var shown = 0
        for (frame in 1..10) shown = pacer.advance(text, frame * 10_000_000L)
        assertTrue(shown > 0)
        assertEquals(shown, pacer.advance(text, 100_000_001L))
    }

    @Test fun `reveal is monotonic and never splits a surrogate pair`() {
        val pacer = StreamingTextPacer()
        val text = "a\uD83D\uDE00b".repeat(40)
        var previous = 0
        for (frame in 0..300) {
            val shown = pacer.advance(text, frame * 16_666_667L)
            assertTrue(shown in previous..text.length)
            if (shown in 1 until text.length) {
                assertFalse(text[shown - 1].isHighSurrogate() && text[shown].isLowSurrogate())
            }
            previous = shown
        }
        assertEquals(text.length, previous)
    }

    @Test fun `reveal never splits a combining grapheme`() {
        val pacer = StreamingTextPacer()
        val text = "Cafe\u0301 noir ".repeat(30)
        for (frame in 0..300) {
            val shown = pacer.advance(text, frame * 16_666_667L)
            if (shown in 1 until text.length) {
                assertFalse("combining mark must stay with its base", text[shown].category == CharCategory.NON_SPACING_MARK)
            }
        }
    }

    @Test fun `late combining mark never retracts visible text`() {
        val pacer = StreamingTextPacer()
        var frame = 0L
        var shown = 0
        while (shown < 1) {
            shown = pacer.advance("e", frame)
            frame += 16_666_667L
        }

        assertEquals(1, shown)
        val extended = "e\u0301x"
        val next = pacer.advance(extended, frame)
        val graphemes = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(extended) }
        assertTrue(next >= shown)
        assertTrue("reveal must remain on a grapheme boundary", graphemes.isBoundary(next))
    }

    @Test fun `resuming does not turn elapsed background time into reveal credit`() {
        val pacer = StreamingTextPacer()
        val text = "a".repeat(1000)
        var shown = 0
        for (frame in 0..20) shown = pacer.advance(text, frame * 16_666_667L)
        pacer.resume()
        assertEquals(shown, pacer.advance(text, 60_000_000_000L))
    }

    @Test fun `a resumed pacer only reveals text that is new`() {
        val pacer = StreamingTextPacer()
        val text = "a".repeat(500)
        pacer.startAt(500)
        assertEquals(500, pacer.advance(text, 0L))
        val longer = text + "b".repeat(20)
        var shown = 0
        for (frame in 1..120) shown = pacer.advance(longer, frame * 16_666_667L)
        assertEquals(longer.length, shown)
        // It never goes back to type the old part again.
        assertTrue(pacer.advance(longer, 121 * 16_666_667L) >= 500)
    }

    @Test fun `a backlog longer than a screen catches up within one frame`() {
        val pacer = StreamingTextPacer()
        val text = "word ".repeat(400)
        pacer.advance(text, 0L)
        pacer.advance(text, 100_000_000L) // opens the 80 ms start buffer
        pacer.advance(text, 200_000_000L) // buffer elapsed, typing starts
        val shown = pacer.advance(text, 216_666_667L)
        assertTrue("still typing ${text.length - shown} of ${text.length}", text.length - shown <= 160)
        val graphemes = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        assertTrue(graphemes.isBoundary(shown))
    }
}
