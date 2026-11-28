package com.echoflow.weave.runtime

import com.echoflow.data.ChatMessage
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.runtime.storage.WeaveBlockRow

/**
 * History for the model (05 §9.4): each block fence in an assistant message is sent as its
 * current canonical source plus the 06 §2.4 state line; edit fences are dropped (their effect is
 * in the source); blocks more than 10 assistant turns back keep only their header and state
 * line; blocks shown as plain text are sent as that text.
 */
object WeaveHistory {
    /**
     * A top-level `weave` / `weave-json` fence as the renderer reads them: up to three leading
     * spaces, three or more markers, closed by a fence of the same marker at least as long.
     * Groups: 1 = opening run, 2 = `-json` or empty, 3 = rest of the info string, 4 = body.
     */
    private val FENCE = Regex("""(?m)^ {0,3}(`{3,}|~{3,})weave(-json)?([^\n]*)\n([\s\S]*?)\n?^ {0,3}\1[`~]*[ \t]*$""")
    private const val FULL_SOURCE_TURNS = 10

    fun rewrite(history: List<ChatMessage>, rows: List<WeaveBlockRow>): List<ChatMessage> {
        if (rows.isEmpty() && history.none { it.role == "assistant" && it.content.contains("weave") && FENCE.containsMatchIn(it.content) }) return history
        val byMessage = rows.groupBy { it.messageId }.mapValues { (_, r) -> r.sortedBy { it.blockKey } }
        val assistantIdx = history.withIndex().filter { it.value.role == "assistant" }.map { it.index }
        return history.mapIndexed { i, m ->
            if (m.role != "assistant" || !m.content.contains("weave")) return@mapIndexed m
            val turnsBack = assistantIdx.size - 1 - assistantIdx.indexOf(i)
            val all = byMessage[m.id].orEmpty()
            val fences = FENCE.findAll(m.content).toList()
            val byKey = all.associateBy { it.blockKey }
            // A message drawn in several text segments keys each block by its offset in its own
            // segment, so offsets are trusted only when every stored row lines up with a fence.
            // Otherwise rows go by order, and an edit-born row (T-107) by the id its edit names.
            val keyed = all.isNotEmpty() && all.all { r -> fences.any { it.range.first == r.blockKey } }
            fun editTarget(f: MatchResult): String? =
                if (f.groupValues[2].isNotEmpty()) com.echoflow.weave.core.json.JsonLowering.lower(f.groupValues[4])?.editTarget
                else f.groupValues[3].trim().split(Regex("\\s+")).takeIf { it.firstOrNull() == "edit" }?.getOrNull(1)
            val editTargets = if (keyed) emptySet() else fences.mapNotNull { editTarget(it) }.toSet()
            val editBorn = all.filter { it.blockId in editTargets }
            val plain = all - editBorn.toSet()
            var ordinal = 0
            val out = FENCE.replace(m.content) { match ->
                val target = editTarget(match)
                val row = when {
                    keyed -> byKey[match.range.first]
                    target != null -> editBorn.firstOrNull { it.blockId == target }
                    else -> plain.getOrNull(ordinal++)
                }
                when {
                    row != null -> "```weave\n" + body(row, turnsBack > FULL_SOURCE_TURNS) + "\n```"
                    // edits are dropped: their effect is in the target's stored source
                    target != null -> ""
                    else -> match.value
                }
            }
            if (out == m.content) m else m.copy(content = out.replace(Regex("\n{3,}"), "\n\n"))
        }
    }

    /** The fence body for one stored block. */
    fun body(row: WeaveBlockRow, headerOnly: Boolean): String {
        val program = Compiler.compile(row.source, BuiltinCatalog)
        val current = StateCodec.decodeState(program, row.stateJson)
        val initial = runCatching { Session(program).state.toMap() }.getOrDefault(emptyMap())
        val line = runCatching { StateCodec.stateLine(program, initial + current, initial) }.getOrNull()
        if (WeaveRuntime.hasFlag(row.uiStateJson, "plain")) {
            val text = runCatching {
                val s = Session(program); s.restore(current); s.root()?.let { s.plainText(it) }
            }.getOrNull().orEmpty()
            return "# shown to the user as plain text:\n" + text.lines().joinToString("\n") { "# $it" }
        }
        val src = if (headerOnly) row.source.lineSequence().firstOrNull { it.startsWith("@weave") } ?: "@weave 1 id: ${row.blockId}" else row.source
        return if (line == null) src else "$src\n# state $line"
    }
}
