package com.echoflow.bots.computer

import android.util.Base64
import com.echoflow.data.HttpClients
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Talks to echod, the desktop daemon EchoFlow installs in the bot computer (see
 * `assets/computer/echod.py`). Each bot drives its own X display, so [display] is per bot.
 *
 * Nirvana's relay costs about a second per request, so the API is shaped around that:
 * [step] batches actions and returns the next screenshot in one round trip, and [frames] is a
 * single long MJPEG response that pushes a frame whenever the screen changes.
 */
class EchodClient(
    private val endpoint: String,
    private val token: String,
    private val client: OkHttpClient = defaultClient,
) {
    data class Screen(
        val window: String,
        val width: Int,
        val height: Int,
        val cursorX: Int,
        val cursorY: Int,
        val jpeg: ByteArray?,
        val errors: List<String>,
    )

    suspend fun healthy(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url("$endpoint/health").header("User-Agent", NirvanaApi.USER_AGENT).build())
                .execute().use { it.isSuccessful && it.body?.string().orEmpty().contains("\"ok\"") }
        }.getOrDefault(false)
    }

    /**
     * Runs [actions] in order on [display] (stopping at the first failure), waits [settleSeconds]
     * for the page to react, and returns the window title and a screenshot.
     */
    suspend fun step(
        display: Int,
        actions: List<JSONObject>,
        settleSeconds: Double = 0.8,
        screenshot: Boolean = true,
        quality: Int = 60,
    ): Screen {
        val body = JSONObject().put("d", display).put("actions", JSONArray(actions))
            .put("settle", settleSeconds).put("screenshot", screenshot).put("q", quality)
        return screen(post("/step", body))
    }

    suspend fun look(display: Int, quality: Int = 60): Screen = step(display, emptyList(), settleSeconds = 0.0, quality = quality)

    /** One action without a screenshot — for a person tapping in the live view. */
    suspend fun act(display: Int, action: JSONObject) { post("/act", JSONObject(action.toString()).put("d", display)) }

    suspend fun reset(display: Int) { post("/reset", JSONObject().put("d", display)) }

    /**
     * Live frames of [display] as JPEG bytes. Completes when the server ends the stream (it caps
     * each at [maxSeconds]); collectors simply collect again to continue.
     */
    fun frames(display: Int, fps: Int = 5, quality: Int = 50, scale: Double = 0.75, maxSeconds: Int = 300): Flow<ByteArray> =
        callbackFlow {
            val call = streamClient.newCall(
                Request.Builder()
                    .url("$endpoint/stream?d=$display&fps=$fps&q=$quality&s=$scale&max=$maxSeconds")
                    .header("X-Echo-Token", token)
                    .header("User-Agent", NirvanaApi.USER_AGENT)
                    .build()
            )
            val job = launch(Dispatchers.IO) {
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) throw NirvanaApi.apiError(response.code, response.body?.string().orEmpty())
                        val stream = response.body?.byteStream() ?: throw IOException("No live view stream")
                        val reader = MjpegReader(stream)
                        while (isActive) {
                            val frame = reader.next() ?: break
                            trySend(frame)
                        }
                    }
                    close()
                } catch (e: Exception) {
                    close(if (call.isCanceled()) null else e)
                }
            }
            awaitClose { call.cancel(); job.cancel() }
        }.conflate().flowOn(Dispatchers.IO)

    private suspend fun post(path: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(
            Request.Builder().url(endpoint + path)
                .header("X-Echo-Token", token)
                .header("User-Agent", NirvanaApi.USER_AGENT)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        ).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (!response.isSuccessful) {
                throw IOException(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Computer returned HTTP ${response.code}")
            }
            json ?: JSONObject()
        }
    }

    private fun screen(json: JSONObject): Screen {
        val results = json.optJSONArray("results")
        val errors = (0 until (results?.length() ?: 0)).mapNotNull { i ->
            results?.optJSONObject(i)?.takeIf { !it.optBoolean("ok", true) }?.optString("error")
        }
        val cursor = json.optJSONObject("cursor")
        return Screen(
            window = json.optString("window"),
            width = json.optInt("width", WIDTH),
            height = json.optInt("height", HEIGHT),
            cursorX = cursor?.optInt("x") ?: 0,
            cursorY = cursor?.optInt("y") ?: 0,
            jpeg = json.optString("image").takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) },
            errors = errors,
        )
    }

    private val streamClient: OkHttpClient by lazy { client.newBuilder().readTimeout(30, TimeUnit.SECONDS).build() }

    companion object {
        const val PORT = 8080
        const val WIDTH = 1280
        const val HEIGHT = 800

        private val defaultClient: OkHttpClient by lazy {
            HttpClients.builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(150, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        fun action(name: String, vararg fields: Pair<String, Any?>): JSONObject =
            JSONObject().put("action", name).apply { fields.forEach { (k, v) -> if (v != null) put(k, v) } }
    }
}

/**
 * Reads `multipart/x-mixed-replace` JPEG parts: a `--boundary` line, headers including
 * Content-Length, a blank line, then exactly that many bytes. Public for tests.
 */
class MjpegReader(private val input: InputStream) {
    fun next(): ByteArray? {
        var length = -1
        // Skip to the part headers, then read them up to the blank line.
        while (true) {
            val line = readLine() ?: return null
            if (line.isEmpty()) {
                if (length >= 0) break else continue
            }
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                length = line.substring(colon + 1).trim().toIntOrNull()?.takeIf { it in 1..MAX_FRAME_BYTES }
                    ?: throw IOException("Bad live view frame size: ${line.substring(colon + 1).trim()}")
            }
        }
        val frame = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(frame, read, length - read)
            if (n < 0) return null
            read += n
        }
        return frame
    }

    private fun readLine(): String? {
        val out = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.isEmpty()) null else out.toString()
            if (b == '\n'.code) return out.toString().trimEnd('\r')
            out.append(b.toChar())
            if (out.length > 4096) throw IOException("Malformed live view stream")
        }
    }

    companion object {
        const val MAX_FRAME_BYTES = 8 * 1024 * 1024
    }
}
