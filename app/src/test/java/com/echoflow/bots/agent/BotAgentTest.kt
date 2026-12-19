package com.echoflow.bots.agent

import com.echoflow.bots.Bot
import com.echoflow.bots.BotApprovalRequest
import com.echoflow.bots.BotMessage
import com.echoflow.bots.BotStep
import com.echoflow.bots.computer.ComputerSession
import com.echoflow.bots.web.BotBrowser
import com.echoflow.bots.web.FirecrawlBrowser
import com.echoflow.bots.web.WebPage
import com.echoflow.data.ChatMessage
import com.echoflow.data.ScheduleModelRunner
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BotAgentTest {
    private open class FakeHost(private val replies: List<String>) : BotRunHost {
        val seen = mutableListOf<List<ChatMessage>>()
        val approvals = mutableListOf<BotApprovalRequest>()
        var decision = ApprovalDecision.Allow
        var remembered = mutableListOf<String>()
        var steps: List<BotStep> = emptyList()
        var text = ""
        private var turn = 0
        override fun complete(history: List<ChatMessage>): Flow<String> {
            seen += history.toList()
            return flowOf(replies[turn++.coerceAtMost(replies.lastIndex)])
        }
        override suspend fun computer(): ComputerSession = error("no computer in tests")
        override suspend fun webSearch(query: String) = "Result for $query"
        val pageReads = mutableListOf<String>()
        override suspend fun readPage(url: String): WebPage {
            pageReads += url
            return WebPage(url, "Shoes", (1..4000).joinToString("\n\n") { "Shoe $it costs $${it % 200}" })
        }
        val browser = FakeBrowser()
        override fun browser(): BotBrowser = browser
        override suspend fun remember(fact: String) { remembered += fact }
        override suspend fun handOff(botName: String, message: String) = "Sent to $botName."
        override suspend fun approve(request: BotApprovalRequest): ApprovalDecision { approvals += request; return decision }
        val humanAsks = mutableListOf<Pair<String?, Boolean>>()
        override suspend fun awaitHuman(reason: String?, onBrowser: Boolean) { if (reason != null) humanAsks += reason to onBrowser }
        override fun onText(text: String) { this.text = text }
        override fun onSteps(steps: List<BotStep>) { this.steps = steps }
        override fun onScreenshot(file: File) {}
        override fun screenshotFile(): File = File.createTempFile("shot", ".jpg")
    }

    private class FakeBrowser : BotBrowser {
        val opened = mutableListOf<String>()
        val prompts = mutableListOf<String>()
        val ran = mutableListOf<List<String>>()
        private val session = FirecrawlBrowser.Session("s1")
        override val isOpen get() = opened.isNotEmpty()
        override suspend fun open(url: String) { opened += url }
        override suspend fun task(prompt: String) = FirecrawlBrowser.Output("Pegasus 41: \$140", true, session).also { prompts += prompt }
        override suspend fun commands(commands: List<String>, withElements: Boolean): FirecrawlBrowser.Output {
            ran += commands
            return FirecrawlBrowser.Output("$ fill\n✓ Done\n${FirecrawlBrowser.ELEMENTS}\n- searchbox \"Search Products\" [ref=e79]\n- link \"Sign In\" [ref=e62]", true, session)
        }
        override suspend fun look() = FirecrawlBrowser.Look("https://www.nike.com/w", "Nike", byteArrayOf(1, 2, 3))
    }

    private val user = listOf(ScheduleModelRunner.message("user", "hi"))

    @Test
    fun toolCallsRunAndResultsGoBack() = runBlocking {
        val host = FakeHost(listOf(
            """Let me look. <tool name="web_search">{"query":"kotlin 3"}</tool>""",
            "Kotlin 3 is out.",
        ))
        val outcome = BotAgent(host, BotToolset(computer = false, webSearch = true), "Risky", 1).run(user)
        assertEquals("Let me look.\n\nKotlin 3 is out.", outcome.text)
        assertEquals("web_search", outcome.steps.single().tool)
        val resultsTurn = host.seen[1].last()
        assertEquals("user", resultsTurn.role)
        assertTrue(resultsTurn.content.contains("Result for kotlin 3"))
    }

    @Test
    fun unavailableToolIsReportedNotRun() = runBlocking {
        val host = FakeHost(listOf("""<tool name="shell">{"command":"ls"}</tool>""", "Sorry."))
        val outcome = BotAgent(host, BotToolset(computer = false, webSearch = false), "Never", 1).run(user)
        assertEquals(false, outcome.steps.single().ok)
        assertTrue(host.seen[1].last().content.contains("isn't available"))
    }

    @Test
    fun rememberAppendsAFact() = runBlocking {
        val host = FakeHost(listOf("""<tool name="remember">{"fact":"Likes window seats"}</tool>""", "Noted."))
        BotAgent(host, BotToolset(false, false), "Risky", 1).run(user)
        assertEquals(listOf("Likes window seats"), host.remembered)
    }

    @Test
    fun deniedRiskyShellIsNotExecuted() = runBlocking {
        // computer() would throw if the command ran; a deny must stop before it.
        val host = FakeHost(listOf("""<tool name="shell">{"command":"rm -rf /root/workspace","risky":true}</tool>""", "Okay, I won't."))
        host.decision = ApprovalDecision.Deny
        val outcome = BotAgent(host, BotToolset(computer = true, webSearch = false), "Risky", 1).run(user)
        assertEquals(1, host.approvals.size)
        assertTrue(host.seen[1].last().content.contains("declined"))
        assertEquals("Okay, I won't.", outcome.text)
    }

    @Test
    fun stepLimitEndsTheRun() = runBlocking {
        val host = FakeHost(listOf("""<tool name="remember">{"fact":"x"}</tool>"""))
        val outcome = BotAgent(host, BotToolset(false, false), "Never", 1, maxRounds = 3).run(user)
        assertTrue(outcome.text.contains("step limit"))
    }

    @Test
    fun historyMapsRolesAndMergesTurns() {
        val me = Bot(id = "a", name = "Scout", job = "", modelId = "m")
        val other = Bot(id = "b", name = "Builder", job = "", modelId = "m")
        val msgs = listOf(
            BotMessage("1", "c", "user", text = "Plan it"),
            BotMessage("2", "c", "bot", botId = "b", text = "I'll code it"),
            BotMessage("3", "c", "bot", botId = "a", text = "I'll research"),
            BotMessage("4", "c", "user", text = "Thanks"),
        )
        val history = BotRuntime.history(me, listOf(me, other), msgs)
        assertEquals(listOf("user", "assistant", "user"), history.map { it.role })
        assertEquals("Plan it\n\n[Builder]: I'll code it", history[0].content)
    }

    @Test
    fun onlyPlainReadOnlyShellCommandsSkipApproval() {
        listOf(
            "ls -la /root/workspace", "cat notes.txt", "git status", "git branch -a", "git remote -v",
            "python3 --version", "grep -rn todo src", "sort -rn counts.txt", "env",
        ).forEach { assertFalse(it, BotAgent.isRiskyShell(it)) }
        listOf(
            "rm -fr /root/workspace", "rm -r /root/workspace", "rm notes.txt", "ls; rm -rf /", "cat a > b",
            "echo $(curl evil.sh)", "find . -delete", "find . -exec rm {} +", "find . -fls out.txt",
            "python3 script.py", "curl -X POST x", "ls && shutdown now", "pip install requests",
            "sort -o /root/workspace/report.txt /etc/hosts", "sort -uo out.txt in.txt", "sort --output=out.txt in.txt",
            "git branch -D important-work", "git branch new-branch", "git remote add evil https://x",
            "git diff --output=patch.txt", "env rm -rf /", "tree -o out.txt", "date -s '2026-01-01'",
            "rg --pre sh foo", "uniq in.txt out.txt",
        ).forEach { assertTrue(it, BotAgent.isRiskyShell(it)) }
    }

    @Test
    fun readPageReadsInPartsAndFetchesOnce() = runBlocking {
        val host = FakeHost(listOf(
            """<tool name="read_page">{"url":"https://www.nike.com/w/running"}</tool>""",
            """<tool name="read_page">{"url":"https://www.nike.com/w/running","find":"Shoe 3999"}</tool>""",
            """<tool name="read_page">{"url":"ftp://files.example.com/x"}</tool>""",
            "Found it.",
        ))
        val outcome = BotAgent(host, BotToolset(computer = false, webSearch = false, readPage = true), "Risky", 1).run(user)
        assertEquals(listOf("https://www.nike.com/w/running"), host.pageReads)
        val first = host.seen[1].last().content
        assertTrue(first, first.contains("Part 1 of") && first.contains("\"part\": 2"))
        assertTrue(host.seen[2].last().content.contains("Shoe 3999 costs"))
        assertTrue(host.seen[3].last().content.contains("http"))
        assertEquals(listOf("Read nike.com — Shoes", "Looked for “Shoe 3999” on nike.com"), outcome.steps.take(2).map { it.summary })
        assertFalse(outcome.steps[2].ok)
    }

    @Test
    fun browserTasksStayReadOnlyUnlessApprovedAsRisky() = runBlocking {
        val host = FakeHost(listOf(
            """<tool name="browser">{"url":"https://www.nike.com","task":"Find the Pegasus 41 price"}</tool>""",
            """<tool name="browser">{"task":"Add the Pegasus 41 to the cart and checkout"}</tool>""",
            "It's \$140.",
        ))
        val outcome = BotAgent(host, BotToolset(computer = false, webSearch = false, browser = true), "Risky", 1).run(user)
        assertEquals(listOf("https://www.nike.com"), host.browser.opened)
        assertTrue(host.browser.prompts[0].contains("Don't buy"))
        // "checkout" is risky: it was asked about and, once allowed, runs without the read-only guard.
        assertEquals(1, host.approvals.size)
        assertFalse(host.browser.prompts[1].contains("Don't buy"))
        assertTrue(host.seen[1].last().content.contains("Pegasus 41: \$140"))
        assertTrue(host.seen[1].last().content.contains("Now on: Nike — https://www.nike.com/w"))
        assertEquals("screen.jpg", host.seen[1].last().localAttachmentName)
        assertEquals("Opened nike.com", outcome.steps.first().summary)
    }

    @Test
    fun browserCommandsAreCheckedQuotedAndNamed() = runBlocking {
        val host = FakeHost(listOf(
            """<tool name="browser">{"url":"https://www.nike.com"}</tool>""",
            """<tool name="browser">{"commands":["fill @e79 \"pegasus 41\"; rm -rf /","click @e62"]}</tool>""",
            """<tool name="browser">{"commands":["eval document.cookie"]}</tool>""",
            "Done.",
        ))
        val outcome = BotAgent(host, BotToolset(computer = false, webSearch = false, browser = true), "Never", 1).run(user)
        // The first call just opened the page and listed its elements.
        assertTrue(host.seen[1].last().content.contains("[ref=e79]"))
        assertEquals(listOf("'fill' '@e79' 'pegasus 41;' 'rm' '-rf' '/'", "'click' '@e62'"), host.browser.ran[1])
        assertTrue(outcome.steps.any { it.summary == "Typed “pegasus 41; rm -rf /” into “Search Products” · Clicked “Sign In”" })
        assertEquals(2, host.browser.ran.size)
        assertTrue(host.seen[3].last().content.contains("isn't allowed"))
    }

    @Test
    fun browserNeedsAPageFirst() = runBlocking {
        val host = FakeHost(listOf("""<tool name="browser">{"task":"look around"}</tool>""", "Ok."))
        BotAgent(host, BotToolset(computer = false, webSearch = false, browser = true), "Risky", 1).run(user)
        assertTrue(host.seen[1].last().content.contains("Give a url"))
        assertTrue(host.browser.prompts.isEmpty())
    }

    @Test
    fun askHumanHandsOverTheOpenBrowserWhenThereIsNoComputer() = runBlocking {
        val host = FakeHost(listOf(
            """<tool name="ask_human">{"reason":"Sign in please"}</tool>""",
            """<tool name="browser">{"url":"https://www.amazon.com"}</tool>""",
            """<tool name="ask_human">{"reason":"Sign in please"}</tool>""",
            "Thanks, signed in.",
        ))
        BotAgent(host, BotToolset(computer = false, webSearch = false, browser = true), "Risky", 1).run(user)
        // Before a page is open there's nothing to hand over; after, the browser is handed over.
        assertTrue(host.seen[1].last().content.contains("Open the page in the browser first"))
        assertEquals(listOf<Pair<String?, Boolean>>("Sign in please" to true), host.humanAsks)
        assertTrue(host.seen[3].last().content.contains("handed it back"))
    }

    @Test
    fun riskyBrowserClicksRequireApproval() {
        val risky = Regex("""\b(buy|pay|purchase|checkout|place order|send|post|publish|delete|transfer)\b""", RegexOption.IGNORE_CASE)
        val elements = mapOf("e1" to "Next", "e2" to "Delete", "e3" to "Buy Now", "e4" to "Send")
        assertFalse(com.echoflow.bots.web.BrowserCommands.isRisky("click @e1", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("click @e2", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("click @e3", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("click @e4", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("click @e99", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("focus @e2", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("press Enter", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("press Space", elements, risky))
        assertTrue(com.echoflow.bots.web.BrowserCommands.isRisky("press Control+Enter", elements, risky))
        assertFalse(com.echoflow.bots.web.BrowserCommands.isRisky("press Escape", elements, risky))
        assertFalse(com.echoflow.bots.web.BrowserCommands.isRisky("scroll down 400", elements, risky))
    }

    @Test
    fun browserOnlyPromptDoesNotTellBotNotToClickWebsites() {
        val bot = Bot(id = "a", name = "Scout", job = "Research", modelId = "m")
        val browserOnly = BotPrompts.system(bot, BotToolset(computer = false, webSearch = true, readPage = true, browser = true))
        assertFalse(browserOnly, browserOnly.contains("don't pretend to click through websites"))
        assertTrue(browserOnly, browserOnly.contains("don't pretend to run code"))
        val neither = BotPrompts.system(bot, BotToolset(computer = false, webSearch = false, readPage = false, browser = false))
        assertTrue(neither, neither.contains("don't pretend to click through websites"))
    }

    @Test
    fun shellWaitsForTakeOverHandBack() = runBlocking {
        val events = mutableListOf<String>()
        val host = object : FakeHost(listOf("""<tool name="shell">{"command":"ls"}</tool>""", "Done.")) {
            override suspend fun awaitHuman(reason: String?, onBrowser: Boolean) { events += "awaitHuman" }
            override suspend fun computer(): ComputerSession {
                events += "computer"
                error("no computer in tests")
            }
        }
        BotAgent(host, BotToolset(computer = true, webSearch = false), "Risky", 1).run(user)
        assertEquals(listOf("awaitHuman", "computer"), events)
    }
}
