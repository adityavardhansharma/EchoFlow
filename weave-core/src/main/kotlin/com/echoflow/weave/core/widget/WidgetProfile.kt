package com.echoflow.weave.core.widget

import com.echoflow.weave.core.eval.Formatter
import com.echoflow.weave.core.eval.PlainText
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WAction
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WDate
import com.echoflow.weave.core.eval.WDateTime
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNode
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.WTime
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.eval.truthy
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionScene
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Modern visual aesthetics for EchoFlow home-screen widgets — intentionally breaking beyond
 * generic Material 3 widgets while keeping `ADAPTIVE` available for users who want wallpaper colors.
 */
enum class WidgetStyle(val id: String, val label: String, val tagline: String) {
    GLASS("glass", "Frosted Glass", "Translucent blur & specular hairlines"),
    OLED("oled", "OLED Bento", "True pitch-black with crisp nested tiles"),
    DOT("dot", "Dot Matrix", "Precision monochrome dots & crimson accent"),
    EDITORIAL("editorial", "Editorial", "Swiss minimal poster typography & rules"),
    ADAPTIVE("adaptive", "Adaptive", "Follows wallpaper & EchoFlow palette");

    companion object {
        fun fromId(id: String?): WidgetStyle =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GLASS
    }
}

/** Responsive home-screen widget size classes mapped to Glance `SizeMode.Responsive`. */
enum class WidgetSizeClass(val id: String, val label: String, val widthDp: Int, val heightDp: Int) {
    SMALL("small", "2×2", 150, 150),
    WIDE("wide", "4×2", 310, 150),
    TALL("tall", "2×4", 150, 310),
    LARGE("large", "4×4", 310, 310);

    companion object {
        fun forDp(widthDp: Float, heightDp: Float): WidgetSizeClass = when {
            widthDp < 230f && heightDp < 230f -> SMALL
            widthDp >= 230f && heightDp < 230f -> WIDE
            widthDp < 230f && heightDp >= 230f -> TALL
            else -> LARGE
        }
    }
}

/**
 * Next-gen home-screen widget profile: transforms a Weave block's `widget` (or `root`) node tree
 * into a rich, interactive, RemoteViews-safe [W] tree supporting modern Bento tiles, live charts,
 * gauges, habit calendars, Canvas motion snapshots, Check/Toggle/Stepper/Pager controls, and
 * QuickInput floating overlay triggers.
 */
object WidgetProfile {
    /** Laid out as themselves. */
    val STACKS = setOf("Column", "Row", "Box")
    /** Containers rendered as elevated bento tiles or clean columns. */
    val AS_COLUMN = setOf("Card", "Section", "Surface", "Stat")
    val CHART_TYPES = setOf("LineChart", "AreaChart", "BarChart", "PieChart", "DonutChart")
    val LEAVES = setOf(
        "Text", "Markdown", "Title", "Metric", "Progress", "Icon", "Image", "Button", "IconButton",
        "List", "Sparkline", "Check", "Toggle", "Stepper", "Gauge", "Heatcal",
        "Canvas", "Clock", "Shape", "TextField", "VoiceInput", "PhotoPick", "Pager", "Carousel",
    ) + CHART_TYPES
    val COMPONENTS = STACKS + AS_COLUMN + LEAVES

    /** Actions a widget control runs in place on saved state; `!ai` / others either run in QuickOverlay or open the app. */
    val LOCAL_ACTIONS = setOf("set", "inc", "dec", "toggle", "push", "remove", "patch", "reset", "resetAll")

    const val MAX_LIST_ITEMS = 10
    /** Glance draws at most 10 children in a `Row`, `Column` or `Box`. */
    const val MAX_CHILDREN = 10
    /** Nodes per widget: keeps RemoteViews lean and fast. */
    const val MAX_NODES = 72
    const val MAX_SPARK_POINTS = 64
    const val MAX_TEXT_LINES = 4

    /** `every` effects shorter than this don't run in a widget (WorkManager's floor). */
    const val MIN_EVERY_MS = 15 * 60_000L
    /** One refresh catches up at most this many `every` runs (a day of 15-minute periods). */
    const val MAX_CATCH_UP_RUNS = 96

