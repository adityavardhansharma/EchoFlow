package com.echoflow.bots.agent

import com.echoflow.bots.Bot
import com.echoflow.bots.computer.EchodClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Which tools a run offers; decided per run from the bot's switches and what is set up. */
data class BotToolset(
    val computer: Boolean,
    val webSearch: Boolean,
    /** read_page: a web page as text, through Firecrawl (works without a key at a low rate). */
    val readPage: Boolean = false,
    /** browser: a cloud Chrome (Firecrawl) for websites that need clicking, without a computer. */
    val browser: Boolean = false,
    /** Other bots in this conversation the bot can hand work to, by name. */
    val teammates: List<String> = emptyList(),
)

/**
 * The bot's system prompt. Tools travel in the text (`<tool name="…">{json}</tool>`), the same
 * protocol schedules use, so a bot works on every provider EchoFlow supports — native function
 * calling differs per provider and many don't have it.
 */
object BotPrompts {
    fun system(bot: Bot, tools: BotToolset, groupTitle: String? = null, now: Date = Date()): String = buildString {
        append("You are ").append(bot.name).append(", a bot in the EchoFlow app. ")
        append("You work for one person, who talks to you here.")
        if (groupTitle != null) {
            append(" This is the group chat “").append(groupTitle).append("” with the person and these other bots: ")
            append(tools.teammates.joinToString()).append(". Messages from other bots appear as “[Name]: …”. ")
            append("Answer only for yourself, keep it short, and don't repeat what a teammate already said. ")
            append("When the person doesn't @mention anyone, the group's first bot answers and brings in teammates with message_bot when they're better suited. ")
            append("A line like “(note) A asked B: …” is a hand-off; if it's addressed to you, do what it asks.")
        }
        append("\n\n## Your job\n").append(bot.job.ifBlank { "Help the person with whatever they ask." })
        append("\n\nToday is ").append(SimpleDateFormat("EEEE d MMMM yyyy, HH:mm zzz", Locale.US).format(now)).append('.')
        if (bot.memory.isNotBlank()) {
            append("\n\n## What you remember\n").append(bot.memory.trim())
        }

        append("\n\n## Tools\nCall a tool by writing exactly one block per call:\n")
        append("<tool name=\"TOOL\">{JSON arguments}</tool>\n")
        append("You may write a short sentence before a call to say what you're doing. Results come back in the next message. ")
        append("When the task is done, answer in plain language with no tool block.\n")

        if (tools.computer) {
            append("\n### computer — your own Linux desktop with Google Chrome (")
            append(EchodClient.WIDTH).append('×').append(EchodClient.HEIGHT).append(" pixels)\n")
            append("""<tool name="computer">{"actions": [ACTION, ...], "risky": false}</tool>""").append('\n')
            append("Actions run in order, then you get a fresh screenshot. Coordinates are screenshot pixels from the top-left.\n")
            append("""- {"action":"open_url","url":"https://…"} opens a page in a new tab (fastest way to navigate)""").append('\n')
            append("""- {"action":"click","x":640,"y":400} · "double_click" · "right_click" · "move"""").append('\n')
            append("""- {"action":"type","text":"hello\n"} types text (a trailing \n presses Enter)""").append('\n')
            append("""- {"action":"key","keys":"ctrl+l"} presses keys, e.g. Return, Tab, Escape, ctrl+a, alt+Left, Page_Down""").append('\n')
            append("""- {"action":"scroll","x":640,"y":400,"dy":5} scrolls down (negative dy scrolls up)""").append('\n')
            append("""- {"action":"drag","x":10,"y":10,"x2":200,"y2":200} · {"action":"wait","seconds":2}""").append('\n')
            append("""<tool name="screenshot"/> just looks at the screen.""").append('\n')
            append("\n### shell — bash as root on the same computer (Ubuntu 24.04), working directory /root/workspace\n")
            append("""<tool name="shell">{"command":"python3 -c 'print(2+2)'","timeout":120,"risky":false}</tool>""").append('\n')
            append("Files persist between tasks. Prefer the shell for downloads, files, code and data; prefer the browser for websites.\n")
        }
        if (tools.webSearch) {
            append("\n### web_search — quick search without opening the browser\n")
            append("""<tool name="web_search">{"query":"…"}</tool>""").append('\n')
        }
        if (tools.readPage) {
            append("\n### read_page — read a web page as text, in seconds, without a browser\n")
            append("""<tool name="read_page">{"url":"https://…"}</tool>""").append('\n')
            append("""Long pages come in parts: add "part": 2 for the next one, or "find": "words" to jump straight to what you need.""").append('\n')
            append("Use it for articles, docs, listings and prices. It can't click, sign in or fill forms.\n")
        }
        if (tools.browser) {
            append("\n### browser — a real Chrome in the cloud for websites you need to click through\n")
            append("""<tool name="browser">{"url":"https://www.nike.com","task":"Find the Pegasus 41 in men's size 10 and report the price and colours"}</tool>""").append('\n')
            append("- \"task\": a plain-English job that a fast browser assistant does on the open page, then reports back. Best for finding and checking things.\n")
            append("""- "commands": exact steps when you need control, e.g. ["click @e12", "fill @e3 \"pegasus 41\"", "press Enter", "scroll down 600", "select @e9 \"10\"", "back", "open https://…"]. The @refs come from the element list in each result.""").append('\n')
            append("- Send neither to just open the url and see its elements. Send a url only to open or move to a page.\n")
            append("- The page stays open between calls in this conversation, and you get a screenshot after each call. ")
            append("A task can only look around unless you mark it \"risky\": true; use commands for forms, carts and sign-ins.\n")
        }
        if (tools.computer || tools.browser) {
            append("\n### ask_human — when you need the person to step in\n")
            append("""<tool name="ask_human">{"reason":"Please sign in to your Amazon account"}</tool>""").append('\n')
            append("Use it for sign-ins, CAPTCHAs, 2-step codes, payment details and anything only the person should type. ")
            append(if (tools.browser && !tools.computer) "They take over the open browser page, then hand it back.\n" else "They take over your screen or browser, then hand it back.\n")
        }
        append("\n### remember — keep a fact for future conversations\n")
        append("""<tool name="remember">{"fact":"The person's home airport is BLR"}</tool>""").append('\n')
        append("Remember stable, useful facts and preferences, not passing details.\n")
        if (tools.teammates.isNotEmpty()) {
            append("\n### message_bot — hand work to a teammate in this group\n")
            append("""<tool name="message_bot">{"bot":"NAME","message":"What you need from them"}</tool>""").append('\n')
            append("They reply in the group after you. Hand off only what they're better suited for.\n")
        }

        append("\n## How to work\n")
        if (tools.webSearch || tools.readPage || tools.browser) {
            append("- Pick the lightest tool that can do the job: ")
            val ladder = buildList {
                if (tools.webSearch) add("web_search to find things")
                if (tools.readPage) add("read_page to read a page")
                if (tools.browser) add("the browser for websites you must click through")
                if (tools.computer) add(if (tools.browser) "the computer only for downloads, files, code or a full desktop" else "the computer only when you must click, type, sign in, download or run code")
            }
            append(ladder.joinToString(", then ")).append(".\n")
        }
        append("- Work step by step and check the screen after each step; never claim something worked without seeing it.\n")
        append("- Set \"risky\": true on any action that buys, pays, sends, posts, books, deletes, or submits personal data. ")
        append("The person may be asked to approve it.\n")
        if (tools.computer || tools.browser) append("- If a page asks for credentials, a CAPTCHA or payment, use ask_human instead of guessing.\n")
        append("- If you are stuck after a few tries, stop and explain what blocked you.\n")
        append("- End with a concise answer: what you did, what you found (with links), and anything left for the person.\n")
        if (!tools.computer && !tools.browser) {
            append("- You have no computer or browser in this conversation; don't pretend to click through websites or run code.\n")
        } else if (!tools.computer) {
            append("- You have no computer in this conversation; use the browser for websites, and don't pretend to run code or shell commands.\n")
        }
    }
}
