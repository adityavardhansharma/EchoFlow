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
import com.echoflow.bots.web.BotBrowser
import com.echoflow.bots.web.BotBrowsers
import com.echoflow.bots.web.FirecrawlBrowser
import com.echoflow.bots.web.FirecrawlWeb
import com.echoflow.bots.web.WebPage
import com.echoflow.data.SettingsRepository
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.withLock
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
    private val settings = SettingsRepository(appContext)
    /** Light web access; uses the Firecrawl key from Settings → Web search when there is one. */
    private val web = FirecrawlWeb({ settings.getSearchApiKeyDirect("firecrawl") })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Each conversation's cloud browser, kept briefly between replies for follow-ups. */
    val browsers = BotBrowsers(FirecrawlBrowser(web), scope)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val approvals = ConcurrentHashMap<String, CompletableDeferred<ApprovalDecision>>()
    private val handBacks = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    /** Chat id → bots still to answer the current message (hand-offs join the end). */
    private val queues = ConcurrentHashMap<String, ArrayDeque<Bot>>()

    /** Bot id → chat id, for every bot answering right now. */
    private val _working = MutableStateFlow<Map<String, String>>(emptyMap())
    val working: StateFlow<Map<String, String>> = _working.asStateFlow()

    /** Chat ids with an active or queued run, including while waiting for a busy bot's lock. */
    private val _busyChats = MutableStateFlow<Set<String>>(emptySet())
    val busyChats: StateFlow<Set<String>> = _busyChats.asStateFlow()

    /** Bot id → why the person has its screen (null reason: they took it themselves). */
    private val _takeovers = MutableStateFlow<Map<String, String?>>(emptyMap())
    val takeovers: StateFlow<Map<String, String?>> = _takeovers.asStateFlow()

    /** Bots whose request for the person is about the cloud browser rather than the computer. */
    private val _browserAsks = MutableStateFlow<Set<String>>(emptySet())
    val browserAsks: StateFlow<Set<String>> = _browserAsks.asStateFlow()

    /** The bot chat on screen, so its replies don't raise notifications or unread dots. */
    @Volatile var visibleChatId: String? = null

    init {
        scope.launch { repository.messages.stopOrphans() }
    }

    fun isBusy(chatId: String) = jobs[chatId]?.isActive == true

    /** Posts the person's [text] in [chatId] and has the chat's bot(s) answer. Returns false if ignored. */
    fun send(chatId: String, text: String): Boolean {
        if (text.isBlank() || isBusy(chatId)) return false
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val chat = repository.chats.get(chatId) ?: return@launch
                repository.messages.upsert(BotMessage(UUID.randomUUID().toString(), chatId, "user", text = text.trim()))
                repository.chats.touch(chatId, "You: ${text.trim().take(80)}", unread = false)
                respond(chat, text)
            } finally {
                browsers.closeLater(chatId)
            }
        }
        if (jobs.putIfAbsent(chatId, job) != null) {
            job.cancel()
            return false
        }
        browsers.keepOpen(chatId)
        _busyChats.update { it + chatId }
        job.invokeOnCompletion {
            if (jobs.remove(chatId, job)) _busyChats.update { it - chatId }
        }
        job.start()
        return true
    }

    /** Stops the chat's run and waits until its last write (the "Stopped" reply) has landed. */
    suspend fun stopAndJoin(chatId: String) {
        jobs[chatId]?.cancelAndJoin()
        browsers.close(chatId)
    }

    /** Stops every active run involving [botId] and waits for them to finish before deleting the bot. */
    suspend fun stopBotAndJoin(botId: String) {
        val chatIds = buildSet {
            repository.chats.all().filter { botId in it.botIds }.forEach { add(it.id) }
            _working.value[botId]?.let { add(it) }
        }
        chatIds.forEach { stopAndJoin(it) }
    }

    /** Stops the chat's bots and closes its browser right away (it bills by the minute). */
    fun stop(chatId: String) {
        jobs[chatId]?.cancel()
        scope.launch { browsers.close(chatId) }
    }

    /**
     * Closes [chatId]'s browser. If a bot in this chat is waiting on a browser handover, ends the
     * handover after closing so the bot sees the page was closed; otherwise stops any active run
     * in this chat first so unfinished browser calls cannot restore or reopen the session.
     */
    suspend fun closeBrowser(chatId: String) {
        val waitingBots = _working.value.filter { (botId, cid) -> cid == chatId && botId in _browserAsks.value }.keys
        if (waitingBots.isNotEmpty()) {
            browsers.close(chatId)
            waitingBots.forEach { handBack(it) }
        } else {
            stopAndJoin(chatId)
        }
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
        _browserAsks.update { it - botId }
        handBacks.remove(botId)?.complete(Unit)
    }

    /**
     * Has the chat's bots answer [text]: whoever [planResponders] picks, then anyone they hand
     * work to, one at a time so each sees what the last one said — capped at [MAX_TURNS] replies
     * per message so two bots can't keep handing work back and forth forever.
     */
    private suspend fun respond(chat: BotChat, text: String) {
        val members = chat.botIds.mapNotNull { repository.bots.get(it) }
        if (members.isEmpty()) return
        val queue = ArrayDeque(planResponders(members, text))
        queues[chat.id] = queue
        try {
            var turns = 0
            while (turns < MAX_TURNS) {
                val bot = synchronized(queue) { queue.removeFirstOrNull() } ?: break
                runBot(bot, chat, members)
                turns++
            }
            if (synchronized(queue) { queue.isNotEmpty() }) {
                note(chat.id, null, "The bots took $MAX_TURNS turns, so they've paused. Reply to keep them going.")
            }
        } finally {
            queues.remove(chat.id, queue)
        }
    }

    private suspend fun note(chatId: String, botId: String?, text: String) {
        repository.messages.upsert(BotMessage(UUID.randomUUID().toString(), chatId, "event", botId = botId, text = text))
    }

    private val botLocks = ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    /**
     * One bot does one thing at a time: a bot in several chats finishes one reply before starting
     * the next, so two runs never share its screen, working state or take-over.
     */
    private suspend fun runBot(bot: Bot, chat: BotChat, members: List<Bot>) =
        botLocks.getOrPut(bot.id) { kotlinx.coroutines.sync.Mutex() }.withLock {
            // Reload after waiting for the lock so edits made while queued take effect on this reply.
            val fresh = repository.bots.get(bot.id) ?: return@withLock
            runBotLocked(fresh, chat, members.map { if (it.id == fresh.id) fresh else it })
        }

    private suspend fun runBotLocked(bot: Bot, chat: BotChat, members: List<Bot>) {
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
            val access = runner.webAccess(bot.modelId)
            val tools = BotToolset(
                computer = usesComputer,
                webSearch = bot.useWeb && access is ScheduleWebAccess.Client,
                readPage = bot.useWeb,
                browser = bot.useBrowser,
                teammates = if (chat.isGroup) members.filter { it.id != bot.id }.map { it.name } else emptyList(),
            )
            val system = BotPrompts.system(bot, tools, groupTitle = chat.title.takeIf { chat.isGroup })
            val history = history(bot, members, repository.messages.list(chat.id).filter { it.id != messageId })
            val host = object : BotRunHost {
                override fun complete(history: List<ChatMessage>): Flow<String> =
                    runner.stream(bot.modelId, history, system, serverWebSearch = bot.useWeb && access is ScheduleWebAccess.Server)

                override suspend fun computer(): ComputerSession {
                    if (!usesComputer) error("This bot has no computer.")
                    return computer.session()
                }

                override suspend fun webSearch(query: String): String {
                    val provider = (access as? ScheduleWebAccess.Client)?.provider ?: return "Web search isn't set up."
                    val results = runner.search(provider, query).take(6)
                    if (results.isEmpty()) return "No results."
                    return results.joinToString("\n\n") { "${it.title}\n${it.url}\n${it.snippet.orEmpty().take(400)}" }
                }

                override suspend fun readPage(url: String): WebPage = web.read(url)

                override fun browser(): BotBrowser = browsers.forChat(chat.id)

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

                override suspend fun awaitHuman(reason: String?, onBrowser: Boolean) {
                    if (reason == null && !_takeovers.value.containsKey(bot.id)) return
                    val waiter = handBacks.getOrPut(bot.id) { CompletableDeferred() }
                    if (reason != null) {
                        _takeovers.update { it + (bot.id to reason) }
                        if (onBrowser) _browserAsks.update { it + bot.id }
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
                _browserAsks.update { it - bot.id }
                handBacks.remove(bot.id)?.cancel()
                if (counted) computer.runFinished()
                if (keptAlive) withContext(Dispatchers.Main) { runCatching { KeepAliveService.release(appContext) } }
            }
        }
    }

    /** [from] asks a teammate for help: the teammate answers in the group once [from] finishes. */
    private suspend fun handOffTo(chat: BotChat, from: Bot, members: List<Bot>, name: String, message: String): String {
        val teammates = members.filter { it.id != from.id }
        val target = teammates.firstOrNull { it.name.equals(name.trim().removePrefix("@"), ignoreCase = true) }
            ?: return "There is no teammate called $name here. Your teammates: ${teammates.joinToString { it.name }}."
        val queue = queues[chat.id] ?: return "Hand-offs only work while answering a message."
        synchronized(queue) { if (queue.none { it.id == target.id }) queue.addLast(target) }
        note(chat.id, from.id, "${from.name} asked ${target.name}: ${message.trim()}")
        return "Sent. ${target.name} answers in the group after you; finish your reply with a short note and don't wait for them."
    }

    private fun isVisible(chatId: String) = visibleChatId == chatId && BotNotifications.appInForeground(appContext)

    private fun pruneShots(dir: File?) {
        val shots = dir?.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        shots.drop(KEEP_SHOTS).forEach { it.delete() }
    }

    companion object {
        private const val MAX_MEMORY_LINES = 60
        private const val KEEP_SHOTS = 40
        /** Bot replies per message of the person's, hand-offs included. */
        const val MAX_TURNS = 6

        private val EVERYONE = Regex("(?i)(^|\\s)@(everyone|all|here)\\b")

        /**
         * Who answers [text]: everyone for `@everyone`, the bots it @mentions (in the order they're
         * mentioned), or else the group's first bot — its lead, who can hand work to the others.
         */
        internal fun planResponders(members: List<Bot>, text: String): List<Bot> {
            if (members.size <= 1) return members
            val lower = text.lowercase()
            val isBroadcast = EVERYONE.findAll(lower).any { match ->
                val atPos = lower.indexOf('@', match.range.first)
                members.none { matchesMentionAt(lower, atPos, it.name.lowercase()) }
            }
            if (isBroadcast) return members
            // At each @ occurrence the longest name wins, so "@Scout Pro" doesn't also start Scout,
            // while a later "@Scout" still matches Scout.
            val mentioned = buildList {
                var idx = lower.indexOf('@')
                while (idx >= 0) {
                    members
                        .filter { matchesMentionAt(lower, idx, it.name.lowercase()) }
                        .maxByOrNull { it.name.length }
                        ?.let { add(it) }
                    idx = lower.indexOf('@', idx + 1)
                }
            }.distinctBy { it.id }
            return mentioned.ifEmpty { members.take(1) }
        }

        private fun matchesMentionAt(text: String, atIndex: Int, name: String): Boolean {
            if (name.isBlank() || atIndex < 0 || atIndex >= text.length || text[atIndex] != '@') return false
            if (atIndex > 0 && text[atIndex - 1].isLetterOrDigit()) return false
            val end = atIndex + 1 + name.length
            return text.regionMatches(atIndex + 1, name, 0, name.length) &&
                (end >= text.length || !text[end].isLetterOrDigit())
        }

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
                if (content.isEmpty()) return@forEach
                // Hand-off notes tell the next bot what it was asked; system notes don't matter.
                if (m.role == "event" && m.botId == null) return@forEach
                val (role, text) = when {
                    m.role == "event" -> "user" to "(note) $content"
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
