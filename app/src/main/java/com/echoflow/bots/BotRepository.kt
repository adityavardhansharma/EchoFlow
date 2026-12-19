package com.echoflow.bots

import android.content.Context
import java.util.UUID
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

/** Bots, their conversations and messages: the one place that keeps the three consistent. */
class BotRepository(context: Context) {
    private val db = BotsDatabase.get(context)
    val bots = db.bots()
    val chats = db.chats()
    val messages = db.messages()

    fun observeBots(): Flow<List<Bot>> = bots.observeAll()
    fun observeChats(): Flow<List<BotChat>> = chats.observeAll()

    /**
     * Saves [bot], giving a new one the lowest free display so bots never share a screen. In one
     * transaction, so two bots created at once can't pick the same display.
     */
    suspend fun save(bot: Bot): Bot = db.withTransaction {
        val existing = bots.get(bot.id)
        val display = existing?.display ?: freeDisplay()
            ?: throw IllegalStateException("You can have up to $MAX_DISPLAYS bots, one per screen of the computer. Delete one to make room.")
        val saved = bot.copy(display = display, createdAt = existing?.createdAt ?: bot.createdAt, updatedAt = System.currentTimeMillis())
        bots.upsert(saved)
        saved
    }

    /** Deletes a bot, its one-to-one chat, and removes it from groups (a group left with one bot is dissolved into nothing). */
    suspend fun delete(botId: String) = db.withTransaction {
        bots.delete(botId)
        chats.all().filter { botId in it.botIds }.forEach { chat ->
            val remaining = chat.botIds - botId
            if (!chat.isGroup || remaining.size < 2) {
                messages.deleteChat(chat.id)
                chats.delete(chat)
            } else {
                chats.update(chat.copy(botIdsJson = BotChat.ids(remaining)))
            }
        }
    }

    /** The bot's own chat, created on first open. */
    suspend fun directChat(botId: String): BotChat =
        chats.all().firstOrNull { !it.isGroup && it.botIds == listOf(botId) }
            ?: BotChat(id = UUID.randomUUID().toString(), botIdsJson = BotChat.ids(listOf(botId))).also { chats.insert(it) }

    suspend fun createGroup(botIds: List<String>, title: String): BotChat {
        require(botIds.size in 2..MAX_GROUP) { "A group has 2 to $MAX_GROUP bots." }
        require(botIds.distinct().size == botIds.size) { "Each bot can join a group once." }
        // Bots address each other by name in a group, so names must tell them apart.
        val names = botIds.mapNotNull { bots.get(it)?.name?.trim()?.lowercase() }
        require(names.distinct().size == names.size) { "Two of these bots share a name. Rename one so the others can tell them apart." }
        return BotChat(
            id = UUID.randomUUID().toString(),
            botIdsJson = BotChat.ids(botIds),
            title = title.trim().ifBlank { "Group" },
        ).also { chats.insert(it) }
    }

    suspend fun deleteChat(chatId: String) = db.withTransaction {
        chats.get(chatId)?.let { chats.delete(it) }
        messages.deleteChat(chatId)
    }

    /** The lowest display no bot uses, or null when all of them are taken. */
    private suspend fun freeDisplay(): Int? {
        val used = bots.all().map { it.display }.toSet()
        return (1..MAX_DISPLAYS).firstOrNull { it !in used }
    }

    companion object {
        const val MAX_GROUP = 6
        const val MAX_DISPLAYS = 16
    }
}

/** Starting points for a new bot; the person can change every field. */
data class BotTemplate(
    val name: String,
    val tagline: String,
    val job: String,
    val shape: BotShape,
    val tone: BotTone,
    /** Web bots browse in the cloud browser; only bots that need files, code or a desktop start with the computer. */
    val useComputer: Boolean = false,
    val useBrowser: Boolean = true,
    val approval: BotApproval = BotApproval.Risky,
)

object BotTemplates {
    val all = listOf(
        BotTemplate(
            "Scout", "Researches anything on the web",
            "You are a meticulous researcher. Dig through the live web: search, read pages, and use the browser when a site needs clicking. " +
                "open primary sources, compare them, and come back with a short, well-sourced answer. " +
                "Quote numbers exactly and always list the pages you used.",
            BotShape.Sunny, BotTone.Primary,
        ),
        BotTemplate(
            "Shopper", "Finds and compares products",
            "You find the best option to buy. Search retailers in the browser, compare price, delivery, " +
                "reviews and return policy, and present a short ranked shortlist with links. " +
                "Never buy anything or enter payment details — stop and ask the person to take over at checkout.",
            BotShape.Clover, BotTone.Tertiary,
        ),
        BotTemplate(
            "Builder", "Writes and runs code",
            "You are a pragmatic software engineer with a Linux computer. Use the shell to write, run and test " +
                "code in /root/workspace, install what you need, and report what you built and how to use it. " +
                "Prefer small, working steps and show the important output.",
            BotShape.Gem, BotTone.Secondary, useComputer = true, approval = BotApproval.Never,
        ),
        BotTemplate(
            "Watcher", "Monitors pages for changes",
            "You check websites for changes the person cares about — prices, stock, announcements, schedules — " +
                "and report only what changed since last time, with the evidence. Remember what you saw with the " +
                "remember tool so the next check can compare.",
            BotShape.Flower, BotTone.Primary,
        ),
        BotTemplate(
            "Planner", "Plans trips and events",
            "You plan trips and events end to end: research options in the browser, check dates, opening hours " +
                "and travel times, and produce a clear day-by-day plan with costs. Never book or pay — ask the " +
                "person to take over for that.",
            BotShape.Puffy, BotTone.Tertiary,
        ),
        BotTemplate(
            "Writer", "Drafts and edits text",
            "You are a sharp editor and writer. Draft, tighten and restructure text in the person's voice. " +
                "Research facts on the web when a claim needs checking.",
            BotShape.Pill, BotTone.Secondary, useBrowser = false,
        ),
    )
}
