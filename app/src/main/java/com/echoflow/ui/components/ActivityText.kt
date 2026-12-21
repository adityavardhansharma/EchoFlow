package com.echoflow.ui.components

/** Turns raw reasoning into the short titles and notes the activity trail shows. */
internal object ActivityText {
    private const val MAX_TITLE = 60

    /** Live reasoning grows with every chunk; only its newest part can matter for one line. */
    private const val LIVE_WINDOW = 1_200

    // A line that is only a markdown heading, or only bold text: how models title their thoughts.
    private val heading = Regex("""^\s*(?:#{1,6}\s+(.+?)\s*#*|\*\*([^*]+)\*\*:?)\s*$""", RegexOption.MULTILINE)
    private val sentenceEnd = Regex("""[.!?](?=\s)|\n""")

    data class Thought(val title: String, val body: String)

    /** The model's own heading when it opened with one, otherwise its first sentence. */
    fun thought(text: String): Thought {
        val source = text.trim()
        val first = heading.find(source)
        if (first != null && first.range.first == 0) {
            val title = plain(first.headingText())
            val body = source.substring(first.range.last + 1).trim()
            val short = shorten(title)
            // A heading too long for one line stays in the body, so opening the step shows all of it.
            if (title.isNotBlank()) return Thought(short, if (short == title) body else source)
        }
        val cut = sentenceEnd.find(source)?.range?.first ?: source.length
        val title = plain(source.substring(0, cut)).trimEnd('.', ':')
        return Thought(shorten(title).ifBlank { "Thought" }, source)
    }

    /** What the model is on right now: its newest heading, or the last sentence it finished. */
    fun liveNote(text: String): String {
        val recent = text.takeLast(LIVE_WINDOW)
        heading.findAll(recent).lastOrNull()?.let { return plain(it.headingText()) }
        val end = sentenceEnd.findAll(recent).lastOrNull()?.range?.last ?: return plain(recent)
        val finished = recent.substring(0, end + 1).trimEnd()
        val start = sentenceEnd.findAll(finished).lastOrNull { it.range.last < finished.lastIndex }?.range?.last ?: -1
        return plain(finished.substring(start + 1))
    }

    /** One plain line: markdown marks and line breaks stripped. */
    fun plain(text: String): String =
        text.replace(Regex("[*_`#>]+"), "").replace(Regex("\\s+"), " ").trim()

    private fun MatchResult.headingText() = groupValues[1].ifEmpty { groupValues[2] }

    private fun shorten(title: String): String {
        if (title.length <= MAX_TITLE) return title
        val cut = title.take(MAX_TITLE)
        return cut.substringBeforeLast(' ', cut).trimEnd(',', ';', ':') + "…"
    }
}
