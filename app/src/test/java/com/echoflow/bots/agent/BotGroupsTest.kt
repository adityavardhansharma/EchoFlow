package com.echoflow.bots.agent

import com.echoflow.bots.Bot
import com.echoflow.bots.BotMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BotGroupsTest {
    private val scout = Bot(id = "s", name = "Scout", job = "", modelId = "m")
    private val shopper = Bot(id = "p", name = "Shopper", job = "", modelId = "m")
    private val builder = Bot(id = "b", name = "Builder", job = "", modelId = "m")
    private val group = listOf(scout, shopper, builder)

    private fun plan(text: String) = BotRuntime.planResponders(group, text).map { it.name }

    @Test
    fun noMentionGoesToTheLead() = assertEquals(listOf("Scout"), plan("Find me a laptop"))

    @Test
    fun mentionsPickBotsInTheOrderWritten() =
        assertEquals(listOf("Builder", "Shopper"), plan("@builder set it up, then @Shopper price it"))

    @Test
    fun everyoneAnswersForEveryone() {
        assertEquals(listOf("Scout", "Shopper", "Builder"), plan("@everyone say hi"))
        assertEquals(listOf("Scout", "Shopper", "Builder"), plan("hey @all"))
    }

    @Test
    fun mentionMustBeAWholeName() =
        assertEquals(listOf("Scout"), plan("ask @Shoppers or email me@builder.com"))

    @Test
    fun theLongestNameWinsAtAMention() {
        val pro = Bot(id = "sp", name = "Scout Pro", job = "", modelId = "m")
        val names = BotRuntime.planResponders(listOf(scout, pro, shopper), "@Scout Pro compare these").map { it.name }
        assertEquals(listOf("Scout Pro"), names)
        assertEquals(listOf("Scout"), BotRuntime.planResponders(listOf(scout, pro, shopper), "@Scout look").map { it.name })
        assertEquals(
            listOf("Scout Pro", "Scout"),
            BotRuntime.planResponders(listOf(scout, pro, shopper), "@Scout Pro compare these, then @Scout summarize").map { it.name },
        )
    }

    @Test
    fun broadcastWordPrefixDoesNotOverrideBotMention() {
        val allStar = Bot(id = "a", name = "All Star", job = "", modelId = "m")
        val hereMaps = Bot(id = "h", name = "Here Maps", job = "", modelId = "m")
        val team = listOf(scout, allStar, hereMaps)
        assertEquals(listOf("All Star"), BotRuntime.planResponders(team, "@All Star check this").map { it.name })
        assertEquals(listOf("Here Maps"), BotRuntime.planResponders(team, "@Here Maps route home").map { it.name })
        assertEquals(listOf("Scout", "All Star", "Here Maps"), BotRuntime.planResponders(team, "@all check this").map { it.name })
        assertEquals(listOf("Scout", "All Star", "Here Maps"), BotRuntime.planResponders(team, "@All Star and @everyone").map { it.name })
    }

    @Test
    fun oneToOneAlwaysTheBot() =
        assertEquals(listOf("Scout"), BotRuntime.planResponders(listOf(scout), "@Builder hi").map { it.name })

    @Test
    fun handOffNotesReachTheNextBotButSystemNotesDont() {
        val msgs = listOf(
            BotMessage("1", "c", "user", text = "Plan a trip"),
            BotMessage("2", "c", "bot", botId = "s", text = "Found flights"),
            BotMessage("3", "c", "event", botId = "s", text = "Scout asked Shopper: book the cheapest"),
            BotMessage("4", "c", "event", text = "The bots took 6 turns, so they've paused."),
        )
        val history = BotRuntime.history(shopper, group, msgs)
        assertEquals(1, history.size)
        assertEquals("Plan a trip\n\n[Scout]: Found flights\n\n(note) Scout asked Shopper: book the cheapest", history[0].content)
    }
}
