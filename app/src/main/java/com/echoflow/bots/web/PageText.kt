package com.echoflow.bots.web

import java.net.URI

/** A web page read as text: what `read_page` hands the bot. */
data class WebPage(val url: String, val title: String, val markdown: String, val status: Int = 200)

/**
 * Turns a scraped page into something a model can read a piece at a time. Real pages are big
 * (a shop listing can be 300 KB of markdown), so the bot reads it in [PART_CHARS] parts or
 * jumps straight to what it needs with `find`, instead of paying for the whole page every turn.
 */
object PageText {
    const val PART_CHARS = 8_000
    private const val MAX_MATCHES = 6
    private const val WINDOW = 450

    private val IMAGE = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val EMPTY_LINK = Regex("""\[\s*]\([^)]*\)""")
    private val SCRIPT_LINK = Regex("""\[([^\]]*)]\((?:data|javascript):[^)]*\)""")
    private val LINK_URL = Regex("""\((https?://[^)\s]+)\)""")
    private val TRAILING_SPACE = Regex("""[ \t]+\n""")
    private val BLANK_LINES = Regex("""\n{3,}""")
    private val TRACKING_KEYS = setOf(
        "fbclid", "gclid", "gbraid", "wbraid", "dclid", "msclkid", "yclid", "twclid", "ttclid",
        "li_fat_id", "igshid", "si", "ref_src", "ref_url", "spm", "scm", "mkt_tok", "oly_enc_id",
        "oly_anon_id", "_hsenc", "_hsmi", "vero_id", "rb_clickid", "s_cid", "wickedid", "epik",
    )

    fun isWebUrl(url: String): Boolean = runCatching {
        val uri = URI(url.trim())
        (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) && !uri.host.isNullOrBlank()
    }.getOrDefault(false)

    /** Drops images, empty and script links, and known tracking parameters; squeezes blank lines. */
    fun clean(markdown: String): String = markdown
        .replace(IMAGE, "")
        .replace(EMPTY_LINK, "")
        .replace(SCRIPT_LINK, "$1")
        .replace(LINK_URL) { "(${stripTracking(it.groupValues[1])})" }
        .replace(TRAILING_SPACE, "\n")
        .replace(BLANK_LINES, "\n\n")
        .trim()

    private fun stripTracking(url: String): String {
        val hashIdx = url.indexOf('#')
        val beforeHash = if (hashIdx >= 0) url.substring(0, hashIdx) else url
        val fragment = if (hashIdx >= 0) url.substring(hashIdx) else ""
        val qIdx = beforeHash.indexOf('?')
        if (qIdx < 0) return url
        val base = beforeHash.substring(0, qIdx)
        val kept = beforeHash.substring(qIdx + 1).split('&').filter { param ->
            val key = param.substringBefore('=').lowercase()
            key.isNotEmpty() && !key.startsWith("utm_") && !key.startsWith("mc_") &&
                !key.startsWith("hsa_") && key !in TRACKING_KEYS
        }
        return if (kept.isEmpty()) "$base$fragment" else "$base?${kept.joinToString("&")}$fragment"
    }

