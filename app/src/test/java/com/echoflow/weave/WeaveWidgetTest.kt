package com.echoflow.weave

import android.content.Context
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import com.echoflow.data.AppDatabase
import com.echoflow.ui.theme.ForestDark
import com.echoflow.ui.theme.ForestLight
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.runtime.WeaveTool
import com.echoflow.weave.runtime.storage.WeaveLibraryRow
import com.echoflow.weave.widget.WeaveWidget
import com.echoflow.weave.widget.WeaveWidgets
import com.echoflow.weave.widget.WidgetContent
import com.echoflow.weave.widget.WidgetModel
import com.echoflow.weave.widget.WidgetRefresh
import com.echoflow.weave.widget.WidgetTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 07 §6.1: home-screen widgets (05 §16) on the app side: drawing, taps, refresh, consent, removal, theme. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeaveWidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseField = AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }
    private val dao get() = AppDatabase.getDatabase(context).weaveLibraryDao()
    private val MIN = 60_000L

    @Before fun reset() {
        databaseField.set(null, null)
        context.deleteDatabase("local_chat_database")
        WeaveWidgets.prefs(context).edit().clear().commit()
    }

    @After fun close() {
        (databaseField.get(null) as? AppDatabase)?.close()
        databaseField.set(null, null)
        context.deleteDatabase("local_chat_database")
    }

    /** Keeps [source] and pins it as widget [widgetId]; the pin happens at [pinnedAt]. */
    private fun keep(source: String, id: String = "lib1", widgetId: Int = 7, pinnedAt: Long = System.currentTimeMillis()): WeaveLibraryRow = runBlocking {
        val row = WeaveLibraryRow(id, "Water", "water_drop", source, "{}", "{}", null, 0, 0)
        dao.upsert(row)
        WeaveWidgets.prefs(context).edit().putString("pending", id).commit()
        assertEquals(id, WeaveWidgets.libraryIdFor(context, widgetId))
        WeaveWidgets.prefs(context).edit().putLong("anchor:$id", pinnedAt).putLong("last:$id", pinnedAt).commit()
        row
    }

    private fun model(widgetId: Int = 7) = runBlocking { WidgetModel.load(context, widgetId) }

    private fun taps(w: WidgetProfile.W?): List<WidgetProfile.Tap> = when (w) {
        is WidgetProfile.Tap -> listOf(w)
        is WidgetProfile.Stack -> w.children.flatMap { taps(it) }
        else -> emptyList()
    }

    private val TRACKER = "\$n = 3\nroot = Column [Metric(\"Glasses\", \$n), Progress(\$n / 8), Button(\"+1\", onTap: !inc(\$n)), Slider(\$n, min: 0, max: 8)]"

    @Test fun `T-470c the widget draws its title, the profile and Open in EchoFlow`() {
        keep(TRACKER)
        val m = model()
        assertEquals(WidgetModel.Status.READY, m.status)
        runGlanceAppWidgetUnitTest {
            setContext(context)
            provideComposable { WidgetContent(m) }
            onNode(hasText("Water")).assertExists()
            onNode(hasText("Glasses")).assertExists()
            onNode(hasText("3")).assertExists()
            onNode(hasText("+1")).assertExists()
            onNode(hasText("Open in EchoFlow")).assertExists()
        }
    }

    @Test fun `T-472c a widget tap runs its local action and saves the kept block`() = runBlocking {
        keep(TRACKER)
        val tap = taps(model().tree).single()
        assertTrue(tap.local)
        assertTrue(WeaveWidget.tap(context, "lib1", tap.key))
        assertTrue(dao.get("lib1")!!.stateJson, dao.get("lib1")!!.stateJson.contains("\"n\":4"))
        val again = model()
        assertTrue(again.tree.toString(), again.tree.toString().contains("value=4"))
    }

    @Test fun `T-474c a refresh catches up every effects since the pin`() = runBlocking {
        val now = 1_800_000_000_000L
        keep("\$n = 0\nroot = Text(\$n)\non every(15m) -> !inc(\$n)", pinnedAt = now - 40 * MIN)
        assertTrue(WidgetRefresh.refresh(context, "lib1", now, emptyMap()))
        assertTrue(dao.get("lib1")!!.stateJson.contains("\"n\":2"))
        // 10 minutes later: no period has ended
        WidgetRefresh.refresh(context, "lib1", now + 10 * MIN, emptyMap())
        assertTrue(dao.get("lib1")!!.stateJson.contains("\"n\":3"))
    }

    @Test fun `T-475 widget queries run in the background only with consent`() = runBlocking {
        val now = 1_800_000_000_000L
        var calls = 0
        val tool = object : WeaveTool {
            override val name = "web.read"
            override fun consentText(args: WValue) = "read"
            override suspend fun run(args: WValue): WValue { calls++; return WStr("rate $calls") }
        }
        val row = keep("r = query(\"web.read\", {url: \"https://example.com/rate\"}, every: 15m)\nroot = Text(coalesce(r.value, \"none\"))", pinnedAt = now)
        assertEquals(setOf("web.read"), WeaveWidgets.queryTools(row))
        // a query reached only after another answers is still offered at pin time
        val chained = row.copy(source = "s = query(\"web.search\", {q: \"x\"})\np = if(s.value == null, null, query(\"web.read\", {url: \"https://example.com\"}))\nroot = Text(\"x\")")
        assertEquals(setOf("web.search", "web.read"), WeaveWidgets.queryTools(chained))

        WidgetRefresh.refresh(context, "lib1", now, mapOf("web.read" to tool))
        assertEquals("no consent, no request", 0, calls)
        assertEquals(WidgetProfile.Label("none", WidgetProfile.Style.BODY), model().tree)

        WeaveWidgets.setConsent(context, "lib1", setOf("web.read"))
        WidgetRefresh.refresh(context, "lib1", now + MIN, mapOf("web.read" to tool))
        assertEquals(1, calls)
        assertEquals(WidgetProfile.Label("rate 1", WidgetProfile.Style.BODY), model().tree)
        WidgetRefresh.refresh(context, "lib1", now + 6 * MIN, mapOf("web.read" to tool))
        assertEquals("not due yet", 1, calls)
        WidgetRefresh.refresh(context, "lib1", now + 17 * MIN, mapOf("web.read" to tool))
        assertEquals(2, calls)
    }

    @Test fun `T-472d a tap on a button the block has since replaced is dropped`() = runBlocking {
        keep("\$on = true\n\$n = 0\n\$m = 0\nroot = Column [if(\$on, Button(\"A\", onTap: !inc(\$n)), Button(\"B\", onTap: !inc(\$m)))]")
        val tapA = taps(model().tree).single()
        assertEquals("A", tapA.label)
        // the app switches the block to B before the widget redraws
        dao.updateState("lib1", "{\"on\":false,\"n\":0,\"m\":0}", 1)
        assertEquals(false, WeaveWidget.tap(context, "lib1", tapA.key, tapA.label))
        assertTrue(dao.get("lib1")!!.stateJson, dao.get("lib1")!!.stateJson.contains("\"m\":0"))
    }

    @Test fun `T-475b a query that reads another query's result runs after it`() = runBlocking {
        val now = 1_800_000_000_000L
        val reads = ArrayList<String>()
        val search = object : WeaveTool {
            override val name = "web.search"
            override fun consentText(args: WValue) = "search"
            override suspend fun run(args: WValue): WValue = com.echoflow.weave.core.eval.WRec.of(
                "results" to com.echoflow.weave.core.eval.WList(listOf(com.echoflow.weave.core.eval.WRec.of("url" to WStr("https://example.com/new")))))
        }
        val read = object : WeaveTool {
            override val name = "web.read"
            override fun consentText(args: WValue) = "read"
            override suspend fun run(args: WValue): WValue { reads += ((args as com.echoflow.weave.core.eval.WRec)["url"] as WStr).v; return WStr("page") }
        }
        keep("s = query(\"web.search\", {q: \"news\"})\n" +
            "p = query(\"web.read\", {url: coalesce(s.value.results[0].url, \"https://example.com/old\")})\n" +
            "root = Text(coalesce(p.value, \"none\"))", pinnedAt = now)
        WeaveWidgets.setConsent(context, "lib1", setOf("web.search", "web.read"))
        WidgetRefresh.refresh(context, "lib1", now, mapOf("web.search" to search, "web.read" to read))
        assertEquals("the read waited for the search's URL", "https://example.com/new", reads.last())
    }

    @Test fun `T-475c a request's own arguments don't vouch for a URL`() = runBlocking {
        val now = 1_800_000_000_000L
        val reads = ArrayList<String>()
        val search = object : WeaveTool {
            override val name = "web.search"
            override fun consentText(args: WValue) = "search"
            override suspend fun run(args: WValue): WValue = error("offline")
        }
        val read = object : WeaveTool {
            override val name = "web.read"
            override fun consentText(args: WValue) = "read"
            override suspend fun run(args: WValue): WValue { reads += "read"; return WStr("page") }
        }
        // the URL is built from pieces, so it is in neither the source nor any result
        keep("u = \"https://\" + \"evil.example\" + \"/x\"\ns = query(\"web.search\", {q: u})\np = query(\"web.read\", {url: u})\nroot = Text(coalesce(p.value, \"none\"))", pinnedAt = now)
        WeaveWidgets.setConsent(context, "lib1", setOf("web.search", "web.read"))
        WidgetRefresh.refresh(context, "lib1", now, mapOf("web.search" to search, "web.read" to read))
        assertEquals(emptyList<String>(), reads)
    }

    @Test fun `T-472e an open Library block takes a widget's write`() = runBlocking {
        keep(TRACKER)
        val runtime = com.echoflow.weave.runtime.WeaveRuntime(AppDatabase.getDatabase(context), com.echoflow.weave.compose.render.Registry.names)
        try {
            val c = runtime.controller(com.echoflow.weave.runtime.WeaveRuntime.LIBRARY + "lib1", null, 0)
            c.update(TRACKER, true, com.echoflow.weave.core.eval.EvalContext())
            repeat(5) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
            val tap = taps(model().tree).single()
            assertTrue(WeaveWidget.tap(context, "lib1", tap.key, tap.label))
            repeat(5) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
            assertEquals(com.echoflow.weave.core.eval.WNum(4.0), c.session!!.state["n"])
        } finally { runtime.close() }
    }

    @Test fun `T-474d a widget pinned before clocks existed starts its clock`() = runBlocking {
        dao.upsert(WeaveLibraryRow("old", "Old", "widgets", "root = Text(\"x\")", "{}", "{}", null, 0, 0))
        WeaveWidgets.prefs(context).edit().putString("w:12", "old").commit()
        assertEquals("old", WeaveWidgets.libraryIdFor(context, 12))
        assertTrue(WeaveWidgets.prefs(context).contains("anchor:old"))
    }

    @Test fun `T-476 a removed block says so, and removing the widget forgets it`() = runBlocking {
        keep(TRACKER)
        WeaveWidgets.setConsent(context, "lib1", setOf("web.read"))
        assertEquals(7, dao.get("lib1")!!.pinnedWidgetId)
        WeaveWidgets.forget(context, intArrayOf(7))
        assertNull(dao.get("lib1")!!.pinnedWidgetId)
        assertNull(WeaveWidgets.prefs(context).getString("w:7", null))
        assertEquals(emptySet<String>(), WeaveWidgets.consented(context, "lib1"))

        keep(TRACKER, widgetId = 8)
        dao.delete("lib1")
        val m = model(8)
        assertEquals(WidgetModel.Status.REMOVED, m.status)
        runGlanceAppWidgetUnitTest {
            setContext(context)
            provideComposable { WidgetContent(m) }
            onNode(hasText("This block was removed from Made for you")).assertExists()
        }
    }

    @Test fun `T-477 widget colours follow the app palette and light or dark setting`() {
        val light = WidgetTheme.colors(context, "forest", "light")!!
        assertEquals(ForestLight.primary, light.primary.getColor(context))
        val dark = WidgetTheme.colors(context, "forest", "dark")!!
        assertEquals(ForestDark.primary, dark.primary.getColor(context))
        // dynamic colour that follows the system: Glance's own wallpaper colours
        assertNull(WidgetTheme.colors(context, "dynamic", "system"))
        assertNotNull(WidgetTheme.colors(context, "dynamic", "dark"))
    }
}
