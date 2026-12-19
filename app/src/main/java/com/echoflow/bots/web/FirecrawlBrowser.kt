package com.echoflow.bots.web

import android.util.Base64
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * A real Chrome in Firecrawl's cloud, for web tasks that need clicking but not a whole computer.
 * A session starts by loading a page (`/v2/scrape`) and is then driven through that scrape's
 * `/interact` endpoint, which keeps the same browser between calls:
 *  - [task]: a plain-English job that Firecrawl's own browser model carries out (fast, one call);
 *  - [commands]: exact `agent-browser` steps the bot chooses itself (click @e12, fill, press…);
 *  - [look]: the page's address, title and a screenshot, via Playwright.
 * Sessions bill per browser-minute, so [close] is called as soon as a chat is done with one.
 */
class FirecrawlBrowser(private val web: FirecrawlWeb) {
    data class Session(
        val id: String,
        val liveViewUrl: String? = null,
        val interactiveLiveViewUrl: String? = null,
        /** Where the page sits in the live view's video (which shows the whole remote window), if known. */
        val page: PageArea? = null,
    )

    /** A rectangle in the live view's video, in its pixels. */
    data class PageArea(val x: Int, val y: Int, val width: Int, val height: Int)

    data class Look(val url: String, val title: String, val jpeg: ByteArray?)

    data class Output(val text: String, val ok: Boolean, val session: Session)

    /**
     * Loads [url] in a new browser and sizes the page like a phone screen: sites show their mobile
     * layout, screenshots fit the chat, and the live view can zoom onto the page so it's readable
     * on the person's phone.
     */
    suspend fun open(url: String): Session {
        val scrape = web.post("/v2/scrape", JSONObject()
            .put("url", url)
            .put("formats", org.json.JSONArray().put("markdown"))
            .put("onlyMainContent", true)
            .put("blockAds", true)
            .put("timeout", 45_000), timeoutMs = 75_000)
        val id = scrape.optJSONObject("data")?.optJSONObject("metadata")?.optString("scrapeId")?.takeIf { it.isNotBlank() }
            ?: throw FirecrawlWeb.FirecrawlException(0, "Firecrawl didn't open a browser for that page.")
        val session = Session(id)
        return try {
            val sized = interact(session, JSONObject().put("code", SIZE).put("language", "node").put("timeout", 30), timeoutMs = 60_000)
            sized.session.copy(page = pageArea(sized.text))
        } catch (e: Throwable) {
            withContext(NonCancellable) { close(session) }
            throw e
        }
    }

    /** Has Firecrawl's browser model do [prompt] on the open page; returns its answer. */
    suspend fun task(session: Session, prompt: String): Output {
        val out = interact(session, JSONObject().put("prompt", prompt).put("timeout", 240), timeoutMs = 280_000)
        return out.copy(text = out.text.ifBlank { "The browser finished without an answer." })
    }

    /** Runs `agent-browser` [commands] in order (already validated and quoted by [BrowserCommands]). */
    suspend fun commands(session: Session, commands: List<String>, withElements: Boolean): Output {
        val script = buildString {
            append("set -o pipefail\n")
            append("_status=0\n")
            commands.forEach { cmd ->
                append("if [ \$_status -eq 0 ]; then\n")
                append("  echo '$ ").append(cmd.replace("'", "")).append("'\n")
                append("  agent-browser ").append(cmd).append(" 2>&1 | tail -n 20\n")
                append("  _status=\$?\n")
                append("fi\n")
            }
            if (withElements) {
                append("echo '$ELEMENTS'\n")
                append("agent-browser snapshot -i 2>&1 | head -n 160\n")
            }
            append("exit \$_status\n")
        }
        return interact(session, JSONObject().put("code", script).put("language", "bash").put("timeout", 120), timeoutMs = 160_000)
    }

    /** Where the browser is and what it shows. */
    suspend fun look(session: Session): Look {
        val out = interact(session, JSONObject().put("code", LOOK).put("language", "node").put("timeout", 30), timeoutMs = 60_000)
        val json = out.text.lineSequence().lastOrNull { it.trimStart().startsWith("{") }?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return Look("", "", null)
        val jpeg = json.optString("shot").takeIf { it.isNotBlank() }?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
        return Look(json.optString("url"), json.optString("title"), jpeg)
    }

    /** Ends the session (and its billing). Best effort: Firecrawl also closes idle sessions itself. */
    suspend fun close(session: Session) {
        runCatching { web.send("DELETE", "/v2/scrape/${session.id}/interact", null, timeoutMs = 20_000) }
    }

