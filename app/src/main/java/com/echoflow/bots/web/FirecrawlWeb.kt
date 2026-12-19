package com.echoflow.bots.web

import com.echoflow.data.HttpClients
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bots' light web access through Firecrawl (v2): reading a page as text, without a computer.
 * The key is the one in Settings → Web search; Firecrawl also answers without one at a low
 * free rate, so reading pages works out of the box and a key only lifts the limit.
 */
class FirecrawlWeb(
    private val apiKey: () -> String,
    private val client: OkHttpClient = defaultClient,
) {
    class FirecrawlException(val status: Int, message: String) : IOException(message)

    val hasKey: Boolean get() = apiKey().isNotBlank()

    /** Reads [url] as markdown (main content only, ads blocked, an hour-old copy is fine). */
    suspend fun read(url: String): WebPage {
        val body = JSONObject()
            .put("url", url)
            .put("formats", JSONArray().put("markdown"))
            .put("onlyMainContent", true)
            .put("blockAds", true)
            .put("maxAge", 3_600_000)
            .put("timeout", 45_000)
        val data = post("/v2/scrape", body, timeoutMs = 75_000).optJSONObject("data")
            ?: throw FirecrawlException(0, "Firecrawl returned no page.")
        val meta = data.optJSONObject("metadata")
        return WebPage(
            url = meta?.optString("sourceURL")?.takeIf { it.isNotBlank() } ?: url,
            title = meta?.optString("title").orEmpty(),
            markdown = data.optString("markdown"),
            status = meta?.optInt("statusCode", 200) ?: 200,
        )
    }

    internal suspend fun post(path: String, body: JSONObject, timeoutMs: Long): JSONObject = send("POST", path, body, timeoutMs)

    internal suspend fun send(method: String, path: String, body: JSONObject?, timeoutMs: Long): JSONObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(BASE + path).apply {
            apiKey().takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
            method(method, body?.toString()?.toRequestBody(JSON))
        }.build()
        val call = client.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build().newCall(request)
        // A stopped bot run cancels the request instead of waiting out a slow page.
        val watcher = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
        try {
            call.execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!response.isSuccessful || json?.optBoolean("success", true) == false) {
                    throw error(response.code, json?.optString("error").orEmpty(), hasKey)
                }
                json ?: throw FirecrawlException(response.code, "Firecrawl returned an unreadable answer.")
            }
        } finally {
            watcher.cancel()
        }
    }

    companion object {
        const val BASE = "https://api.firecrawl.dev"
        private val JSON = "application/json".toMediaType()
        private val defaultClient: OkHttpClient by lazy {
            HttpClients.builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(330, TimeUnit.SECONDS).build()
        }

        /** Plain-language errors the bot can relay (and act on) as they are. */
        internal fun error(status: Int, message: String, hasKey: Boolean): FirecrawlException = FirecrawlException(status, when (status) {
            401, 403 -> if (hasKey) "Firecrawl refused the key in Settings → Web search. Check it there." else message.ifBlank { "Firecrawl refused the request." }
            402 -> "The Firecrawl account is out of credits. Top up at firecrawl.dev to keep browsing."
            429 -> if (hasKey) "Firecrawl's rate limit was reached. Wait a minute and try again."
                else "Firecrawl's free no-key limit is used up for now. Adding a Firecrawl key in Settings → Web search lifts it."
            408, 504 -> "The page took too long to load."
            else -> message.ifBlank { "Firecrawl failed (HTTP $status)." }
        })
    }
}
