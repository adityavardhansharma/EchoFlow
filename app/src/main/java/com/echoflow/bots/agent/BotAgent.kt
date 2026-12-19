package com.echoflow.bots.agent

import com.echoflow.bots.BotApprovalRequest
import com.echoflow.bots.BotStep
import com.echoflow.bots.computer.ComputerSession
import com.echoflow.bots.computer.EchodClient
import com.echoflow.bots.web.BotBrowser
import com.echoflow.bots.web.BrowserCommands
import com.echoflow.bots.web.BrowserSteps
import com.echoflow.bots.web.FirecrawlBrowser
import com.echoflow.bots.web.PageText
import com.echoflow.bots.web.WebPage
import com.echoflow.data.ChatMessage
import com.echoflow.data.ScheduleModelRunner
import com.echoflow.data.ScheduleToolProtocol
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

/** What a person decided about an action a bot asked to take. */
enum class ApprovalDecision { Allow, AllowForTask, Deny }

/**
 * Everything a run needs from the outside world: the model, the computer, and the person.
 * [BotRuntime] supplies the real implementations; tests can supply fakes.
 */
interface BotRunHost {
    fun complete(history: List<ChatMessage>): Flow<String>
    suspend fun computer(): ComputerSession
    suspend fun webSearch(query: String): String
    /** Reads a web page as text, without a browser. */
    suspend fun readPage(url: String): WebPage
    /** This conversation's cloud browser (Firecrawl), opened on first use. */
    fun browser(): BotBrowser
    suspend fun remember(fact: String)
    suspend fun handOff(botName: String, message: String): String
    /** Suspends until the person allows or denies [request]. */
    suspend fun approve(request: BotApprovalRequest): ApprovalDecision
    /** Suspends while the person has the screen: until they hand it back after [reason], or after their own take-over. */
    suspend fun awaitHuman(reason: String?, onBrowser: Boolean = false)
    fun onText(text: String)
    fun onSteps(steps: List<BotStep>)
    fun onScreenshot(file: File)
    fun screenshotFile(): File
}

/**
 * One bot answering one message: stream a reply, run the tool calls in it, hand back results
 * (with a screenshot when the computer was used), repeat until the bot answers in prose.
 *
 * Only the latest screenshot is ever sent to the model — older ones are replaced by a note —
 * so a 30-step browsing task costs about the same per step as the first.
 */
