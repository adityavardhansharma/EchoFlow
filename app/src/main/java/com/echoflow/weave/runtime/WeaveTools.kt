package com.echoflow.weave.runtime

import android.content.Context
import com.echoflow.data.AppDatabase
import com.echoflow.data.ClientSearchProviders
import com.echoflow.data.GeneratedImageStore
import com.echoflow.data.HttpClients
import com.echoflow.data.ImageGenerationEvent
import com.echoflow.data.ImageGenerationRequest
import com.echoflow.data.OpenRouterImageGenerationEngine
import com.echoflow.data.OpenRouterService
import com.echoflow.data.SettingsRepository
import com.echoflow.data.WebSearchService
import com.echoflow.weave.core.eval.WImage
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.program.AiSchema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Block-safe tools (05 §8.7). Results are data: strings are never parsed as Weave.
 */
object WeaveTools {

    private fun str(args: WValue, vararg keys: String): String {
        val rec = args as? WRec ?: return (args as? WStr)?.v ?: ""
        return keys.firstNotNullOfOrNull { (rec[it] as? WStr)?.v } ?: ""
    }

    /** 01 §6.5 writes `{q: …}`; `query` is accepted too. */
    private fun searchText(args: WValue) = str(args, "q", "query")

    /** `web.search` through the user's configured search provider. */
    fun webSearch(search: suspend (String) -> List<Triple<String, String, String?>>?): WeaveTool = object : WeaveTool {
        override val name = "web.search"
        override fun consentText(args: WValue) = "search the web for \"${searchText(args).take(80)}\""
        override suspend fun run(args: WValue): WValue {
            val results = search(searchText(args)) ?: error("Web search isn't set up")
            // the documented shape is `{results: [{title, url, snippet}]}` (01 §6.5)
            return WRec.of("results" to WList(results.take(8).map { (t, u, s) -> WRec.of("title" to WStr(t), "url" to WStr(u), "snippet" to WStr(s ?: "")) }))
        }
    }

