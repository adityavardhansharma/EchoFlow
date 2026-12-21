package com.echoflow.ui

import com.echoflow.data.StepTiming
import com.echoflow.data.StreamChunk
import com.echoflow.data.ToolEventJson
import com.echoflow.data.spanMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityClockTest {
    private val segments = mutableListOf<StreamSegment>()
    private val clock = ActivityClock(replyStartedAt = 1_000L)

    private fun at(now: Long, chunk: StreamChunk) {
        ChatSegmentReducer.reduce(segments, chunk)
        clock.stamp(segments, now)
    }

    @Test
    fun reasoningEndsWhenTheAnswerStarts() {
        at(2_000L, StreamChunk.Reasoning("a"))
        at(4_000L, StreamChunk.Reasoning("b"))
        at(7_000L, StreamChunk.Content("answer"))
        at(9_000L, StreamChunk.Content(" more"))
        assertEquals(StepTiming(1_000L, 6_000L), (segments[0] as StreamSegment.Reasoning).timing)
    }

    @Test
    fun overlappingSearchesAreCountedOnce() {
        at(1_000L, StreamChunk.SearchStarted("one"))
        at(2_000L, StreamChunk.SearchStarted("two"))
        at(5_000L, StreamChunk.SearchSources("two", emptyList()))
        at(6_000L, StreamChunk.SearchSources("one", emptyList()))
        assertEquals(5_000L, segments.map { (it as StreamSegment.Search).timing }.spanMs())
    }

    @Test
    fun stoppingDuringAQuietSearchKeepsTheWait() {
        at(1_000L, StreamChunk.SearchStarted("slow"))
        clock.stamp(segments, now = 11_000L)
        assertEquals(StepTiming(0L, 10_000L), (segments.single() as StreamSegment.Search).timing)
    }

    @Test
    fun timingSurvivesSavingAndIsAbsentOnOldReplies() {
        at(2_000L, StreamChunk.Reasoning("why"))
        at(5_000L, StreamChunk.Content("answer"))
        val draft = AssistantMessagePersistence.draft(segments, null, stopped = false)!!
        val restored = ToolEventJson.segmentsFromJson(ToolEventJson.segmentsToJson(draft.segments))
        assertEquals(StepTiming(1_000L, 4_000L), restored.first().timing)

        val old = ToolEventJson.segmentsFromJson("""[{"type":"reasoning","text":"why"}]""")
        assertNull(old.map { it.timing }.spanMs())
    }
}
