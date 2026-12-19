package com.echoflow.bots.web

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The browser one conversation is using, as a bot drives it. */
interface BotBrowser {
    val isOpen: Boolean
    suspend fun open(url: String)
    suspend fun task(prompt: String): FirecrawlBrowser.Output
    suspend fun commands(commands: List<String>, withElements: Boolean): FirecrawlBrowser.Output
    suspend fun look(): FirecrawlBrowser.Look
}

/**
 * One cloud browser per conversation, shared by the bots in it (so a teammate a task is handed to
 * continues on the same page). It stays open for [LINGER_MS] after a reply, so "now try size 11"
 * picks up where the bot left off, then closes — browsers bill by the minute. [live] feeds the
 * chat's "browser open" chip and live view.
 */
class BotBrowsers(private val browser: FirecrawlBrowser, private val scope: CoroutineScope) {
    data class Live(val chatId: String, val session: FirecrawlBrowser.Session, val url: String = "", val title: String = "")

    private val _live = MutableStateFlow<Map<String, Live>>(emptyMap())
    val live: StateFlow<Map<String, Live>> = _live.asStateFlow()
    /** Chat ids currently executing a browser call (open, task, commands, look). */
    private val _inFlight = MutableStateFlow<Set<String>>(emptySet())
    val inFlight: StateFlow<Set<String>> = _inFlight.asStateFlow()
    private val closers = ConcurrentHashMap<String, Job>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val generations = ConcurrentHashMap<String, AtomicLong>()
    private val viewers = ConcurrentHashMap<String, AtomicInteger>()

    private fun gen(chatId: String): Long = generations.getOrPut(chatId) { AtomicLong() }.get()

    private suspend inline fun <T> trackFlight(chatId: String, block: () -> T): T {
        _inFlight.update { it + chatId }
        return try {
            block()
        } finally {
            _inFlight.update { it - chatId }
        }
    }

    /** The browser for [chatId]; it opens on the bot's first `open`. Cancels a pending close. */
    fun forChat(chatId: String): BotBrowser {
        closers.remove(chatId)?.cancel()
        val lock = locks.getOrPut(chatId) { Mutex() }
        return object : BotBrowser {
            private var lastUrl: String = _live.value[chatId]?.url.orEmpty()
            override val isOpen get() = _live.value.containsKey(chatId)

            override suspend fun open(url: String) = lock.withLock {
                trackFlight(chatId) {
                    val startGen = gen(chatId)
                    val current = _live.value[chatId]
                    if (current == null) {
                        set(chatId, browser.open(url), startGen, url)
                    } else {
                        val out = again(url, startGen) { browser.commands(it, listOf(BrowserCommands.prepare("open $url").getOrThrow()), withElements = false) }
                        set(chatId, out.session, startGen, url)
                    }
                    lastUrl = url
                }
            }

            override suspend fun task(prompt: String) = lock.withLock {
                trackFlight(chatId) {
                    val startGen = gen(chatId)
                    again(lastUrl, startGen) { browser.task(it, prompt) }.also { set(chatId, it.session, startGen) }
                }
            }

            override suspend fun commands(commands: List<String>, withElements: Boolean) = lock.withLock {
                trackFlight(chatId) {
                    val startGen = gen(chatId)
                    again(lastUrl, startGen) { browser.commands(it, commands, withElements) }.also { set(chatId, it.session, startGen) }
                }
            }

            override suspend fun look() = lock.withLock {
                trackFlight(chatId) {
                    val startGen = gen(chatId)
                    val session = _live.value[chatId]?.session ?: return@trackFlight FirecrawlBrowser.Look("", "", null)
                    val look = try { browser.look(session) } catch (_: FirecrawlBrowser.SessionGone) { forget(chatId); return@trackFlight FirecrawlBrowser.Look("", "", null) }
                    if (look.url.isNotBlank()) { lastUrl = look.url; set(chatId, session, startGen, look.url, look.title) }
                    look
                }
            }

            /** Runs [block]; if the browser closed meanwhile (idle timeout), reopens [url] once and retries. */
            private suspend fun <T> again(url: String, startGen: Long, block: suspend (FirecrawlBrowser.Session) -> T): T {
                val session = _live.value[chatId]?.session ?: throw IllegalStateException("No page is open. Give a url first.")
                return try {
                    block(session)
                } catch (_: FirecrawlBrowser.SessionGone) {
                    forget(chatId)
                    if (gen(chatId) != startGen) throw IllegalStateException("The browser was closed.")
                    if (url.isBlank()) throw IllegalStateException("The browser closed. Give a url to open it again.")
                    val fresh = browser.open(url)
                    if (gen(chatId) != startGen) {
                        withContext(NonCancellable) { runCatching { browser.close(fresh) } }
                        throw IllegalStateException("The browser was closed.")
                    }
                    set(chatId, fresh, startGen, url)
                    block(fresh)
                }
            }
        }
    }

    /** Cancels any pending idle close for [chatId] (e.g. when a follow-up message is accepted). */
    fun keepOpen(chatId: String) {
        closers.remove(chatId)?.cancel()
    }

    /** Holds [chatId]'s browser open while the person has the live view open. */
    fun holdOpen(chatId: String) {
        viewers.getOrPut(chatId) { AtomicInteger() }.incrementAndGet()
        keepOpen(chatId)
    }

    /** Releases a live view hold; restarts the idle close timer when no viewer or run remains. */
    fun releaseOpen(chatId: String, scheduleClose: Boolean) {
        val count = viewers[chatId]?.decrementAndGet() ?: 0
        if (count <= 0) {
            viewers.remove(chatId)
            if (scheduleClose) closeLater(chatId)
        }
    }

    /** After a reply: close the chat's browser unless a bot picks it up again soon. */
    fun closeLater(chatId: String, delayMs: Long = LINGER_MS) {
        if ((viewers[chatId]?.get() ?: 0) > 0) return
        val sessionId = _live.value[chatId]?.session?.id ?: return
        closers.put(chatId, scope.launch {
            delay(delayMs)
            close(chatId, onlySessionId = sessionId)
        })?.cancel()
    }

    /** Closes the chat's browser now (stop, delete chat, or the person closes it). */
    suspend fun close(chatId: String, onlySessionId: String? = null) {
        if (onlySessionId == null) {
            closers.remove(chatId)?.cancel()
            generations.getOrPut(chatId) { AtomicLong() }.incrementAndGet()
        }
        val lock = locks.getOrPut(chatId) { Mutex() }
        lock.withLock {
            val live = _live.value[chatId] ?: return@withLock
            if (onlySessionId != null && live.session.id != onlySessionId) return@withLock
            forget(chatId)
            withContext(NonCancellable) {
                try { browser.close(live.session) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
        }
    }

    private fun set(chatId: String, session: FirecrawlBrowser.Session, expectedGen: Long, url: String? = null, title: String? = null) {
        if (gen(chatId) != expectedGen) return
        _live.update { all ->
            val old = all[chatId]
            all + (chatId to Live(chatId, session, url ?: old?.url.orEmpty(), title ?: old?.title.orEmpty()))
        }
    }

    private fun forget(chatId: String) = _live.update { it - chatId }

    companion object {
        /** How long a browser waits for a follow-up after a reply before it closes. */
        const val LINGER_MS = 3 * 60_000L
    }
}