class BotAgent(
    private val host: BotRunHost,
    private val tools: BotToolset,
    private val approval: String,
    private val display: Int,
    private val maxRounds: Int = 40,
) {
    data class Outcome(val text: String, val steps: List<BotStep>)

    private val steps = mutableListOf<BotStep>()
    private var allowAll = false
    /** Pages read this run, so reading part 2 (or a find) doesn't fetch and bill the page again. */
    private val pages = mutableMapOf<String, WebPage>()
    /** Names of the elements in the browser's last element list, so steps read “Clicked “Sign In””. */
    private var elementNames: Map<String, String> = emptyMap()
    /** Where the bot last worked ("computer" or "browser"), so ask_human hands over the right one. */
    private var lastSurface = ""

    suspend fun run(history: List<ChatMessage>): Outcome {
        val working = history.toMutableList()
        val shown = mutableListOf<String>()
        for (round in 0 until maxRounds) {
            val raw = StringBuilder()
            host.complete(working).collect { delta ->
                raw.append(delta)
                host.onText(join(shown, ScheduleToolProtocol.visible(raw.toString(), streaming = true)))
            }
            val text = raw.toString()
            ScheduleToolProtocol.visible(text).takeIf { it.isNotBlank() }?.let(shown::add)
            val allCalls = ScheduleToolProtocol.calls(text)
            val calls = allCalls.take(MAX_CALLS_PER_ROUND)
            if (calls.isEmpty()) break
            if (round == maxRounds - 1) {
                shown += "I hit my step limit before finishing. Tell me to continue and I'll pick up from here."
                break
            }
            val results = mutableListOf<String>()
            var screenshot: File? = null
            for (call in calls) {
                val result = execute(call)
                results += ScheduleToolProtocol.result(call.name, result.text)
                result.screenshot?.let { screenshot = it }
            }
            // Tell the model about calls past the limit, so it doesn't wait for results that never come.
            allCalls.drop(MAX_CALLS_PER_ROUND).forEach { skipped ->
                results += ScheduleToolProtocol.result(skipped.name,
                    "Not run: at most $MAX_CALLS_PER_ROUND tool calls run per turn. Call it again next turn if you still need it.")
            }
            // Older screenshots leave the context; the newest rides on this results turn.
            for (i in working.indices) {
                if (working[i].localAttachmentUri != null) {
                    working[i] = working[i].copy(localAttachmentUri = null, localAttachmentMimeType = null,
                        content = working[i].content + "\n[earlier screenshot omitted]")
                }
            }
            working += ScheduleModelRunner.message("assistant", text)
            working += ScheduleModelRunner.message("user", ScheduleToolProtocol.resultsTurn(results)).let { turn ->
                screenshot?.let { turn.copy(localAttachmentUri = it.absolutePath, localAttachmentMimeType = "image/jpeg", localAttachmentName = "screen.jpg") } ?: turn
            }
        }
        val reply = join(shown, "").ifBlank { "Done." }
        host.onText(reply)
        return Outcome(reply, steps.toList())
    }

    private data class Result(val text: String, val screenshot: File? = null)

    private suspend fun execute(call: ScheduleToolProtocol.Call): Result {
        val args = call.arguments
        if (args.has("__invalid")) return fail(call.name, "Unreadable arguments", "Arguments must be one JSON object.")
        return try {
            when (call.name) {
                "computer", "screenshot" -> if (!tools.computer) unavailable(call.name) else computer(call.name, args)
                "shell" -> if (!tools.computer) unavailable(call.name) else shell(args)
                "web_search" -> if (!tools.webSearch) unavailable(call.name) else {
                    val query = args.optString("query").trim()
                    record("web_search", "Searched “${query.take(60)}”")
                    Result(host.webSearch(query))
                }
                "read_page" -> if (!tools.readPage) unavailable(call.name) else readPage(args)
                "browser" -> if (!tools.browser) unavailable(call.name) else browser(args)
                "remember" -> {
                    val fact = args.optString("fact").trim()
                    if (fact.isBlank()) return fail("remember", "Nothing to remember", "fact is required")
                    host.remember(fact)
                    record("remember", "Remembered: ${fact.take(80)}")
                    Result("Saved.")
                }
                "ask_human" -> askHuman(args)
                "message_bot" -> if (tools.teammates.isEmpty()) unavailable(call.name) else {
                    val name = args.optString("bot").trim()
                    val message = args.optString("message").trim()
                    record("message_bot", "Asked $name: ${message.take(70)}")
                    Result(host.handOff(name, message))
                }
                else -> fail(call.name, "Unknown tool ${call.name}", "There is no tool called ${call.name}.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(call.name, "${call.name} failed", e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun computer(name: String, args: JSONObject): Result {
        // screenshot only looks; actions go through computer, which is the call that asks first.
        val actions = if (name == "screenshot") emptyList()
            else args.optJSONArray("actions")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        if (actions.isNotEmpty()) {
            val summary = actions.joinToString(" · ") { describe(it) }.take(160)
            gate("computer", summary, args, risky = args.optBoolean("risky") || actions.any { looksRisky(it) })?.let { return it }
        }
        if (steps.none { it.tool == "computer" || it.tool == "screenshot" }) record("wake", "Opened its screen")
        host.awaitHuman(null) // waits only if the person is holding the screen right now
        lastSurface = "computer"
        val session = host.computer()
        val typing = actions.any { it.optString("action") in setOf("type", "open_url") }
        val screen = session.desktop.step(display, actions, settleSeconds = if (typing) 1.5 else 0.8)
        val label = if (actions.isEmpty()) "Looked at the screen" else actions.joinToString(" · ") { describe(it) }.take(160)
        record(if (actions.isEmpty()) "screenshot" else "computer", label, ok = screen.errors.isEmpty(), detail = screen.errors.joinToString("\n"))
        val note = buildString {
            append("Window: ").append(screen.window.ifBlank { "(none)" })
            append(". Cursor at (").append(screen.cursorX).append(", ").append(screen.cursorY).append(").")
            if (screen.errors.isNotEmpty()) append(" Errors: ").append(screen.errors.joinToString("; "))
            if (screen.jpeg == null) append(" No screenshot was captured.")
        }
        return Result(note, saveShot(screen))
    }

    private suspend fun askHuman(args: JSONObject): Result {
        val reason = args.optString("reason").ifBlank { "Needs you for a moment" }
        val requested = args.optString("surface").trim().lowercase()
        val onBrowser = tools.browser && host.browser().isOpen && when (requested) {
            "browser" -> true
            "computer" -> false
            else -> !tools.computer || lastSurface != "computer"
        }
        if (onBrowser) {
            record("ask_human", reason)
            host.awaitHuman(reason, onBrowser = true)
            if (!host.browser().isOpen) return Result("The person closed the browser without handing it back.")
            val look = host.browser().look()
            val where = if (look.url.isBlank()) "" else " Now on: ${look.title.ifBlank { "(untitled)" }} — ${look.url}"
            return Result("The person used the browser and handed it back.$where", look.jpeg?.let { saveJpeg(it) })
        }
        if (!tools.computer) return fail("ask_human", "Nothing to hand over", "Open the page in the browser first, then ask the person to take over.")
        record("ask_human", reason)
        // Wake the computer first: the person can't take over a paused screen.
        host.computer()
        host.awaitHuman(reason)
        val screen = host.computer().desktop.look(display)
        return Result("The person took over and handed the screen back. Here is the screen now. Window: ${screen.window}", saveShot(screen))
    }

    private suspend fun readPage(args: JSONObject): Result {
        val url = args.optString("url").trim()
        if (!PageText.isWebUrl(url)) return fail("read_page", "Can't read “${url.take(40)}”", "url must be a full http:// or https:// address.")
        val part = args.optInt("part", 1)
        val find = args.optString("find").trim().ifEmpty { null }
        val page = pages[url] ?: host.readPage(url).also { pages[url] = it }
        val site = PageText.site(page.url)
        record("read_page", when {
            find != null -> "Looked for “${find.take(40)}” on $site"
            part > 1 -> "Read more of $site (part $part)"
            else -> "Read $site" + page.title.takeIf { it.isNotBlank() }?.let { " — ${it.take(60)}" }.orEmpty()
        }, ok = page.status < 400)
        return Result(PageText.render(page, part, find))
    }

    private suspend fun browser(args: JSONObject): Result {
        val url = args.optString("url").trim().ifEmpty { null }
        val task = args.optString("task").trim().ifEmpty { null }
        val raw = args.optJSONArray("commands")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty()
        if (url != null && !PageText.isWebUrl(url)) return fail("browser", "Can't open “${url.take(40)}”", "url must be a full http:// or https:// address.")
        if (task != null && raw.isNotEmpty()) return fail("browser", "Mixed a task and commands", "Send either a task or commands in one call, not both.")
        if (raw.size > MAX_BROWSER_COMMANDS) return fail("browser", "Too many steps at once", "At most $MAX_BROWSER_COMMANDS commands per call; look at the result, then continue.")
        val commands = raw.map { command ->
            BrowserCommands.prepare(command).getOrElse { return fail("browser", "Couldn't run “${command.take(40)}”", it.message ?: "Invalid command.") }
        }
        val browser = host.browser()
        if (!browser.isOpen && url == null) return fail("browser", "No page open", "Give a url to open the browser first.")

        val risky = args.optBoolean("risky") || task?.let { RISKY_TEXT.containsMatchIn(it) } == true ||
            raw.any { BrowserCommands.isRisky(it, elementNames, RISKY_TEXT) }
        if (task != null || commands.isNotEmpty()) {
            val summary = task?.let { "In the browser: $it" } ?: raw.joinToString(" · ") { BrowserSteps.describe(it, elementNames) }
            gate("browser", summary.take(160), args, risky)?.let { return it }
        }

        lastSurface = "browser"
        host.awaitHuman(null) // waits only while the person is using the browser
        if (url != null) {
            browser.open(url)
            record("browser", "Opened ${PageText.site(url)}")
        }
        host.awaitHuman(null)
        val text = StringBuilder()
        when {
            task != null -> {
                // A task that wasn't approved as risky stays read-only, whatever the page invites.
                val prompt = if (risky) task else task + READ_ONLY
                val out = browser.task(prompt)
                record("browser", "Asked the browser: ${task.take(90)}", ok = out.ok)
                text.append("The browser's answer:\n").append(out.text.take(4_000))
            }
            else -> {
                val out = browser.commands(commands, withElements = true)
                val (log, elements) = out.text.split(FirecrawlBrowser.ELEMENTS, limit = 2).let { it[0].trim() to it.getOrNull(1)?.trim().orEmpty() }
                if (raw.isNotEmpty()) {
                    record("browser", raw.joinToString(" · ") { BrowserSteps.describe(it, elementNames) }.take(160), ok = out.ok, detail = if (out.ok) "" else log.takeLast(600))
                    text.append("Ran:\n").append(log.takeLast(2_000)).append("\n\n")
                }
                elementNames = BrowserSteps.elements(elements)
                text.append("Interactive elements (use the @ref in commands):\n").append(elements.take(6_000).ifBlank { "(none found)" })
            }
        }
        host.awaitHuman(null)
        val look = browser.look()
        if (look.url.isNotBlank()) text.append("\n\nNow on: ").append(look.title.ifBlank { "(untitled)" }).append(" — ").append(look.url)
        return Result(text.toString(), look.jpeg?.let { saveJpeg(it) })
    }

    private suspend fun shell(args: JSONObject): Result {
        val command = args.optString("command").trim()
        if (command.isBlank()) return fail("shell", "Empty command", "command is required")
        gate("shell", "Run: ${command.take(140)}", args, risky = args.optBoolean("risky") || isRiskyShell(command))?.let { return it }
        host.awaitHuman(null) // waits only if the person is holding the screen right now
        val timeout = (args.optLong("timeout", 120).coerceIn(5, 900)) * 1000
        val result = host.computer().shell.run(command, timeoutMs = timeout, cwd = ComputerSession.WORKSPACE)
        record("shell", "$ ${command.lineSequence().first().take(100)}", ok = result.ok, detail = result.forModel(1_500))
        return Result(result.forModel())
    }

    /** Asks the person when the bot's permission level calls for it; returns a refusal result on deny. */
    private suspend fun gate(tool: String, summary: String, args: JSONObject, risky: Boolean): Result? {
        val needs = when (approval) {
            "Always" -> true
            "Never" -> false
            else -> risky
        }
        if (!needs || allowAll) return null
        record("approval", "Asked to: ${summary.take(100)}")
        return when (host.approve(BotApprovalRequest(tool, summary, args.toString()))) {
            ApprovalDecision.Allow -> null
            ApprovalDecision.AllowForTask -> { allowAll = true; null }
            ApprovalDecision.Deny -> fail(tool, "Declined: ${summary.take(80)}",
                "The person declined this action. Don't retry it; continue another way or explain what you need.")
        }
    }

    private fun saveShot(screen: EchodClient.Screen): File? = screen.jpeg?.let { saveJpeg(it) }

    private fun saveJpeg(bytes: ByteArray): File {
        val file = host.screenshotFile()
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        host.onScreenshot(file)
        return file
    }

    private fun record(tool: String, summary: String, ok: Boolean = true, detail: String = "") {
        steps += BotStep(tool, summary, ok, detail)
        host.onSteps(steps.toList())
    }

    private fun fail(tool: String, summary: String, message: String): Result {
        record(tool, summary, ok = false, detail = message)
        return Result("Error: $message")
    }

    private fun unavailable(tool: String) = fail(tool, "$tool isn't available", "The $tool tool isn't available in this conversation.")

    private fun join(done: List<String>, current: String) = (done + current).filter { it.isNotBlank() }.joinToString("\n\n")

    companion object {
        const val MAX_CALLS_PER_ROUND = 4
        const val MAX_BROWSER_COMMANDS = 8
        private const val READ_ONLY = "\n\nOnly look around and report back. Don't buy, pay, submit forms, send messages, post, or sign in."
        /**
         * Shell commands that only read: one command from this list, with no chaining, redirection,
         * substitution or write/command-running flags. Under the default "ask when risky" permission
         * everything else asks first — the model's own `risky` flag can add caution, never remove it.
         */
        private val SHELL_META = Regex("""[;&|`$<>\n\\]""")
        private val PURE_READ_SHELL = Regex(
            """^\s*(ls|ll|cat|head|tail|pwd|echo|printf|grep|egrep|wc|cut|tr|diff|file|stat|du|df|free|uptime|uname|whoami|id|which|ps|printenv|realpath|basename|dirname|jq|nproc|lscpu|pip3?\s+(list|show|freeze))\b.*$""",
        )
        private val VERSION_SHELL = Regex("""^\s*(python3?|node)\s+--version\s*$""")
        private val BARE_ENV = Regex("""^\s*env\s*$""")
        private val READ_ONLY_GIT_BRANCH = Regex("""^\s*git\s+branch(\s+(-a|--all|-r|--remotes|-v|-vv|--verbose|--list|--show-current))*\s*$""")
        private val READ_ONLY_GIT_REMOTE = Regex("""^\s*git\s+remote(\s+(-v|--verbose))?\s*$""")
        private val READ_ONLY_GIT = Regex("""^\s*git\s+(status|log|diff|show)\b.*$""")
        private val SAFE_WITH_FLAG_CHECK = Regex("""^\s*(find|sort|rg|tree|date)\b.*$""")
        private val FIND_UNSAFE = Regex("""\s-(exec|execdir|ok|okdir|delete|fprint\w*|fls)\b""")
        private val WRITE_O_FLAG = Regex("""\s(-[A-Za-z]*o|--output(=|\b)|--compress-program(=|\b))""")
        private val GIT_OUTPUT_FLAG = Regex("""\s--output(=|\b)""")
        private val RG_UNSAFE = Regex("""\s--pre(=|\b)""")
        private val DATE_SET_FLAG = Regex("""\s(-[A-Za-z]*s|--set(=|\b))""")

        fun isRiskyShell(command: String): Boolean {
            val trimmed = command.trim()
            if (trimmed.isEmpty() || SHELL_META.containsMatchIn(trimmed)) return true
            if (PURE_READ_SHELL.matches(trimmed) || VERSION_SHELL.matches(trimmed) || BARE_ENV.matches(trimmed)) return false
            if (READ_ONLY_GIT_BRANCH.matches(trimmed) || READ_ONLY_GIT_REMOTE.matches(trimmed)) return false
            if (READ_ONLY_GIT.matches(trimmed)) return GIT_OUTPUT_FLAG.containsMatchIn(trimmed)
            val m = SAFE_WITH_FLAG_CHECK.matchEntire(trimmed) ?: return true
            return when (m.groupValues[1]) {
                "find" -> FIND_UNSAFE.containsMatchIn(trimmed)
                "sort", "tree" -> WRITE_O_FLAG.containsMatchIn(trimmed)
                "rg" -> RG_UNSAFE.containsMatchIn(trimmed)
                "date" -> DATE_SET_FLAG.containsMatchIn(trimmed)
                else -> true
            }
        }

        private val RISKY_TEXT = Regex("""\b(buy|pay|purchase|checkout|place order|send|post|publish|delete|transfer)\b""", RegexOption.IGNORE_CASE)

        private fun looksRisky(action: JSONObject): Boolean =
            action.optString("action") == "type" && RISKY_TEXT.containsMatchIn(action.optString("text"))

        fun describe(action: JSONObject): String = when (action.optString("action")) {
            "open_url" -> "Opened ${action.optString("url").removePrefix("https://").removePrefix("http://").take(60)}"
            "click" -> "Clicked (${action.optInt("x")}, ${action.optInt("y")})"
            "double_click" -> "Double-clicked (${action.optInt("x")}, ${action.optInt("y")})"
            "right_click" -> "Right-clicked (${action.optInt("x")}, ${action.optInt("y")})"
            "move" -> "Moved to (${action.optInt("x")}, ${action.optInt("y")})"
            "type" -> "Typed “${action.optString("text").trim().take(40)}”"
            "key" -> "Pressed ${action.optString("keys")}"
            "scroll" -> if (action.optInt("dy", 5) >= 0) "Scrolled down" else "Scrolled up"
            "drag" -> "Dragged"
            "wait" -> "Waited"
            else -> action.optString("action")
        }
    }
}
