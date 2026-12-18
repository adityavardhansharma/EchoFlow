package com.echoflow.bots.agent

import com.echoflow.bots.Bot
import com.echoflow.bots.BotApprovalRequest
import com.echoflow.bots.BotMessage
import com.echoflow.bots.BotStep
import com.echoflow.bots.computer.ComputerSession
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
        override suspend fun remember(fact: String) { remembered += fact }
        override suspend fun handOff(botName: String, message: String) = "Sent to $botName."
        override suspend fun approve(request: BotApprovalRequest): ApprovalDecision { approvals += request; return decision }
        override suspend fun awaitHuman(reason: String?) {}
        override fun onText(text: String) { this.text = text }
        override fun onSteps(steps: List<BotStep>) { this.steps = steps }
        override fun onScreenshot(file: File) {}
        override fun screenshotFile(): File = File.createTempFile("shot", ".jpg")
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
    fun shellWaitsForTakeOverHandBack() = runBlocking {
        val events = mutableListOf<String>()
        val host = object : FakeHost(listOf("""<tool name="shell">{"command":"ls"}</tool>""", "Done.")) {
            override suspend fun awaitHuman(reason: String?) { events += "awaitHuman" }
            override suspend fun computer(): ComputerSession {
                events += "computer"
                error("no computer in tests")
            }
        }
        BotAgent(host, BotToolset(computer = true, webSearch = false), "Risky", 1).run(user)
        assertEquals(listOf("awaitHuman", "computer"), events)
    }
}
