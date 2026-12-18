package com.echoflow.bots.agent

import android.content.Context
import com.echoflow.bots.Bot
import com.echoflow.bots.BotApprovalRequest
import com.echoflow.bots.BotChat
import com.echoflow.bots.BotMessage
import com.echoflow.bots.BotRepository
import com.echoflow.bots.BotStep
import com.echoflow.bots.computer.ComputerManager
import com.echoflow.bots.computer.ComputerSession
import com.echoflow.data.ChatMessage
import com.echoflow.data.KeepAliveService
import com.echoflow.data.ScheduleModelRunner
import com.echoflow.data.ScheduleWebAccess
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs bots. Process-wide rather than per screen, so a bot keeps working when the person leaves
 * its chat or the app (a [KeepAliveService] holds the process while any bot works) and the hub,
 * the chat and notifications all see the same live state.
 */
class BotRuntime private constructor(context: Context) {
    private val appContext = context.applicationContext
    val repository = BotRepository(appContext)
    private val computer = ComputerManager.get(appContext)
    private val runner = ScheduleModelRunner(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val approvals = ConcurrentHashMap<String, CompletableDeferred<ApprovalDecision>>()
    private val handBacks = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    /** Bot id → chat id, for every bot answering right now. */
    private val _working = MutableStateFlow<Map<String, String>>(emptyMap())
    val working: StateFlow<Map<String, String>> = _working.asStateFlow()

    /** Bot id → why the person has its screen (null reason: they took it themselves). */
    private val _takeovers = MutableStateFlow<Map<String, String?>>(emptyMap())
    val takeovers: StateFlow<Map<String, String?>> = _takeovers.asStateFlow()

    /** The bot chat on screen, so its replies don't raise notifications or unread dots. */
    @Volatile var visibleChatId: String? = null

    init {
        scope.launch { repository.messages.stopOrphans() }
    }

    fun isBusy(chatId: String) = jobs[chatId]?.isActive == true

    /** Posts the person's [text] in [chatId] and has the chat's bot(s) answer. */
    fun send(chatId: String, text: String) {
        if (text.isBlank() || isBusy(chatId)) return
        val job = scope.launch {
            val chat = repository.chats.get(chatId) ?: return@launch
            repository.messages.upsert(BotMessage(UUID.randomUUID().toString(), chatId, "user", text = text.trim()))
            repository.chats.touch(chatId, "You: ${text.trim().take(80)}", unread = false)
            respond(chat, text)
        }
        track(chatId, job)
    }

    /** Stops whatever the chat's bots are doing; their replies keep what they had so far. */
    /** Stops the chat's run and waits until its last write (the "Stopped" reply) has landed. */
    suspend fun stopAndJoin(chatId: String) {
        jobs.remove(chatId)?.cancelAndJoin()
    }

    /** Stops every active run involving [botId] and waits for them to finish before deleting the bot. */
    suspend fun stopBotAndJoin(botId: String) {
        val chatIds = buildSet {
            repository.chats.all().filter { botId in it.botIds }.forEach { add(it.id) }
            _working.value[botId]?.let { add(it) }
        }
        chatIds.forEach { stopAndJoin(it) }
    }

    fun stop(chatId: String) {
        jobs.remove(chatId)?.cancel()
    }

    fun decide(messageId: String, decision: ApprovalDecision) {
        approvals.remove(messageId)?.complete(decision)
    }

    /** The person grabs [botId]'s screen; the bot waits before its next computer action. */
    fun takeOver(botId: String) {
        _takeovers.update { it + (botId to (it[botId])) }
    }

    /** The person gives the screen back; a bot waiting on it continues. */
    fun handBack(botId: String) {
        _takeovers.update { it - botId }
        handBacks.remove(botId)?.complete(Unit)
    }

    private fun track(chatId: String, job: Job) {
        jobs[chatId] = job
        job.invokeOnCompletion { jobs.remove(chatId, job) }
    }

    /** Who answers a message. One-to-one: the bot. Groups are planned in [planResponders]. */
    private suspend fun respond(chat: BotChat, text: String) {
        val members = chat.botIds.mapNotNull { repository.bots.get(it) }
        if (members.isEmpty()) return
        for (bot in planResponders(chat, members, text)) {
            runBot(bot, chat, members)
        }
    }

    internal fun planResponders(chat: BotChat, members: List<Bot>, text: String): List<Bot> = members.take(1)

    private suspend fun runBot(bot: Bot, chat: BotChat, members: List<Bot>) {
        val messageId = UUID.randomUUID().toString()
        var row = BotMessage(messageId, chat.id, "bot", botId = bot.id, text = "", status = "working")
        val usesComputer = bot.useComputer && computer.store.isConnected
        var started = false
        var keptAlive = false
        var counted = false
        var lastWrite = 0L
        val writeLock = kotlinx.coroutines.sync.Mutex()
        suspend fun save(update: (BotMessage) -> BotMessage, force: Boolean = false) {
            writeLock.lock()
            try {
                row = update(row)
                val now = System.currentTimeMillis()
                if (force || now - lastWrite > 250) { repository.messages.upsert(row); lastWrite = now }
            } finally { writeLock.unlock() }
        }
        // Streamed text, steps and screenshots are applied in order by one writer, and drained
        // before the final save, so a late partial update can never overwrite the finished reply.
        val updates = Channel<(BotMessage) -> BotMessage>(Channel.UNLIMITED)
        val writer = scope.launch { for (update in updates) save(update, force = true) }
        suspend fun drain() = withContext(kotlinx.coroutines.NonCancellable) { updates.close(); writer.join() }
        try {
            repository.messages.upsert(row)
            _working.update { it + (bot.id to chat.id) }
            started = true
            withContext(Dispatchers.Main) { keptAlive = runCatching { KeepAliveService.acquire(appContext, "${bot.name} is working…") }.isSuccess }
            if (usesComputer) { computer.runStarted(); counted = true }
            val web = runner.webAccess(bot.modelId)
            val tools = BotToolset(
                computer = usesComputer,
                webSearch = bot.useWeb && web is ScheduleWebAccess.Client,
                teammates = if (chat.isGroup) members.filter { it.id != bot.id }.map { it.name } else emptyList(),
            )
            val system = BotPrompts.system(bot, tools, groupTitle = chat.title.takeIf { chat.isGroup })
            val history = history(bot, members, repository.messages.list(chat.id).filter { it.id != messageId })
            val host = object : BotRunHost {
                override fun complete(history: List<ChatMessage>): Flow<String> =
                    runner.stream(bot.modelId, history, system, serverWebSearch = bot.useWeb && web is ScheduleWebAccess.Server)

                override suspend fun computer(): ComputerSession {
                    if (!usesComputer) error("This bot has no computer.")
                    return computer.session()
                }

                override suspend fun webSearch(query: String): String {
                    val provider = (web as? ScheduleWebAccess.Client)?.provider ?: return "Web search isn't set up."
                    val results = runner.search(provider, query).take(6)
                    if (results.isEmpty()) return "No results."
                    return results.joinToString("\n\n") { "${it.title}\n${it.url}\n${it.snippet.orEmpty().take(400)}" }
                }

                override suspend fun remember(fact: String) {
                    val current = repository.bots.get(bot.id)?.memory.orEmpty()
                    val lines = (current.lines().filter { it.isNotBlank() } + "- ${fact.removePrefix("- ")}").takeLast(MAX_MEMORY_LINES)
                    repository.bots.setMemory(bot.id, lines.joinToString("\n"))
                }

                override suspend fun handOff(botName: String, message: String): String = handOffTo(chat, bot, members, botName, message)

                override suspend fun approve(request: BotApprovalRequest): ApprovalDecision {
                    val waiter = CompletableDeferred<ApprovalDecision>()
                    approvals[messageId] = waiter
                    save({ it.copy(status = "waiting", approvalJson = request.toJson()) }, force = true)
                    BotNotifications.needsYou(appContext, chat.id, bot.name, "Wants to: ${request.summary}", visible = isVisible(chat.id))
                    val decision = try { waiter.await() } finally { approvals.remove(messageId) }
                    save({ it.copy(status = "working", approvalJson = null) }, force = true)
                    return decision
                }

                override suspend fun awaitHuman(reason: String?) {
                    if (reason == null && !_takeovers.value.containsKey(bot.id)) return
                    val waiter = handBacks.getOrPut(bot.id) { CompletableDeferred() }
                    if (reason != null) {
                        _takeovers.update { it + (bot.id to reason) }
                        save({ it.copy(status = "waiting") }, force = true)
                        BotNotifications.needsYou(appContext, chat.id, bot.name, reason, visible = isVisible(chat.id))
                    }
                    waiter.await()
                    save({ it.copy(status = "working") }, force = true)
                }

                override fun onText(text: String) { updates.trySend { it.copy(text = text) } }
                override fun onSteps(steps: List<BotStep>) { updates.trySend { it.copy(stepsJson = BotStep.json(steps)) } }
                override fun onScreenshot(file: File) { updates.trySend { it.copy(screenshotPath = file.absolutePath) } }
                override fun screenshotFile(): File =
                    File(appContext.cacheDir, "bots/${bot.id}/screen-${System.currentTimeMillis()}.jpg").also { pruneShots(it.parentFile) }
            }
            val outcome = BotAgent(host, tools, bot.approval, bot.display).run(history)
            drain()
            save({ it.copy(text = outcome.text, stepsJson = BotStep.json(outcome.steps), status = "done", approvalJson = null) }, force = true)
            val visible = isVisible(chat.id)
            repository.chats.touch(chat.id, "${bot.name}: ${outcome.text.take(80)}", unread = !visible)
            BotNotifications.replied(appContext, chat.id, bot.name, outcome.text, visible = visible)
        } catch (e: CancellationException) {
            drain()
            withContext(kotlinx.coroutines.NonCancellable) {
                if (started) save({ it.copy(status = "stopped", approvalJson = null, text = it.text.ifBlank { "Stopped." }) }, force = true)
            }
            throw e
        } catch (e: Exception) {
            drain()
            save({ it.copy(status = "failed", approvalJson = null, text = it.text.ifBlank { e.message ?: "Something went wrong." }) }, force = true)
            repository.chats.touch(chat.id, "${bot.name} couldn't finish", unread = !isVisible(chat.id))
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                updates.close()
                if (started) _working.update { it - bot.id }
                _takeovers.update { it - bot.id }
                handBacks.remove(bot.id)?.cancel()
                if (counted) computer.runFinished()
                if (keptAlive) withContext(Dispatchers.Main) { runCatching { KeepAliveService.release(appContext) } }
            }
        }
    }

