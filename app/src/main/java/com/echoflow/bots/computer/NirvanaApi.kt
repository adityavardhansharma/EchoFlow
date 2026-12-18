package com.echoflow.bots.computer

import com.echoflow.data.HttpClients
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * The slice of the Nirvana Labs API a bot computer needs, called straight from the phone with the
 * person's own key (BYOK — nothing goes through an EchoFlow server).
 *
 * A bot computer is an **Agent Sandbox** (`/v1/sandbox_vms`): one small VM that can be paused and
 * resumed, billed for its disk only while paused. Plain compute VMs can't be stopped, only
 * deleted, so they would bill around the clock. On the Agent Sandbox runs one OpenSandbox
 * container (`/v1/sandboxes`) holding the desktop; its ports are reached through signed URLs.
 */
class NirvanaApi(
    private val apiKey: String,
    private val baseUrl: String = BASE_URL,
    private val client: OkHttpClient = defaultClient,
) {
    class ApiException(val status: Int, val type: String?, message: String) : IOException(message)

    data class Project(val id: String, val name: String)

    data class SandboxVm(
        val id: String,
        val name: String,
        val status: String,
        val powerState: String?,
        val region: String,
        val powersOffAt: String?,
    ) {
        val isRunning get() = status == "ready" && powerState == "running"
        val isPaused get() = powerState == "paused" || powerState == "powered_off"
        val isBusy get() = status in setOf("pending", "creating", "updating", "deleting")
        /** Worth adopting after a reinstall: not on its way out or broken. */
        val isUsable get() = status !in setOf("deleting", "deleted", "failed", "error", "terminated")
    }

    data class Sandbox(val id: String, val state: String, val vmId: String?, val metadata: Map<String, String>)

    data class Operation(val id: String, val status: String, val resourceId: String?, val error: String?)

    // ---- Account ----

    suspend fun projects(): List<Project> = get("/v1/projects").items().map {
        Project(it.getString("id"), it.optString("name"))
    }

    // ---- Agent Sandboxes (the VM) ----

    /** The project's Agent Sandboxes, optionally only those called [name]; follows every page. */
    suspend fun sandboxVms(projectId: String, name: String? = null): List<SandboxVm> {
        val out = mutableListOf<SandboxVm>()
        var cursor: String? = null
        repeat(MAX_PAGES) {
            val query = buildString {
                append("/v1/sandbox_vms?project_id=").append(projectId).append("&limit=100")
                name?.let { append("&name=").append(java.net.URLEncoder.encode(it, "UTF-8")) }
                cursor?.let { append("&cursor=").append(java.net.URLEncoder.encode(it, "UTF-8")) }
            }
            val page = get(query)
            out += page.items().map(::sandboxVm)
            cursor = page.optJSONObject("pagination")?.optString("next_cursor")?.takeIf { it.isNotBlank() && it != "null" }
                ?: return out
        }
        return out
    }

    suspend fun sandboxVm(id: String): SandboxVm = sandboxVm(get("/v1/sandbox_vms/$id"))

    /** Starts creating an Agent Sandbox; returns the operation to wait on. */
    suspend fun createSandboxVm(projectId: String, name: String, region: String, idempotencyKey: String? = null): Operation =
        operation(post("/v1/sandbox_vms", JSONObject().put("project_id", projectId).put("name", name)
            .put("region", region).put("tags", JSONArray().put("echoflow")), idempotencyKey = idempotencyKey))

    suspend fun pause(vmId: String): Operation = operation(post("/v1/sandbox_vms/$vmId/pause", JSONObject()))
    suspend fun resume(vmId: String): Operation = operation(post("/v1/sandbox_vms/$vmId/resume", JSONObject()))
    suspend fun restart(vmId: String): Operation = operation(post("/v1/sandbox_vms/$vmId/restart", JSONObject()))
    suspend fun deleteSandboxVm(vmId: String): Operation = operation(send("DELETE", "/v1/sandbox_vms/$vmId", null))

    /** What an Agent Sandbox costs per hour while running and while paused, from Nirvana's own quote. */
    data class CostQuote(val runningPerHour: Double, val pausedPerHour: Double, val currency: String)

    /** The hourly price, or null when Nirvana can't quote it (the hub then hides the estimate). */
    suspend fun costQuote(projectId: String, region: String): CostQuote? = try {
        costQuote(post("/v1/sandbox_vms/cost", JSONObject().put("project_id", projectId)
            .put("name", "quote").put("region", region)))
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // ---- Operations ----

    suspend fun operation(id: String): Operation = operation(get("/v1/operations/$id"))

    /** Polls [op] until it settles. Throws on failure or when [timeoutMs] passes. */
    suspend fun await(op: Operation, timeoutMs: Long = 6 * 60_000L, onPoll: (Operation) -> Unit = {}): Operation {
        val deadline = System.currentTimeMillis() + timeoutMs
        var current = op
        while (true) {
            onPoll(current)
            when (current.status) {
                "done" -> return current
                "failed", "error", "cancelled" ->
                    throw ApiException(0, "OPERATION_FAILED", current.error ?: "Nirvana reported the operation failed.")
            }
            if (System.currentTimeMillis() > deadline) throw IOException("Nirvana took too long to finish (${op.id}).")
            delay(3_000)
            current = operation(op.id)
        }
    }

    // ---- Sandboxes (the container with the desktop) ----

    /** Every OpenSandbox container the key can see, across pages. */
    suspend fun sandboxes(): List<Sandbox> {
        val out = mutableListOf<Sandbox>()
        for (page in 1..MAX_PAGES) {
            val json = get("/v1/sandboxes?page=$page&pageSize=100")
            out += json.items().map(::sandbox)
            if (json.optJSONObject("pagination")?.optBoolean("hasNextPage", false) != true) break
        }
        return out
    }

    suspend fun sandbox(id: String): Sandbox = sandbox(get("/v1/sandboxes/$id"))

    /**
     * Creates the desktop container. No `timeout`, so it never expires on its own; the entrypoint
     * is a tiny supervisor that (re)starts echod after every resume, since a pause stops all
     * processes but keeps files.
     */
    /**
     * Creates the desktop container on [vmId]. [idempotencyKey] must be new for each desktop (and
     * reused only by retries of the same create): Nirvana replays a key's first result for 24h.
     */
    suspend fun createSandbox(vmId: String, idempotencyKey: String, image: String = IMAGE): Sandbox {
        val body = JSONObject()
            .put("image", JSONObject().put("uri", image))
            .put("entrypoint", JSONArray().put("/bin/sh").put("-c").put(SUPERVISOR))
            .put("resourceLimits", JSONObject().put("cpu", "2").put("memory", "3584Mi"))
            .put("metadata", JSONObject().put("echoflow", "computer"))
            .put("extensions", JSONObject().put("nirvana.sandbox_vm_id", vmId))
        return sandbox(post("/v1/sandboxes", body, idempotencyKey = idempotencyKey))
    }

    suspend fun deleteSandbox(id: String) { send("DELETE", "/v1/sandboxes/$id", null) }

    /**
     * A signed HTTPS base URL for [port] of sandbox [id], valid until [expiresAtEpochSec] (the API
     * caps it at 24h). The signature is the credential — treat the URL as a secret.
     */
    suspend fun endpoint(id: String, port: Int, expiresAtEpochSec: Long): String {
        val raw = get("/v1/sandboxes/$id/endpoints/$port?expires=$expiresAtEpochSec").getString("endpoint")
        return if (raw.startsWith("http")) raw.trimEnd('/') else "https://" + raw.trimEnd('/')
    }

    // ---- Plumbing ----

    private suspend fun get(path: String): JSONObject = send("GET", path, null)

    private suspend fun post(path: String, body: JSONObject, idempotencyKey: String? = null): JSONObject =
        send("POST", path, body, idempotencyKey)

    private suspend fun send(method: String, path: String, body: JSONObject?, idempotencyKey: String? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", "Bearer $apiKey")
                // Nirvana sits behind Cloudflare, which rejects some default library user agents.
                .header("User-Agent", USER_AGENT)
                .apply { idempotencyKey?.let { header("Idempotency-Key", it) } }
                .method(method, body?.toString()?.toRequestBody(JSON) ?: if (method == "POST") "{}".toRequestBody(JSON) else null)
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw apiError(response.code, text)
                if (text.isBlank()) JSONObject() else runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            }
        }

    companion object {
        const val BASE_URL = "https://api.nirvanalabs.io"
        /** Lists are capped here; an account with more pages than this is not one EchoFlow made. */
        private const val MAX_PAGES = 20
        const val IMAGE = "ubuntu:24.04"
        const val USER_AGENT = "EchoFlow-Android/1.0 (bots)"
        const val SUPERVISOR = "while true; do [ -x /opt/echoflow/start.sh ] && /opt/echoflow/start.sh; sleep 20; done"
        val REGIONS = listOf("us-sva-2", "us-wdc-1")
        private val JSON = "application/json".toMediaType()

        private val defaultClient: OkHttpClient by lazy {
            HttpClients.builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        internal fun apiError(code: Int, body: String): ApiException {
            val json = runCatching { JSONObject(body) }.getOrNull()
            // Nirvana's own errors use `type`; the OpenSandbox routes put the type in `code`.
            val type = json?.optString("type")?.takeIf { it.isNotBlank() }
                ?: json?.optString("code")?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
            val message = json?.optString("message")?.takeIf { it.isNotBlank() }
                ?: body.take(200).ifBlank { "HTTP $code" }
            val friendly = when {
                code == 401 -> "Nirvana didn't accept this API key."
                code == 403 && type == "SANDBOX_VMS_NOT_ENABLED" ->
                    "Agent Sandboxes aren't enabled for this Nirvana organization yet."
                code == 403 && body.contains("1010") -> "Nirvana's firewall blocked the request. Try again."
                code == 403 -> "This API key doesn't have permission for that ($message)."
                code == 402 -> "Nirvana billing is blocking new compute. Check your Nirvana account."
                else -> message
            }
            return ApiException(code, type, friendly)
        }

        internal fun sandboxVm(json: JSONObject) = SandboxVm(
            id = json.getString("id"),
            name = json.optString("name"),
            status = json.optString("status"),
            powerState = json.optString("power_state").takeIf { it.isNotBlank() && it != "null" },
            region = json.optString("region"),
            powersOffAt = json.optString("powers_off_at").takeIf { it.isNotBlank() && it != "null" },
        )

        internal fun sandbox(json: JSONObject): Sandbox {
            val metadata = json.optJSONObject("metadata")
            val extensions = json.optJSONObject("extensions")
            return Sandbox(
                id = json.getString("id"),
                state = json.optJSONObject("status")?.optString("state").orEmpty(),
                vmId = extensions?.optString("nirvana.sandbox_vm_id")?.takeIf { it.isNotBlank() },
                metadata = metadata?.keys()?.asSequence()?.associateWith { metadata.optString(it) }.orEmpty(),
            )
        }

        internal fun operation(json: JSONObject) = Operation(
            id = json.getString("id"),
            status = json.optString("status"),
            resourceId = json.optString("resource_id").takeIf { it.isNotBlank() && it != "null" },
            error = json.opt("error")?.takeUnless { it == JSONObject.NULL }?.let {
                (it as? JSONObject)?.optString("message") ?: it.toString()
            },
        )

        private fun JSONObject.items(): List<JSONObject> {
            val items = optJSONArray("items") ?: return emptyList()
            return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
        }

        /** Sums `quantity × unit_price` per hour; only storage keeps billing while paused. */
        internal fun costQuote(json: JSONObject): CostQuote? {
            val dims = json.optJSONArray("usage_dimensions") ?: return null
            var running = 0.0
            var paused = 0.0
            for (i in 0 until dims.length()) {
                val dim = dims.optJSONObject(i) ?: continue
                val hourly = dim.optDouble("quantity", 0.0) * (dim.optString("unit_price").toDoubleOrNull() ?: 0.0)
                running += hourly
                if (dim.optString("dimension").contains("storage")) paused += hourly
            }
            return CostQuote(running, paused, json.optString("currency", "USD"))
        }
    }
}