    /** Splits [text] into parts of about [size] characters, at paragraph breaks where possible. */
    fun parts(text: String, size: Int = PART_CHARS): List<String> {
        if (text.length <= size) return listOf(text)
        val out = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + size, text.length)
            if (end < text.length) {
                val cut = text.lastIndexOf("\n\n", end)
                if (cut > start + size / 2) end = cut
            }
            text.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let(out::add)
            start = end
        }
        return out
    }

    internal data class FindResult(val excerpts: List<String>, val hasMore: Boolean)

    /**
     * Excerpts around [query]: the exact phrase first (ignoring case), else lines holding every
     * word of it. Each excerpt says which part it's in, so the bot can read around it.
     */
    fun find(text: String, query: String, size: Int = PART_CHARS): List<String> =
        findExcerpts(text, query, size).excerpts

    internal fun findExcerpts(text: String, query: String, size: Int = PART_CHARS): FindResult {
        val needle = query.trim()
        if (needle.isEmpty()) return FindResult(emptyList(), hasMore = false)
        val hits = mutableListOf<Int>()
        var hasMoreHits = false
        var from = 0
        while (true) {
            val i = text.indexOf(needle, from, ignoreCase = true)
            if (i < 0) break
            if (hits.size >= MAX_MATCHES * 4) {
                hasMoreHits = true
                break
            }
            hits += i
            from = i + needle.length
        }
        if (hits.isEmpty()) {
            val words = needle.split(Regex("\\s+")).filter { it.length > 1 }
            var offset = 0
            for (line in text.split('\n')) {
                if (words.isNotEmpty() && words.all { line.contains(it, ignoreCase = true) }) hits += offset
                offset += line.length + 1
            }
        }
        val partStarts = partOffsets(text, size)
        val excerpts = mutableListOf<String>()
        var hasMore = hasMoreHits
        var lastEnd = -1
        for (hit in hits) {
            val start = maxOf(0, hit - WINDOW / 3)
            if (start < lastEnd) continue
            if (excerpts.size >= MAX_MATCHES) {
                hasMore = true
                break
            }
            val end = minOf(text.length, hit + WINDOW)
            lastEnd = end
            val part = partStarts.indexOfLast { it <= hit } + 1
            excerpts += "(part $part) " + (if (start > 0) "…" else "") + text.substring(start, end).trim() + (if (end < text.length) "…" else "")
        }
        return FindResult(excerpts, hasMore)
    }

    /** The page as the bot reads it: a header, then either part [part] or the excerpts for [find]. */
    fun render(page: WebPage, part: Int = 1, find: String? = null): String {
        val text = clean(page.markdown)
        val parts = parts(text)
        return buildString {
            append("Title: ").append(page.title.ifBlank { "(none)" }).append('\n')
            append("URL: ").append(page.url).append('\n')
            if (page.status >= 400) append("The site answered HTTP ").append(page.status).append(", so this may be an error page.\n")
            if (text.isBlank()) {
                append("\nThe page has no readable text. It may need a real browser (sign-in, heavy scripts) — use the browser or computer if you have one.")
                return@buildString
            }
            if (!find.isNullOrBlank()) {
                val result = findExcerpts(text, find)
                if (result.excerpts.isEmpty()) {
                    append("\n“").append(find).append("” isn't on this page (").append(parts.size).append(" parts). Try other words, or read it part by part.")
                } else {
                    if (result.hasMore) {
                        append("\nShowing the first ").append(result.excerpts.size).append(" excerpts for “").append(find)
                            .append("” across ").append(parts.size)
                            .append(" parts (more matches may exist — narrow \"find\" or read the remaining parts with \"part\"):\n\n")
                    } else {
                        append("\n").append(result.excerpts.size).append(" excerpt(s) for “").append(find)
                            .append("” across ").append(parts.size).append(" parts:\n\n")
                    }
                    append(result.excerpts.joinToString("\n\n---\n\n"))
                }
                return@buildString
            }
            val index = part.coerceIn(1, parts.size)
            if (parts.size > 1) append("Part ").append(index).append(" of ").append(parts.size).append('\n')
            append('\n').append(parts[index - 1])
            if (index < parts.size) {
                append("\n\n[More: read_page with \"part\": ").append(index + 1)
                append(", or \"find\": \"words\" to jump to what you need.]")
            }
        }
    }

    private fun partOffsets(text: String, size: Int): List<Int> {
        val offsets = mutableListOf<Int>()
        var at = 0
        for (p in parts(text, size)) {
            val i = text.indexOf(p, at)
            offsets += if (i >= 0) i else at
            at = (if (i >= 0) i else at) + p.length
        }
        return offsets
    }

    /** "nike.com" from a URL, for step labels. */
    fun site(url: String): String = runCatching { URI(url).host.removePrefix("www.") }.getOrNull() ?: url.take(40)
}