    /**
     * Resolves through the system DNS but refuses any name that resolves to a loopback, private,
     * link-local or otherwise local address. OkHttp asks this for every connection, redirects
     * included, so a public name (or a redirect) can't lead a block to a private host.
     */
    private object PublicOnlyDns : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
            val all = okhttp3.Dns.SYSTEM.lookup(hostname)
            if (all.any { isPrivateAddress(it) }) throw java.net.UnknownHostException("Only public pages")
            return all
        }
    }

    fun isPrivateAddress(a: java.net.InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isAnyLocalAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return true
        val b = a.address
        return when (b.size) {
            4 -> (b[0].toInt() and 0xff) == 100 && (b[1].toInt() and 0xc0) == 64 // 100.64/10 (CGNAT)
            16 -> (b[0].toInt() and 0xfe) == 0xfc // fc00::/7 (unique local)
            else -> false
        }
    }

    private val client by lazy {
        HttpClients.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
            .dns(PublicOnlyDns).followSslRedirects(false).build()
    }

    /**
     * An https resource of at most [maxBytes] (`Model3D`, 04 §10), through the same public-only
     * client as `web.read`. Null on any failure, a private host, or an oversized body.
     */
    private val bytesClient by lazy { client.newBuilder().callTimeout(60, java.util.concurrent.TimeUnit.SECONDS).build() }

    suspend fun fetchBytes(url: String, maxBytes: Long): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            if (!url.startsWith("https://")) return@runCatching null
            val host = url.toHttpUrlOrNull()?.host ?: return@runCatching null
            if (isPrivateHost(host)) return@runCatching null
            // a whole-download deadline (a server can trickle bytes inside each read timeout), and
            // the call is cancelled with the coroutine (the block left composition)
            val call = bytesClient.newCall(Request.Builder().url(url).build())
            kotlinx.coroutines.coroutineScope {
                // a watcher on another IO thread cancels the call the moment this coroutine is
                // cancelled, which unblocks a read in progress (invokeOnCompletion would wait for it)
                val watcher = launch { try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() } }
                try {
                    call.execute().use { r ->
                        val body = r.body
                        if (!r.isSuccessful || body == null || body.contentLength() > maxBytes) return@use null
                        val buf = okio.Buffer()
                        val src = body.source()
                        while (buf.size <= maxBytes && src.read(buf, 8192) != -1L) Unit
                        if (buf.size > maxBytes) null else buf.readByteArray()
                    }
                } finally { watcher.cancel() }
            }
        }.getOrNull()
    }

    /** `web.read`: an https page as plain text (first 20,000 characters). */
    val webRead: WeaveTool = object : WeaveTool {
        override val name = "web.read"
        override fun consentText(args: WValue) = "read ${str(args, "url").take(80)}"
        override suspend fun run(args: WValue): WValue = withContext(Dispatchers.IO) {
            val url = str(args, "url")
            require(url.startsWith("https://")) { "Only https pages" }
            val host = url.toHttpUrlOrNull()?.host ?: error("Not a valid address")
            require(!isPrivateHost(host)) { "Only public pages" }
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                // read at most 2 MB from the stream, so a huge page can't exhaust memory
                val html = r.body?.let { body ->
                    val buf = okio.Buffer()
                    val src = body.source()
                    while (buf.size < MAX_BYTES && src.read(buf, MAX_BYTES - buf.size) != -1L) Unit
                    buf.readString(body.contentType()?.charset() ?: Charsets.UTF_8)
                }.orEmpty()
                val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                val text = html.replace(Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\1>"), " ").replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("&nbsp;"), " ").replace(Regex("&amp;"), "&").replace(Regex("\\s+"), " ").trim().take(20_000)
                WRec.of("title" to WStr(title), "text" to WStr(text), "url" to WStr(url))
            }
        }
    }

    private const val MAX_BYTES = 2_000_000L
    private const val MAX_FETCH_BYTES = 512_000L

    /**
     * `web.fetch`: SSRF-safe public HTTPS GET for JSON/RSS/plain-text feeds (e.g., FX rates,
     * weather APIs, Hacker News, GitHub) so apps and widgets get live data without burning LLM
     * tokens. Returns `{status, url, body, json}`.
     */
    val webFetch: WeaveTool = object : WeaveTool {
        override val name = "web.fetch"
        override fun consentText(args: WValue) = "fetch live data from ${str(args, "url").take(80)}"
        override suspend fun run(args: WValue): WValue = withContext(Dispatchers.IO) {
            val url = str(args, "url")
            require(url.startsWith("https://")) { "Only https URLs" }
            val host = url.toHttpUrlOrNull()?.host ?: error("Not a valid address")
            require(!isPrivateHost(host)) { "Only public pages" }
            val req = Request.Builder().url(url).header("Accept", "application/json, text/plain, */*").build()
            val call = bytesClient.newCall(req)
            kotlinx.coroutines.coroutineScope {
                val watcher = launch { try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() } }
                try {
                    call.execute().use { r ->
                        if (!r.isSuccessful) error("HTTP ${r.code}")
                        val text = r.body?.let { body ->
                            val buf = okio.Buffer()
                            val src = body.source()
                            while (buf.size < MAX_FETCH_BYTES && src.read(buf, MAX_FETCH_BYTES - buf.size) != -1L) Unit
                            buf.readString(body.contentType()?.charset() ?: Charsets.UTF_8)
                        }.orEmpty()
                        val parsedJson = parseJsonValue(text)
                        WRec.of(
                            "status" to WNum.of(r.code),
                            "url" to WStr(url),
                            "body" to WStr(text.take(40_000)),
                            "json" to parsedJson,
                        )
                    }
                } finally { watcher.cancel() }
            }
        }
    }

    /** Parses raw JSON text into a Weave `WRec`/`WList` value, or [WNull] when not JSON. */
    fun parseJsonValue(raw: String): WValue {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return WNull
        val v = AiSchema.parseResponse(trimmed, WRec(LinkedHashMap()))
        return if (v is WRec || v is WList) v else WNull
    }

    /** `image.generate`: generates an image via EchoFlow's configured cloud image model. */
    fun imageGenerate(generate: suspend (prompt: String, aspectRatio: String?) -> String?): WeaveTool = object : WeaveTool {
        override val name = "image.generate"
        override fun consentText(args: WValue) = "generate an image for \"${str(args, "prompt", "q").take(80)}\""
        override suspend fun run(args: WValue): WValue {
            val prompt = str(args, "prompt", "q").trim()
            require(prompt.isNotEmpty()) { "Missing image prompt" }
            val aspect = str(args, "aspect", "aspectRatio").takeIf { it.isNotBlank() }
            val uri = generate(prompt, aspect) ?: error("Image generation isn't configured")
            return WRec.of("url" to WStr(uri), "image" to WImage(uri, 1024, 1024))
        }
    }

    /** Standard tool bundle usable from Chat, Library apps, and background widgets. */
    fun defaultTools(
        context: Context,
        searchOverride: (suspend (String) -> List<Triple<String, String, String?>>?)? = null,
    ): Map<String, WeaveTool> {
        val app = context.applicationContext
        val settings = SettingsRepository(app)
        val searchFn: suspend (String) -> List<Triple<String, String, String?>>? = searchOverride ?: { q ->
            val provider = settings.getWebSearchProviderDirect()
            val key = settings.getSearchApiKeyDirect(provider)
            if (!ClientSearchProviders.isReady(provider, key)) null
            else runCatching { WebSearchService().search(provider, key, q).map { Triple(it.title, it.url, it.snippet) } }.getOrNull()
        }
        return mapOf(
            "web.search" to webSearch(searchFn),
            "web.read" to webRead,
            "web.fetch" to webFetch,
            "image.generate" to imageGenerate { prompt, aspect ->
                val apiKey = settings.getApiKeyDirect()
                if (apiKey.isBlank()) return@imageGenerate null
                val db = AppDatabase.getDatabase(app)
                val modelId = settings.getImageGenModelDirect().takeIf { it.isNotBlank() }
                    ?: return@imageGenerate null
                val engine = OpenRouterImageGenerationEngine(OpenRouterService(app), GeneratedImageStore(app, db.generatedImageDao()))
                val userMsg = com.echoflow.data.ChatMessage(
                    id = java.util.UUID.randomUUID().toString(),
                    chatId = "weave-image",
                    role = "user",
                    content = prompt,
                    createdAt = System.currentTimeMillis(),
                )
                val ev = engine.generate(
                    ImageGenerationRequest(
                        chatId = "weave-image",
                        prompt = prompt,
                        modelId = modelId,
                        apiKey = apiKey,
                        history = listOf(userMsg),
                        aspectRatio = aspect,
                    ),
                ).firstOrNull { it is ImageGenerationEvent.ImageFile } as? ImageGenerationEvent.ImageFile
                ev?.image?.filePath
            },
        )
    }

    /** Loopback, private, link-local and `.local` hosts are never read by a block. */
    fun isPrivateHost(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) return true
        val v4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").find(h)?.groupValues?.drop(1)?.map { it.toInt() }
        if (v4 != null) {
            val (a, b) = v4
            return a == 10 || a == 127 || a == 0 || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 100 && b in 64..127)
        }
        if (h.contains(':')) return h == "::1" || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80") || h.startsWith("::ffff:")
        return false
    }

    /**
     * 01 §6.5: `web.read` only opens a URL that appears in the block's source or in an earlier
     * result. [known] is that text (source, query results and state, as the block holds them).
     */
    fun readAllowed(args: WValue, known: String): Boolean {
        val url = str(args, "url")
        return url.isNotEmpty() && known.contains(url)
    }
}