    /** Group hand-off; groups arrive in a later change, so one-to-one bots have no teammates. */
    internal suspend fun handOffTo(chat: BotChat, from: Bot, members: List<Bot>, name: String, message: String): String =
        "There is no bot called $name here."

    private fun isVisible(chatId: String) = visibleChatId == chatId && BotNotifications.appInForeground(appContext)

    private fun pruneShots(dir: File?) {
        val shots = dir?.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        shots.drop(KEEP_SHOTS).forEach { it.delete() }
    }

    companion object {
        private const val MAX_MEMORY_LINES = 60
        private const val KEEP_SHOTS = 40

        /**
         * The conversation as [bot] sees it: its own replies as the assistant, the person's and
         * other bots' messages as the user (other bots prefixed with their name). Consecutive
         * same-role turns are merged, since several providers require strict alternation.
         */
        internal fun history(bot: Bot, members: List<Bot>, messages: List<BotMessage>): List<ChatMessage> {
            val names = members.associate { it.id to it.name }
            val turns = mutableListOf<Pair<String, String>>()
            messages.takeLast(MAX_HISTORY).forEach { m ->
                val content = m.text.trim()
                if (content.isEmpty() || m.role == "event") return@forEach
                val (role, text) = when {
                    m.role == "user" -> "user" to content
                    m.botId == bot.id -> "assistant" to content
                    else -> "user" to "[${names[m.botId] ?: "Another bot"}]: $content"
                }
                if (turns.lastOrNull()?.first == role) turns[turns.lastIndex] = role to (turns.last().second + "\n\n" + text)
                else turns += role to text
            }
            while (turns.firstOrNull()?.first == "assistant") turns.removeAt(0)
            return turns.mapIndexed { i, (role, text) -> ScheduleModelRunner.message(role, text, at = i.toLong()) }
        }

        private const val MAX_HISTORY = 40

        @Volatile private var instance: BotRuntime? = null
        fun get(context: Context): BotRuntime = instance ?: synchronized(this) {
            instance ?: BotRuntime(context).also { instance = it }
        }
    }
}
