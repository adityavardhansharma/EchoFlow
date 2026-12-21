package com.echoflow.ui

import com.echoflow.data.StepTiming

/**
 * Records when each reasoning and search step of one reply ran. Called after every stream event,
 * so a step already carries its time so far if the reply is stopped or the connection drops.
 */
internal class ActivityClock(private val replyStartedAt: Long) {
    private val starts = HashMap<Int, Long>()
    private val open = HashSet<Int>()

    fun stamp(segments: MutableList<StreamSegment>, now: Long) {
        val at = (now - replyStartedAt).coerceAtLeast(0L)
        for (index in segments.indices) {
            val segment = segments[index]
            val running = when (segment) {
                is StreamSegment.Reasoning -> index == segments.lastIndex
                is StreamSegment.Search -> segment.active
                else -> false
            }
            if (running) {
                starts.getOrPut(index) { at }
                open += index
            } else if (!open.remove(index)) {
                continue // never started, or already closed by an earlier event
            }
            val timing = StepTiming(starts.getValue(index), at)
            segments[index] = when (segment) {
                is StreamSegment.Reasoning -> segment.copy(timing = timing)
                is StreamSegment.Search -> segment.copy(timing = timing)
                else -> segment
            }
        }
    }
}