    /** Matches Inputs.isSecretShaped so widgets never expose password/OTP/card inputs. */
    private val SECRET = Regex(
        """\b(password|passcode|otp|one[- ]time|cvv|cvc|card number|account number|routing|ifsc|ssn|aadhaar|pan number)\b|\b(atm|card|debit|credit|upi|bank|mpin|secret|security|login)\s+pin\b|\bpin\b(?!\s*code)""",
        RegexOption.IGNORE_CASE,
    )

    fun isSecretShaped(label: String?, placeholder: String?): Boolean =
        listOfNotNull(label, placeholder).any { SECRET.containsMatchIn(it) }

    sealed interface W
    enum class Dir { COLUMN, ROW, BOX }
    enum class Style { BODY, TITLE, CAPTION }
    enum class ChartKind { LINE, AREA, BAR, DONUT }
    enum class InputMode { TEXT, VOICE, PHOTO }

    data class Stack(val dir: Dir, val children: List<W>, val card: Boolean = false) : W
    data class Label(val text: String, val style: Style, val tone: String? = null, val maxLines: Int = MAX_TEXT_LINES) : W
    data class Metric(val label: String, val value: String, val tone: String? = null, val delta: String? = null) : W
    data class Bar(val fraction: Float, val tone: String, val label: String? = null) : W
    data class Glyph(val name: String, val tone: String?) : W
    data class Picture(val url: String, val alt: String) : W
    data class Spark(val values: List<Double>, val tone: String) : W
    data class ChartCard(val kind: ChartKind, val values: List<Double>, val labels: List<String>, val tone: String) : W
    data class GaugeCard(val label: String, val valueText: String, val fraction: Float, val tone: String) : W
    data class HeatGrid(val values: List<Double>, val tone: String) : W
    data class CanvasCard(val scene: MotionScene, val alt: String) : W
    data class ClockCard(val label: String?, val epochMs: Long, val zoneId: String? = null) : W
    data class ShapeCard(val shape: String, val tone: String, val label: String?) : W

    /** Interactive widget controls. */
    data class Tap(val label: String, val key: String, val local: Boolean, val tone: String? = null, val icon: String? = null, val disabled: Boolean = false) : W
    data class IconTap(val icon: String, val label: String, val key: String, val local: Boolean, val tone: String? = null, val disabled: Boolean = false) : W
    data class CheckItem(val label: String, val checked: Boolean, val key: String, val isToggle: Boolean, val disabled: Boolean = false, val placeState: String? = null) : W
    data class StepControl(val label: String, val valueText: String, val key: String, val min: Double?, val max: Double?, val step: Double, val disabled: Boolean = false, val placeState: String? = null) : W
    data class QuickInput(val label: String, val placeholder: String, val key: String, val placeState: String?, val mode: InputMode, val disabled: Boolean = false) : W
    data class PagerDeck(
        val pages: List<W>,
        val key: String,
        val initialIndex: Int = 0,
        val hasBoundIndex: Boolean = false,
        val pageIndices: List<Int> = pages.indices.toList(),
    ) : W

    data class Items(val lines: List<String>, val more: Int) : W
    /** A part the widget can't draw; tapping it opens the block in EchoFlow. */
    data object Open : W

    private const val MAX_LOCAL_ACTION_CHECKS = 32

    fun isLocal(onTap: WValue?): Boolean = isLocalBounded(onTap, intArrayOf(MAX_LOCAL_ACTION_CHECKS))

    private fun isLocalBounded(onTap: WValue?, budget: IntArray): Boolean {
        if (budget[0] <= 0) return false
        budget[0]--
        return when (onTap) {
            is WAction -> onTap.kind in LOCAL_ACTIONS
            is WList -> onTap.items.isNotEmpty() && onTap.items.all { isLocalBounded(it, budget) }
            else -> false
        }
    }

    /** The widget tree for [root], drawn from [session]'s current state (respecting [sizeClass] density). */
    fun fit(root: WNode, session: Session, sizeClass: WidgetSizeClass = WidgetSizeClass.LARGE): W {
        val maxNodes = when (sizeClass) {
            WidgetSizeClass.SMALL -> 24
            WidgetSizeClass.WIDE, WidgetSizeClass.TALL -> 44
            WidgetSizeClass.LARGE -> MAX_NODES
        }
        val budget = intArrayOf(maxNodes)
        return node(root, session, session.ctx.formatter, budget, sizeClass) ?: Stack(Dir.COLUMN, emptyList())
    }

