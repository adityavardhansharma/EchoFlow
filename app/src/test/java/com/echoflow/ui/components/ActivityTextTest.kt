package com.echoflow.ui.components

import com.echoflow.data.SearchSource
import com.echoflow.data.StepTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityTextTest {
    @Test
    fun aHeadingBecomesTheTitleAndLeavesTheBody() {
        assertEquals(
            ActivityText.Thought("Comparing costs", "Home rates vary."),
            ActivityText.thought("**Comparing costs**\n\nHome rates vary."),
        )
        assertEquals("Comparing costs", ActivityText.thought("## Comparing costs\nHome rates vary.").title)
    }

    @Test
    fun withoutAHeadingTheFirstSentenceIsTheTitle() {
        val thought = ActivityText.thought("Assume 3.5 miles per kWh. Then compare.")
        assertEquals("Assume 3.5 miles per kWh", thought.title)
        assertEquals("Assume 3.5 miles per kWh. Then compare.", thought.body)
        assertEquals("Thought", ActivityText.thought("").title)
    }

    @Test
    fun longTitlesAreCutAtAWord() {
        val title = ActivityText.thought("word ".repeat(40)).title
        assertTrue(title.length <= 61 && title.endsWith("word…"))
    }

    @Test
    fun aHeadingTooLongForTheTitleStaysReadableInTheBody() {
        val heading = "word ".repeat(20).trim()
        val thought = ActivityText.thought("**$heading**\n\nBody.")
        assertTrue(thought.title.endsWith("…"))
        assertEquals("**$heading**\n\nBody.", thought.body)
    }

    @Test
    fun liveNoteFollowsTheNewestFinishedThought() {
        assertEquals("Second one.", ActivityText.liveNote("First one. Second one. Third is still"))
        assertEquals("Checking rates", ActivityText.liveNote("Intro.\n**Checking rates**\nThe first site"))
        assertEquals("Just started", ActivityText.liveNote("Just started"))
    }

    @Test
    fun summarySaysHowLongOrWhatHappened() {
        val source = SearchSource(title = "A", url = "https://a.com")
        val thought = ActivityStep.Thought("x", active = false, timing = StepTiming(0, 6_000))
        val search = ActivityStep.Search("q", listOf(source), active = false, timing = StepTiming(6_000, 14_000))
        assertEquals(TrailSummary("Worked for 14s", "1 source"), TrailSummary.of(listOf(thought, search)))
        assertEquals(TrailSummary("Thought for 6s", null), TrailSummary.of(listOf(thought)))
        assertEquals("Searched the web", TrailSummary.of(listOf(search.copy(timing = null))).title)
        assertEquals("Thought it through", TrailSummary.of(listOf(thought.copy(timing = null))).title)
    }
}