    private suspend fun interact(session: Session, body: JSONObject, timeoutMs: Long): Output {
        val json = try {
            web.post("/v2/scrape/${session.id}/interact", body, timeoutMs)
        } catch (e: FirecrawlWeb.FirecrawlException) {
            if (e.status == 404 || e.message.orEmpty().contains("destroyed", ignoreCase = true)) throw SessionGone()
            throw e
        }
        val text = json.optString("output").ifBlank {
            listOf(json.optString("stdout"), json.optString("stderr").takeIf { it.isNotBlank() }?.let { "[stderr] $it" })
                .filterNotNull().joinToString("\n").trim()
        }
        val updated = session.copy(
            liveViewUrl = json.optString("liveViewUrl").ifBlank { session.liveViewUrl.orEmpty() }.ifBlank { null },
            interactiveLiveViewUrl = json.optString("interactiveLiveViewUrl").ifBlank { session.interactiveLiveViewUrl.orEmpty() }.ifBlank { null },
        )
        return Output(text, json.optInt("exitCode", 0) == 0 && !json.optBoolean("killed"), updated)
    }

    /** The browser closed (idle timeout, or closed elsewhere): the caller opens a new one. */
    class SessionGone : java.io.IOException("The browser session ended.")

    companion object {
        const val WIDTH = 412
        const val HEIGHT = 732

        /**
         * The page's place in the window: the browser's own bars sit above it, so it starts that
         * far down (measured before the page is resized, while it still fills the window).
         */
        internal fun pageArea(output: String): PageArea? {
            fun number(key: String) = Regex("\"$key\"\\s*:\\s*(-?\\d+)").findAll(output).lastOrNull()?.groupValues?.get(1)?.toIntOrNull() ?: -1
            val top = number("top")
            val left = number("left")
            if (top !in 0..400 || left !in 0..100) return null
            return PageArea(left, top, WIDTH, HEIGHT)
        }

        private const val SIZE = "const bars = await page.evaluate(() => [outerWidth - innerWidth, outerHeight - innerHeight]); " +
            "await page.setViewportSize({width: $WIDTH, height: $HEIGHT}); " +
            "console.log(JSON.stringify({left: Math.round(bars[0] / 2), top: bars[1]}))"
        const val ELEMENTS = "--- interactive elements ---"
        private const val LOOK = "const b = await page.screenshot({type: 'jpeg', quality: 60}); " +
            "console.log(JSON.stringify({url: page.url(), title: await page.title(), shot: b.toString('base64')}))"
    }
}

/**
 * The `agent-browser` steps a bot may run, checked and re-quoted so each line is exactly one
 * browser command — no shell chaining, and no commands that reach outside the page (files,
 * cookies, network rules, JavaScript).
 */
object BrowserCommands {
    val ALLOWED = setOf(
        "open", "click", "dblclick", "type", "fill", "press", "keyboard", "hover", "focus", "check", "uncheck",
        "select", "drag", "scroll", "scrollintoview", "wait", "back", "forward", "reload", "get", "is", "find",
        "snapshot", "read", "tab", "mouse",
    )

    /** The command as a safe shell line, or an error saying what's wrong with it. */
    fun prepare(command: String): Result<String> {
        val tokens = tokens(command.trim().removePrefix("agent-browser").trim())
            ?: return Result.failure(IllegalArgumentException("Unbalanced quotes in “$command”."))
        val verb = tokens.firstOrNull()?.lowercase() ?: return Result.failure(IllegalArgumentException("Empty command."))
        if (verb !in ALLOWED) return Result.failure(IllegalArgumentException("“$verb” isn't allowed. Use: ${ALLOWED.sorted().joinToString()}."))
        if (verb == "open" && tokens.size > 1 && !PageText.isWebUrl(tokens[1])) {
            return Result.failure(IllegalArgumentException("open needs a full http:// or https:// address."))
        }
        return Result.success((listOf(verb) + tokens.drop(1)).joinToString(" ") { quote(it) })
    }

    /** Text the command would type into the page, for the risky-action check. */
    fun typedText(command: String): String {
        val tokens = tokens(command.trim().removePrefix("agent-browser").trim()) ?: return command
        return when (tokens.firstOrNull()?.lowercase()) {
            "fill", "type", "keyboard" -> tokens.drop(2).joinToString(" ")
            "find" -> tokens.drop(1).joinToString(" ")
            else -> ""
        }
    }

    private val SAFE_KEYS = setOf(
        "tab", "escape", "esc", "arrowup", "arrowdown", "arrowleft", "arrowright",
        "pageup", "pagedown", "home", "end",
    )