    /** Convenience: resolves `widget = ...` if defined on [session], else `root`, and fits it for [sizeClass]. */
    fun fitSession(session: Session, sizeClass: WidgetSizeClass = WidgetSizeClass.LARGE): W? =
        session.widgetRoot()?.let { fit(it, session, sizeClass) }

    private fun shown(n: WNode) = !n.args.containsKey("show") || (n.args["show"] ?: WBool.TRUE).truthy()

    private fun word(v: WValue?): String? = when (v) {
        is WSym -> v.name
        is WStr -> v.v
        else -> null
    }

    private fun node(n: WNode, s: Session, f: Formatter, budget: IntArray, sizeClass: WidgetSizeClass): W? {
        if (!shown(n)) return null
        if (budget[0] <= 0) return Open
        budget[0]--
        fun text(k: String) = n.args[k]?.let { f.auto(it) } ?: ""
        return when (n.type) {
            in STACKS, in AS_COLUMN -> {
                val dir = when (n.type) { "Row" -> Dir.ROW; "Box" -> Dir.BOX; else -> Dir.COLUMN }
                val isTile = n.type == "Card" || n.type == "Surface"
                Stack(dir, children(n.children, s, f, budget, sizeClass), card = isTile)
            }
            "Text", "Markdown" -> Label(
                text("content").replace(Regex("[*_`#]"), "").trim(),
                Style.BODY,
                word(n.args["tone"]),
                ((n.args["maxLines"] as? WNum)?.v?.toInt() ?: if (sizeClass == WidgetSizeClass.SMALL) 2 else MAX_TEXT_LINES)
                    .coerceIn(1, MAX_TEXT_LINES),
            )
            "Title" -> {
                val title = Label(text("content"), Style.TITLE, word(n.args["tone"]))
                val sub = (n.args["subtitle"] as? WStr)?.v
                if (sub == null || sizeClass == WidgetSizeClass.SMALL) title
                else Stack(Dir.COLUMN, listOf(title, Label(sub, Style.CAPTION)))
            }
            "Metric" -> Metric(
                label = text("label"),
                value = PlainText.metricValue(n, f),
                tone = word(n.args["tone"]),
                delta = n.args["delta"]?.let { d -> if (d is WNum) f.applyText(d, word(n.args["deltaFormat"]) ?: "signed") else f.auto(d) },
            )
            "Progress" -> Bar(
                fraction = ((n.args["value"] as? WNum)?.v ?: 0.0).toFloat().coerceIn(0f, 1f),
                tone = word(n.args["tone"]) ?: "primary",
                label = (n.args["label"] as? WStr)?.v,
            )
            "Gauge" -> {
                val v = (n.args["value"] as? WNum)?.v ?: 0.0
                val mn = (n.args["min"] as? WNum)?.v ?: 0.0
                val mx = (n.args["max"] as? WNum)?.v ?: 100.0
                val frac = ((v - mn) / (mx - mn).coerceAtLeast(1e-6)).toFloat().coerceIn(0f, 1f)
                val formatted = f.applyText(WNum.of(v), word(n.args["format"])) + ((n.args["suffix"] as? WStr)?.v ?: "")
                GaugeCard(text("label"), formatted, frac, word(n.args["tone"]) ?: "primary")
            }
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
            in CHART_TYPES -> extractChart(n, f)
            "Heatcal" -> {
                val raw = ((n.args["values"] ?: n.args["data"]) as? WList)?.items ?: emptyList()
                val valKey = word(n.args["value"]) ?: "value"
                val today = s.ctx.formatter.now().atZone(s.ctx.formatter.zone).toLocalDate()
                val startDay = today.minusDays(27)
                var hasAnyDate = false
                val byDay = DoubleArray(28)
                for (item in raw) {
                    if (item is WRec) {
                        val day = when (val dv = item["date"]) {
                            is WDate -> dv.v
                            is WDateTime -> dv.v.atZone(s.ctx.formatter.zone).toLocalDate()
                            is WStr -> runCatching { LocalDate.parse(dv.v.take(10)) }.getOrNull()
                            else -> null
                        }
                        if (day != null) {
                            hasAnyDate = true
                            val offset = ChronoUnit.DAYS.between(startDay, day).toInt()
                            if (offset in 0..27) {
                                val v = (item[valKey] as? WNum)?.v
                                    ?: item.fields.values.filterIsInstance<WNum>().firstOrNull()?.v
                                    ?: 0.0
                                byDay[offset] += v
                            }
                        }
                    }
                }
                val vals = if (hasAnyDate) {
                    byDay.toList()
                } else {
                    raw.takeLast(28).mapNotNull { item ->
                        when (item) {
                            is WNum -> item.v
                            is WRec -> (item[valKey] as? WNum)?.v ?: item.fields.values.filterIsInstance<WNum>().firstOrNull()?.v
                            else -> null
                        }
                    }
                }
                HeatGrid(vals, word(n.args["tone"]) ?: "primary")
            }
            "Canvas" -> {
                val ev = s.evaluator()
                val scene = MotionCompiler.compile(n, f, callFn = { fn, args -> ev.safeCall(fn, args) })
                CanvasCard(scene, text("label").ifBlank { "Canvas" })
            }
            "Clock" -> {
                val zoneName = word(n.args["zone"])
                val zone = zoneName?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: s.ctx.formatter.zone
                val epochMs = when (val tv = n.args["time"]) {
                    is WDateTime -> tv.v.toEpochMilli()
                    is WTime -> s.ctx.formatter.now().atZone(zone).toLocalDate().atTime(tv.v).atZone(zone).toInstant().toEpochMilli()
                    else -> s.ctx.formatter.now().toEpochMilli()
                }
                ClockCard(
                    label = (n.args["label"] as? WStr)?.v,
                    epochMs = epochMs,
                    zoneId = zone.id,
                )
            }
            "Shape" -> ShapeCard(
                shape = word(n.args["kind"]) ?: word(n.args["shape"]) ?: "pill",
                tone = word(n.args["tone"]) ?: "primary",
                label = (n.args["label"] as? WStr)?.v,
            )
            "Button" -> Tap(
                label = text("label"),
                key = n.key,
                local = isLocal(n.args["onTap"]),
                tone = word(n.args["tone"]),
                icon = word(n.args["icon"]),
                disabled = n.args["disabled"]?.truthy() == true,
            )
            "IconButton" -> IconTap(
                icon = word(n.args["icon"]) ?: "bolt",
                label = text("label").ifBlank { word(n.args["icon"]) ?: "Action" },
                key = n.key,
                local = isLocal(n.args["onTap"]),
                tone = word(n.args["tone"]),
                disabled = n.args["disabled"]?.truthy() == true,
            )
            "Check", "Toggle" -> CheckItem(
                label = text("label").ifBlank { n.places["value"]?.state ?: "Toggle" },
                checked = n.args["value"]?.truthy() ?: false,
                key = n.key,
                isToggle = n.type == "Toggle",
                disabled = n.args["disabled"]?.truthy() == true,
                placeState = n.places["value"]?.state,
            )
            "Stepper" -> {
                val v = (n.args["value"] as? WNum)?.v ?: 0.0
                val mn = (n.args["min"] as? WNum)?.v
                val mx = (n.args["max"] as? WNum)?.v
                val step = ((n.args["step"] as? WNum)?.v ?: 1.0).coerceAtLeast(1e-6)
                val suffix = (n.args["suffix"] as? WStr)?.v ?: ""
                StepControl(
                    label = text("label"),
                    valueText = f.applyText(WNum.of(v), word(n.args["format"])) + suffix,
                    key = n.key,
                    min = mn,
                    max = mx,
                    step = step,
                    disabled = n.args["disabled"]?.truthy() == true,
                    placeState = n.places["value"]?.state,
                )
            }
            "TextField", "VoiceInput", "PhotoPick" -> {
                val mode = when (n.type) {
                    "VoiceInput" -> InputMode.VOICE
                    "PhotoPick" -> InputMode.PHOTO
                    else -> InputMode.TEXT
                }
                val rawLbl = text("label")
                val rawPh = (n.args["placeholder"] as? WStr)?.v
                if (n.type == "TextField" && isSecretShaped(rawLbl, rawPh)) {
                    return Open
                }
                val lbl = rawLbl.ifBlank {
                    when (mode) {
                        InputMode.VOICE -> "Speak"
                        InputMode.PHOTO -> "Snap photo"
                        InputMode.TEXT -> "Quick entry"
                    }
                }
                val ph = rawPh ?: lbl
                QuickInput(lbl, ph, n.key, n.places["value"]?.state, mode, disabled = n.args["disabled"]?.truthy() == true)
            }
            "Pager", "Carousel" -> {
                val visible = n.children.take(6).mapIndexedNotNull { origIdx, child ->
                    node(child, s, f, budget, sizeClass)?.let { origIdx to it }
                }
                if (visible.isEmpty()) Open else {
                    val bound = n.type == "Pager" && n.places["index"] != null
                    val origIndices = visible.map { it.first }
                    val rawIdx = (n.args["index"] as? WNum)?.v?.toInt() ?: 0
                    val visiblePos = if (n.type == "Pager") {
                        val exact = origIndices.indexOf(rawIdx)
                        if (exact >= 0) exact else origIndices.indexOfFirst { it >= rawIdx }.takeIf { it >= 0 } ?: visible.lastIndex
                    } else 0
                    PagerDeck(
                        pages = visible.map { it.second },
                        key = n.key,
                        initialIndex = visiblePos,
                        hasBoundIndex = bound,
                        pageIndices = origIndices,
                    )
                }
            }
            "List" -> {
                val limit = if (sizeClass == WidgetSizeClass.SMALL) 3 else MAX_LIST_ITEMS
                val rows = s.rows(n).filter { shown(it) }
                Items(rows.take(limit).map { PlainText.of(it, f).lineSequence().joinToString(" ").trim() }, maxOf(0, rows.size - limit))
            }
            else -> Open
        }
    }

