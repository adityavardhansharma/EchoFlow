package com.echoflow.weave.core.widget

import com.echoflow.weave.core.eval.Formatter
import com.echoflow.weave.core.eval.PlainText
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WAction
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.eval.truthy

/**
 * The widget profile (05 §16): how a kept block is drawn on the home screen. A home-screen widget
 * is RemoteViews, not Compose, so only a subset of the catalog can be drawn there. [fit] turns the
 * block's rendered tree into a small [W] tree that the Glance renderer draws without any further
 * decisions; everything outside the profile becomes [Open] ("Open in EchoFlow").
 */
object WidgetProfile {
    /** Laid out as themselves. */
    val STACKS = setOf("Column", "Row", "Box")
    /** Containers whose chrome doesn't fit a widget: drawn as a `Column` of their children. */
    val AS_COLUMN = setOf("Card", "Section", "Surface", "Stat")
    val LEAVES = setOf("Text", "Markdown", "Title", "Metric", "Progress", "Icon", "Image", "Button", "List", "Sparkline")
    val COMPONENTS = STACKS + AS_COLUMN + LEAVES

    /** Actions a widget button runs in place, on the block's saved state; any other action opens the block. */
    val LOCAL_ACTIONS = setOf("set", "inc", "dec", "toggle", "push", "reset", "resetAll")

    const val MAX_LIST_ITEMS = 10
    /** Glance draws at most 10 children in a `Row`, `Column` or `Box`. */
    const val MAX_CHILDREN = 10
    /** Nodes per widget: keeps the RemoteViews well under the launcher's size limit. */
    const val MAX_NODES = 60
    const val MAX_SPARK_POINTS = 64
    const val MAX_TEXT_LINES = 4

    /** `every` effects shorter than this don't run in a widget (WorkManager's floor). */
    const val MIN_EVERY_MS = 15 * 60_000L
    /** One refresh catches up at most this many `every` runs (a day of 15-minute periods). */
    const val MAX_CATCH_UP_RUNS = 96

    sealed interface W
    enum class Dir { COLUMN, ROW, BOX }
    enum class Style { BODY, TITLE, CAPTION }

    data class Stack(val dir: Dir, val children: List<W>) : W
    data class Label(val text: String, val style: Style, val tone: String? = null, val maxLines: Int = MAX_TEXT_LINES) : W
    data class Metric(val label: String, val value: String) : W
    data class Bar(val fraction: Float, val tone: String) : W
    data class Glyph(val name: String, val tone: String?) : W
    data class Picture(val url: String, val alt: String) : W
    data class Spark(val values: List<Double>, val tone: String) : W
    /** A button. [key] is the node's key (04 §2.5), so a tap finds the same node after a refresh. */
    data class Tap(val label: String, val key: String, val local: Boolean) : W
    data class Items(val lines: List<String>, val more: Int) : W
    /** A part the widget can't draw; tapping it opens the block in EchoFlow. */
    data object Open : W

    fun isLocal(onTap: WValue?) = onTap is WAction && onTap.kind in LOCAL_ACTIONS

    /** The widget tree for [root], drawn from [session]'s current state. */
    fun fit(root: WNode, session: Session): W {
        val budget = intArrayOf(MAX_NODES)
        return node(root, session, session.ctx.formatter, budget) ?: Stack(Dir.COLUMN, emptyList())
    }

    private fun shown(n: WNode) = !n.args.containsKey("show") || (n.args["show"] ?: WBool.TRUE).truthy()

    private fun word(v: WValue?): String? = when (v) {
        is WSym -> v.name
        is WStr -> v.v
        else -> null
    }

    private fun node(n: WNode, s: Session, f: Formatter, budget: IntArray): W? {
        if (!shown(n)) return null
        if (budget[0] <= 0) return Open
        budget[0]--
        fun text(k: String) = n.args[k]?.let { f.auto(it) } ?: ""
        return when (n.type) {
            in STACKS, in AS_COLUMN -> {
                val dir = when (n.type) { "Row" -> Dir.ROW; "Box" -> Dir.BOX; else -> Dir.COLUMN }
                Stack(dir, children(n.children, s, f, budget))
            }
            "Text", "Markdown" -> Label(text("content").replace(Regex("[*_`#]"), "").trim(), Style.BODY, word(n.args["tone"]),
                ((n.args["maxLines"] as? WNum)?.v?.toInt() ?: MAX_TEXT_LINES).coerceIn(1, MAX_TEXT_LINES))
            "Title" -> {
                val title = Label(text("content"), Style.TITLE)
                val sub = (n.args["subtitle"] as? WStr)?.v
                if (sub == null) title else Stack(Dir.COLUMN, listOf(title, Label(sub, Style.CAPTION)))
            }
            "Metric" -> Metric(text("label"), PlainText.metricValue(n, f))
            "Progress" -> Bar(((n.args["value"] as? WNum)?.v ?: 0.0).toFloat().coerceIn(0f, 1f), word(n.args["tone"]) ?: "primary")
            "Icon" -> Glyph(word(n.args["name"]) ?: "widgets", word(n.args["tone"]))
            "Image" -> {
                val url = (n.args["src"] as? WStr)?.v
                val alt = (n.args["alt"] as? WStr)?.v ?: ""
                if (url != null && url.startsWith("https://")) Picture(url, alt) else Label(alt, Style.CAPTION)
            }
            "Sparkline" -> {
                val values = ((n.args["values"] as? WList)?.items ?: emptyList()).mapNotNull { (it as? WNum)?.v?.takeIf { d -> d.isFinite() } }
                Spark(downsample(values), word(n.args["tone"]) ?: "primary")
            }
            "Button" -> Tap(text("label"), n.key, isLocal(n.args["onTap"]))
            "List" -> {
                val rows = s.rows(n).filter { shown(it) }
                Items(rows.take(MAX_LIST_ITEMS).map { PlainText.of(it, f).lineSequence().joinToString(" ").trim() }, maxOf(0, rows.size - MAX_LIST_ITEMS))
            }
            else -> Open
        }
    }

    /** A stack's children: at most [MAX_CHILDREN], with runs of [Open] drawn once. */
    private fun children(kids: List<WNode>, s: Session, f: Formatter, budget: IntArray): List<W> {
        val out = ArrayList<W>()
        for (k in kids) {
            val w = node(k, s, f, budget) ?: continue
            if (w == Open && out.lastOrNull() == Open) continue
            out += w
        }
        if (out.size <= MAX_CHILDREN) return out
        return out.take(MAX_CHILDREN - 1).let { if (it.last() == Open) it else it + Open }
    }

    /** At most [MAX_SPARK_POINTS] points, by averaging equal runs; the shape is all a sparkline shows. */
    fun downsample(values: List<Double>): List<Double> {
        if (values.size <= MAX_SPARK_POINTS) return values
        val step = values.size.toDouble() / MAX_SPARK_POINTS
        return List(MAX_SPARK_POINTS) { i ->
            val from = (i * step).toInt()
            val to = ((i + 1) * step).toInt().coerceAtMost(values.size).coerceAtLeast(from + 1)
            values.subList(from, to).average()
        }
    }

    /** The nodes a widget refresh may need to find a button by key: every node of the tree. */
    fun findByKey(s: Session, key: String): WNode? = s.nodes().firstOrNull { it.key == key }
}
