package com.echoflow.bots

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * A bot: a named, always-available teammate with its own job, model, memory and screen on the
 * shared cloud computer. Unlike a chat persona it keeps working across conversations — the same
 * bot answers in its own chat and in every group it's part of.
 */
@Entity(tableName = "bots")
data class Bot(
    @PrimaryKey val id: String,
    val name: String,
    /** The standing brief: what this bot is for, how it should work, what it must never do. */
    val job: String,
    /** Avatar silhouette, a [BotShape] name. */
    val shape: String = BotShape.Cookie.name,
    /** Avatar colour, a [BotTone] name — a theme role, so it fits every palette. */
    val tone: String = BotTone.Primary.name,
    /** Model id in the same format as chat (`openrouter id`, `custom/...`, `local/...`). */
    val modelId: String,
    val useComputer: Boolean = true,
    val useWeb: Boolean = true,
    /** The cloud browser (Firecrawl) for clicking through websites without the computer. */
    val useBrowser: Boolean = true,
    /** When the bot must ask before acting, a [BotApproval] name. */
    val approval: String = BotApproval.Risky.name,
    /** X display on the shared computer (1…16), so bots don't fight over one mouse. */
    val display: Int = 1,
    /** Facts the bot chose to remember with its `remember` tool, newest last. */
    val memory: String = "",
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A conversation: with one bot, or a group of 2–6 bots. */
@Entity(tableName = "bot_chats")
data class BotChat(
    @PrimaryKey val id: String,
    /** Member bot ids, JSON array, in the order they were added. */
    val botIdsJson: String,
    /** Group name; empty for a one-to-one chat (the bot's name is shown instead). */
    val title: String = "",
    val preview: String = "",
    val unread: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val botIds: List<String> get() = runCatching {
        JSONArray(botIdsJson).let { a -> (0 until a.length()).map { a.getString(it) } }
    }.getOrDefault(emptyList())
    val isGroup get() = botIds.size > 1

    companion object {
        fun ids(ids: List<String>) = JSONArray(ids).toString()
    }
}

/**
 * One line of a bot conversation. Bot replies carry their tool [steps] (what the bot did on the
 * computer, searched, ran) so the transcript shows the work, not just the answer.
 */
@Entity(tableName = "bot_messages", indices = [Index("chatId", "createdAt")])
data class BotMessage(
    @PrimaryKey val id: String,
    val chatId: String,
    /** "user", "bot", or "event" (handoffs, computer state, system notes). */
    val role: String,
    val botId: String? = null,
    val text: String,
    /** JSON list of [BotStep]. */
    val stepsJson: String = "[]",
    /** Local file of the last screenshot this reply saw, shown as a thumbnail. */
    val screenshotPath: String? = null,
    /** "working", "done", "stopped", "failed", "waiting" (on an approval or a take-over). */
    val status: String = "done",
    /** A pending approval request, JSON [BotApprovalRequest], while [status] is "waiting". */
    val approvalJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val steps: List<BotStep> get() = BotStep.list(stepsJson)
}

/** One thing a bot did while answering: a click, a command, a search, a handoff. */
data class BotStep(val tool: String, val summary: String, val ok: Boolean = true, val detail: String = "") {
    fun toJson(): JSONObject = JSONObject().put("tool", tool).put("summary", summary).put("ok", ok).put("detail", detail)

    companion object {
        fun list(json: String): List<BotStep> = runCatching {
            val a = JSONArray(json)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                BotStep(o.optString("tool"), o.optString("summary"), o.optBoolean("ok", true), o.optString("detail"))
            }
        }.getOrDefault(emptyList())

        fun json(steps: List<BotStep>): String = JSONArray(steps.map { it.toJson() }).toString()
    }
}

/** A bot asking before it does something consequential. */
data class BotApprovalRequest(val tool: String, val summary: String, val argumentsJson: String) {
    fun toJson(): String = JSONObject().put("tool", tool).put("summary", summary).put("arguments", argumentsJson).toString()

    companion object {
        fun parse(json: String?): BotApprovalRequest? = json?.let {
            runCatching { JSONObject(it).let { o -> BotApprovalRequest(o.getString("tool"), o.getString("summary"), o.optString("arguments")) } }.getOrNull()
        }
    }
}

enum class BotShape { Cookie, Clover, Flower, Sunny, Pill, Gem, Burst, Heart, Arch, Puffy }

enum class BotTone { Primary, Secondary, Tertiary, Error }

enum class BotApproval(val label: String, val description: String) {
    Always("Ask every time", "Ask before any action in the browser, on the computer or in the shell."),
    Risky("Ask for risky actions", "Ask before purchases, sending, posting, deleting or signing in."),
    Never("Work freely", "Never ask. Best for research bots on a disposable computer."),
}
