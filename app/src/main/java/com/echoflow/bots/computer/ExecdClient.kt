package com.echoflow.bots.computer

import com.echoflow.data.HttpClients
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Runs shell commands in the bot computer through OpenSandbox's `execd` (port 44772), reached at a
 * signed endpoint URL — no headers needed, the signature is the credential.
 *
 * `POST {endpoint}/command {"command": ...}` answers with a stream of JSON frames, one per
 * output chunk: `init`, `stdout`, `stderr`, `ping`, then `execution_complete` (exit 0) or `error`
 * carrying the exit code. Older execd builds send bare `JSON\n\n` frames, newer ones SSE
 * `data:` lines; [ExecdFrames] reads both.
 */
class ExecdClient(
    private val endpoint: String,
    private val client: OkHttpClient = defaultClient,
) {
    data class Result(val stdout: String, val stderr: String, val exitCode: Int) {
        val ok get() = exitCode == 0
        /** Output as the bot reads it: stdout, then stderr when there is any, both trimmed to [limit]. */
        fun forModel(limit: Int = 6_000): String = buildString {
            append(stdout.takeLast(limit))
            if (stderr.isNotBlank()) append("\n[stderr]\n").append(stderr.takeLast(limit / 2))
            append("\n[exit code ").append(exitCode).append(']')
        }.trim()
    }

    suspend fun run(
        command: String,
        timeoutMs: Long = 120_000,
        cwd: String? = null,
        onOutput: (String) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        // withContext's scope lets [watcher] (a sibling on another IO thread) cancel the blocking call.
        val body = JSONObject().put("command", command).put("timeout", timeoutMs)
        cwd?.let { body.put("cwd", it) }
        val call = client.newBuilder().readTimeout(timeoutMs + 30_000, TimeUnit.MILLISECONDS).build()
            .newCall(Request.Builder().url("$endpoint/command")
                .header("User-Agent", NirvanaApi.USER_AGENT)
                .post(body.toString().toRequestBody("application/json".toMediaType())).build())
        val parser = ExecdFrames()
        // A cancelled bot run must stop the request, not wait out a long command's read timeout.
        val watcher = launch { try { awaitCancellation() } finally { call.cancel() } }
        try { call.execute().use { response ->
            if (!response.isSuccessful) throw NirvanaApi.apiError(response.code, response.body?.string().orEmpty())
            val source = response.body?.source() ?: throw IOException("execd returned no body")
            while (!source.exhausted()) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                parser.feed(line)?.let(onOutput)
                if (parser.done) break
            }
        } } finally {
            watcher.cancel()
        }
        currentCoroutineContext().ensureActive()
        parser.result()
    }

    companion object {
        const val PORT = 44772
        private val defaultClient: OkHttpClient by lazy {
            HttpClients.builder().connectTimeout(20, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
        }
    }
}

/** Incremental reader for execd's frame stream; see [ExecdClient]. Public for tests. */
class ExecdFrames {
    private val stdout = StringBuilder()
    private val stderr = StringBuilder()
    private var exitCode: Int? = null
    private var errorText: String? = null
    var done = false
        private set

    /** Feeds one line; returns new visible output, if the line carried any. */
    fun feed(rawLine: String): String? {
        val line = rawLine.trim().removePrefix("data:").trim()
        if (line.isEmpty() || !line.startsWith("{")) return null
        val frame = runCatching { JSONObject(line) }.getOrNull() ?: return null
        return when (frame.optString("type")) {
            "stdout" -> frame.optString("text").also { stdout.appendBounded(it) }
            "stderr" -> frame.optString("text").also { stderr.appendBounded(it) }
            "execution_complete" -> {
                exitCode = frame.optInt("exit_code", 0); done = true; null
            }
            "error" -> {
                val error = frame.optJSONObject("error")
                exitCode = error?.optInt("exit_code", -1)?.takeIf { it != 0 } ?: -1
                errorText = error?.let { "${it.optString("ename")}: ${it.optString("evalue")}" }
                done = true
                null
            }
            else -> null
        }
    }

    /** Keeps only the tail: a chatty command (e.g. `yes`) must not grow memory without bound. */
    private fun StringBuilder.appendBounded(text: String) {
        append(text)
        if (length > MAX_OUTPUT) delete(0, length - MAX_OUTPUT)
    }

    fun result(): ExecdClient.Result {
        val code = exitCode ?: -1
        val err = if (code != 0 && stderr.isBlank() && errorText != null && !errorText!!.startsWith("CommandExecError")) {
            errorText!!
        } else stderr.toString()
        return ExecdClient.Result(stdout.toString(), err, code)
    }

    companion object {
        /** Output kept per stream; the bot sees at most a few thousand characters of it anyway. */
        const val MAX_OUTPUT = 256 * 1024
    }
}