    private fun extractChart(n: WNode, f: Formatter): W {
        val kind = when (n.type) {
            "BarChart" -> ChartKind.BAR
            "AreaChart" -> ChartKind.AREA
            "PieChart", "DonutChart" -> ChartKind.DONUT
            else -> ChartKind.LINE
        }
        val rows = (n.args["data"] as? WList)?.items ?: emptyList()
        val xKey = word(n.args["x"]) ?: word(n.args["label"]) ?: "name"
        val yArg = n.args["y"]
        val yKey = when (yArg) {
            is WList -> yArg.items.firstNotNullOfOrNull { word(it) }
            else -> word(yArg)
        } ?: word(n.args["value"]) ?: "value"
        val values = ArrayList<Double>()
        val labels = ArrayList<String>()
        for (item in rows.take(MAX_SPARK_POINTS)) {
            when (item) {
                is WNum -> if (item.v.isFinite()) { values += item.v; labels += "" }
                is WRec -> {
                    val v = (item[yKey] as? WNum)?.v ?: item.fields.values.filterIsInstance<WNum>().firstOrNull()?.v
                    if (v != null && v.isFinite()) {
                        values += v
                        labels += item.fields[xKey]?.let { f.auto(it) } ?: ""
                    }
                }
                else -> Unit
            }
        }
        if (values.isEmpty()) return Open
        return ChartCard(kind, downsample(values), labels.take(8), word(n.args["tone"]) ?: "primary")
    }

    /** A stack's children: at most [MAX_CHILDREN], with runs of [Open] drawn once. */
    private fun children(kids: List<WNode>, s: Session, f: Formatter, budget: IntArray, sizeClass: WidgetSizeClass): List<W> {
        val maxKids = if (sizeClass == WidgetSizeClass.SMALL) 5 else MAX_CHILDREN
        val out = ArrayList<W>()
        for (k in kids) {
            val w = node(k, s, f, budget, sizeClass) ?: continue
            if (w == Open && out.lastOrNull() == Open) continue
            out += w
        }
        if (out.size <= maxKids) return out
        return out.take(maxKids - 1).let { if (it.last() == Open) it else it + Open }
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

    /** Finds a node by structural key in either the dedicated `widget` tree or the main `root` tree. */
    fun findByKey(s: Session, key: String): WNode? {
        fun walk(n: WNode): WNode? {
            if (n.key == key) return n
            for (c in n.children) walk(c)?.let { return it }
            return null
        }
        s.widgetRoot()?.let { walk(it) }?.let { return it }
        return s.nodes().firstOrNull { it.key == key }
    }
}
