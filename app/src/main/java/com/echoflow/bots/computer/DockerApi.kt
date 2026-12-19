package com.echoflow.bots.computer

import android.util.Base64
import com.echoflow.data.HttpClients
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * The slice of Docker's Sandboxes API (`public-api.docker.com/v0`) a bot computer needs, called
 * from the phone with the person's own Docker account (BYOK). A personal access token is swapped
 * for a short-lived bearer token at Docker Hub, renewed when it runs out.
 *
 * A Cloud sandbox is a Debian VM with root access. Stopping one hibernates it (memory, processes
 * and files kept), so a paused computer wakes with its browsers where they were.
 */
class DockerApi(
    private val user: String,
    private val token: String,
    private val baseUrl: String = BASE_URL,
    private val client: OkHttpClient = defaultClient,
) {
    class ApiException(val status: Int, val code: String?, message: String) : IOException(message)

    data class Sandbox(val id: String, val name: String, val status: String, val ports: Map<Int, String>) {
        val isRunning get() = status == "running"
        val isStopped get() = status == "stopped"
        val isBusy get() = status in setOf("creating", "starting", "stopping", "deleting")
        val isUsable get() = status !in setOf("failed", "deleting")
    }

    data class Output(val stdout: ByteArray, val stderr: ByteArray, val next: String?, val exitCode: Int?)

    /** Swaps the access token for a bearer token; this is also how a key is checked. */
    suspend fun check() { bearer(force = true) }

    suspend fun sandbox(id: String): Sandbox = sandbox(get("/sandboxes/$id"))

    suspend fun sandboxes(name: String): List<Sandbox> {
        val list = get("/sandboxes?filter=" + URLEncoder.encode("display_name=$name", "UTF-8"))
        val items = list.optJSONArray("sandboxes") ?: JSONArray()
        return (0 until items.length()).map { sandbox(items.getJSONObject(it)) }
    }

    suspend fun create(name: String, timeoutSeconds: Int): Sandbox = sandbox(post("/sandboxes", JSONObject()
        .put("display_name", name)
        .put("resources", JSONObject().put("cpus", 2).put("memory_mib", 4096))
        .put("timeout_seconds", timeoutSeconds)
        // When the deadline passes the sandbox hibernates rather than disappearing.
        .put("on_timeout", "stop")
        .put("labels", JSONObject().put("echoflow", "computer"))))

    suspend fun start(id: String) { post("/sandboxes/$id/start", JSONObject()) }
    suspend fun stop(id: String) { post("/sandboxes/$id/stop", JSONObject()) }
    suspend fun delete(id: String) { send("DELETE", "/sandboxes/$id", null) }
    suspend fun renewTimeout(id: String, seconds: Int) { post("/sandboxes/$id/renew-timeout", JSONObject().put("timeout_seconds", seconds)) }

    /** Publishes [port] on a public HTTPS address and returns it. */
    suspend fun publish(id: String, port: Int): String {
        val json = post("/sandboxes/$id/ports", JSONObject().put("number", port))
        return json.optString("url").ifBlank {
            json.optJSONArray("bindings")?.optJSONObject(0)?.optString("url").orEmpty()
        }.trimEnd('/').ifBlank { throw ApiException(0, null, "Docker didn't give the desktop an address.") }
    }

    /** Starts `bash -lc [command]` as root and returns the process id. */
    suspend fun startProcess(id: String, command: String, cwd: String?): String {
        val body = JSONObject()
            .put("cmd", JSONArray().put("bash").put("-lc").put(command))
            .put("user", "root")
        cwd?.let { body.put("working_dir", it) }
        return post("/sandboxes/$id/processes", body).getString("id")
    }

    suspend fun output(id: String, process: String, from: String?, timeoutMs: Long? = null): Output {
        val json = get("/sandboxes/$id/processes/$process/output" + (from?.let { "?resume_from=$it" } ?: ""), timeoutMs)
        val out = java.io.ByteArrayOutputStream()
        val err = java.io.ByteArrayOutputStream()
        val chunks = json.optJSONArray("chunks") ?: JSONArray()
        for (i in 0 until chunks.length()) {
            val chunk = chunks.getJSONObject(i)
            val bytes = Base64.decode(chunk.optString("data"), Base64.DEFAULT)
            if (chunk.optString("stream") == "stderr") err.write(bytes) else out.write(bytes)
        }
        val exit = json.optJSONObject("exited")?.optInt("exit_code", -1)
        return Output(out.toByteArray(), err.toByteArray(), json.optString("next_resume_from").ifBlank { from }, exit)
    }

    suspend fun kill(id: String, process: String) {
        runCatching { post("/sandboxes/$id/processes/$process/signal", JSONObject().put("signal", "kill")) }
    }

    // ---- Plumbing ----

    private val bearerLock = Mutex()

    private suspend fun bearer(force: Boolean = false): String = bearerLock.withLock {
        val key = "$user\u0000$token"
        val cached = tokens[key]
        if (!force && cached != null && cached.second > System.currentTimeMillis() + 60_000) return@withLock cached.first
        val json = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(AUTH_URL).header("User-Agent", NirvanaApi.USER_AGENT)
                .post(JSONObject().put("identifier", user).put("secret", token).toString().toRequestBody(JSON)).build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ApiException(response.code, "auth", if (response.code in 400..499) {
                        "Docker didn't accept that username and access token."
                    } else "Docker Hub sign-in failed (HTTP ${response.code}). Try again.")
                }
                JSONObject(text)
            }
        }
        val access = json.optString("access_token").ifBlank { json.optString("token") }
            .ifBlank { throw ApiException(0, "auth", "Docker Hub didn't return a sign-in token.") }
        // Docker's tokens last minutes; renew a little early rather than read the JWT.
        tokens[key] = access to System.currentTimeMillis() + TOKEN_LIFETIME_MS
        access
    }

    private suspend fun get(path: String, timeoutMs: Long? = null): JSONObject = send("GET", path, null, timeoutMs = timeoutMs)
    private suspend fun post(path: String, body: JSONObject, timeoutMs: Long? = null): JSONObject = send("POST", path, body, timeoutMs = timeoutMs)

    private suspend fun send(method: String, path: String, body: JSONObject?, retried: Boolean = false, timeoutMs: Long? = null): JSONObject {
        val bearer = bearer()
        val (code, text) = withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", "Bearer $bearer")
                .header("User-Agent", NirvanaApi.USER_AGENT)
                .method(method, body?.toString()?.toRequestBody(JSON))
                .build()
            val callClient = if (timeoutMs != null) {
                val ms = timeoutMs.coerceAtLeast(1L)
                client.newBuilder().callTimeout(ms, TimeUnit.MILLISECONDS).readTimeout(ms, TimeUnit.MILLISECONDS).build()
            } else {
                client
            }
            val call = callClient.newCall(request)
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
            try {
                call.execute().use { it.code to it.body?.string().orEmpty() }
            } finally {
                watcher.cancel()
            }
        }
        if (code == 401 && !retried) {
            tokens.remove("$user\u0000$token")
            return send(method, path, body, retried = true, timeoutMs = timeoutMs)
        }
        if (code !in 200..299) throw apiError(code, text)
        return if (text.isBlank()) JSONObject() else runCatching { JSONObject(text) }.getOrElse { JSONObject() }
    }

    companion object {
        const val BASE_URL = "https://public-api.docker.com/v0"
        const val AUTH_URL = "https://hub.docker.com/v2/auth/token"
        private const val TOKEN_LIFETIME_MS = 4 * 60_000L
        private val JSON = "application/json".toMediaType()
        /** Bearer tokens by account, shared by every client made for it. */
        private val tokens = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

        private val defaultClient: OkHttpClient by lazy {
            HttpClients.builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        internal fun apiError(code: Int, body: String): ApiException {
            val error = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
            val type = error?.optString("code")?.takeIf { it.isNotBlank() }
            val reason = error?.optJSONObject("details")?.optString("reason").orEmpty()
            val message = error?.optString("message")?.takeIf { it.isNotBlank() } ?: body.take(200).ifBlank { "HTTP $code" }
            val friendly = when {
                code == 401 -> "Docker didn't accept that username and access token."
                code == 403 -> "Your Docker account can't use Cloud sandboxes yet ($message)."
                code == 404 -> "Your computer was not found on Docker."
                code == 409 && reason == "SANDBOX_NOT_RUNNING" -> "Your computer is still pausing. Try again in a minute."
                code == 429 || reason == "QUOTA_EXCEEDED" -> "Docker's sandbox limit for your account is reached. $message"
                else -> message
            }
            return ApiException(code, type, friendly)
        }

        internal fun sandbox(json: JSONObject): Sandbox {
            val ports = mutableMapOf<Int, String>()
            json.optJSONArray("ports")?.let { list ->
                for (i in 0 until list.length()) {
                    val port = list.getJSONObject(i)
                    val url = port.optString("url").ifBlank { port.optJSONArray("bindings")?.optJSONObject(0)?.optString("url").orEmpty() }
                    if (url.isNotBlank()) ports[port.optInt("number")] = url.trimEnd('/')
                }
            }
            return Sandbox(json.getString("id"), json.optString("display_name"), json.optString("status"), ports)
        }
    }
}