    /**
     * Whether [command] should ask for approval under "Ask for risky actions": typing risky text,
     * acting on or focusing an element whose known name looks risky, pressing keys that can submit
     * or activate controls (anything beyond plain navigation keys), or targeting an unknown element.
     */
    fun isRisky(command: String, elementNames: Map<String, String>, riskyText: Regex): Boolean {
        val tokens = tokens(command.trim().removePrefix("agent-browser").trim()) ?: return true
        val verb = tokens.firstOrNull()?.lowercase() ?: return false
        if (riskyText.containsMatchIn(typedText(command))) return true
        return when (verb) {
            "click", "dblclick", "check", "uncheck", "select", "focus" -> {
                val target = tokens.getOrNull(1)?.removePrefix("@").orEmpty()
                val name = elementNames[target] ?: return true
                riskyText.containsMatchIn(name) ||
                    (verb == "select" && riskyText.containsMatchIn(tokens.drop(2).joinToString(" ")))
            }
            "press" -> tokens.getOrNull(1)?.lowercase() !in SAFE_KEYS
            "keyboard" -> {
                val sub = tokens.getOrNull(1)?.lowercase()
                if (sub == "type" || sub == "inserttext") false
                else tokens.getOrNull(2)?.lowercase() !in SAFE_KEYS
            }
            "mouse", "drag" -> true
            else -> false
        }
    }

    /** Splits like a shell would: whitespace separates, '…' and "…" group, \ escapes in "…". Null if a quote is left open. */
    internal fun tokens(line: String): List<String>? {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inToken = false
        var quote: Char? = null
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quote == '\'' -> if (c == '\'') quote = null else current.append(c)
                quote == '"' -> when (c) {
                    '"' -> quote = null
                    '\\' -> if (i + 1 < line.length) { current.append(line[i + 1]); i++ }
                    else -> current.append(c)
                }
                c == '\'' || c == '"' -> { quote = c; inToken = true }
                c.isWhitespace() -> if (inToken) { out += current.toString(); current.clear(); inToken = false }
                else -> { current.append(c); inToken = true }
            }
            i++
        }
        if (quote != null) return null
        if (inToken) out += current.toString()
        return out
    }

    private fun quote(token: String) = "'" + token.replace("'", "'\\''") + "'"
}

/** What a bot's browser steps look like to the person: “Clicked “Sign In””, not “click @e62”. */
object BrowserSteps {
    private val ELEMENT = Regex("""^\s*-\s+(\w[\w ]*?)\s+"((?:[^"\\]|\\.)*)".*\[(?:[^\]]*,\s*)?ref=(e\d+)""")

    /** ref → “Sign In” (or the role when there's no name), read from `snapshot -i` output. */
    fun elements(snapshot: String): Map<String, String> = snapshot.lineSequence().mapNotNull { line ->
        ELEMENT.find(line)?.let { m -> m.groupValues[3] to m.groupValues[2].ifBlank { m.groupValues[1] }.take(50) }
    }.toMap()

    fun describe(command: String, names: Map<String, String>): String {
        val tokens = BrowserCommands.tokens(command.trim().removePrefix("agent-browser").trim()).orEmpty()
        val verb = tokens.firstOrNull()?.lowercase().orEmpty()
        fun target(i: Int = 1): String {
            val raw = tokens.getOrNull(i).orEmpty()
            return names[raw.removePrefix("@")]?.let { "“$it”" } ?: raw.take(40)
        }
        return when (verb) {
            "open" -> "Opened ${PageText.site(tokens.getOrNull(1).orEmpty())}"
            "click", "dblclick" -> "Clicked ${target()}"
            "hover" -> "Pointed at ${target()}"
            "focus" -> "Focused ${target()}"
            "check" -> "Ticked ${target()}"
            "uncheck" -> "Unticked ${target()}"
            "fill", "type" -> "Typed “${tokens.drop(2).joinToString(" ").take(40)}”" + (names[tokens.getOrNull(1)?.removePrefix("@")]?.let { " into “$it”" } ?: "")
            "keyboard" -> "Typed “${tokens.drop(2).joinToString(" ").take(40)}”"
            "press" -> "Pressed ${tokens.getOrNull(1).orEmpty()}"
            "select" -> "Picked “${tokens.drop(2).joinToString(" ").take(30)}” in ${target()}"
            "scroll" -> "Scrolled ${tokens.getOrNull(1) ?: "down"}"
            "scrollintoview" -> "Scrolled to ${target()}"
            "wait" -> "Waited"
            "back" -> "Went back"
            "forward" -> "Went forward"
            "reload" -> "Reloaded the page"
            "tab" -> "Switched tabs"
            "get", "is", "snapshot", "read" -> "Checked the page"
            else -> verb
        }
    }
}
