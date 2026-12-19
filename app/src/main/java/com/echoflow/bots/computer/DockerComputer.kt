package com.echoflow.bots.computer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

/**
 * The bot computer on Docker: one Cloud sandbox (a Debian VM, root access) running the same
 * desktop software as on Nirvana. Commands go through Docker's process API; echod is published on
 * a public HTTPS port and checks its own token. Stopping hibernates the sandbox, so a paused
 * computer keeps its memory and wakes in seconds.
 *
 * Every sandbox has an absolute deadline after which it hibernates itself. It's set a couple of
 * hours ahead and pushed back while bots use the computer, so a phone that goes offline can't leave
 * it running (and billing) for long.
 */
class DockerComputer(private val store: ComputerStore) : ComputerProvider {
    override val kind = ComputerKind.Docker
    override val specs = "Debian 13 · 2 CPU · 4 GB · 20 GB disk"

    private fun api() = DockerApi(store.dockerUser, store.dockerToken)

    override suspend fun status(): MachineStatus {
        val id = store.dockerSandboxId.takeIf { it.isNotBlank() } ?: return MachineStatus.Missing
        val sandbox = find(api(), id) ?: return MachineStatus.Missing
        return statusOf(sandbox)
    }

    override suspend fun ensureRunning(progress: (String, Int) -> Unit): Boolean {
        val api = api()
        var changed = false
        // Reuse ours, adopt one made earlier (e.g. after a reinstall), or make one.
        var sandbox = store.dockerSandboxId.takeIf { it.isNotBlank() }?.let { find(api, it) }
            ?: api.sandboxes(NAME).firstOrNull { it.isUsable }
        if (sandbox == null) {
            progress(ComputerSetup.STEPS[1], 1)
            sandbox = api.create(NAME, DEADLINE_SECONDS)
            changed = true
        }
        if (sandbox.id != store.dockerSandboxId) {
            store.dockerSandboxId = sandbox.id
            store.dockerDesktopUrl = ""
            store.installedVersion = 0
            changed = true
        }
        if (sandbox.status == "stopping") {
            progress("Finishing the last pause…", 2)
            sandbox = waitFor(api, sandbox.id, "stopped", attempts = 90)
        }
        if (sandbox.isStopped) {
            progress("Waking your computer…", 2)
            api.start(sandbox.id)
        }
        if (!sandbox.isRunning) {
            if (sandbox.status in setOf("creating", "starting")) progress(ComputerSetup.STEPS[2], 2)
            sandbox = waitFor(api, sandbox.id, "running", attempts = 90)
        }
        api.renewTimeout(sandbox.id, DEADLINE_SECONDS)
        store.dockerRenewedAt = System.currentTimeMillis()
        sandbox.ports[EchodClient.PORT]?.let { store.dockerDesktopUrl = it }
        return changed
    }

    override suspend fun ensureEndpoints() {
        val id = store.dockerSandboxId.takeIf { it.isNotBlank() } ?: return
        val api = api()
        if (store.dockerDesktopUrl.isBlank()) store.dockerDesktopUrl = api.publish(id, EchodClient.PORT)
        if (renewDue()) {
            api.renewTimeout(id, DEADLINE_SECONDS)
            store.dockerRenewedAt = System.currentTimeMillis()
        }
    }

    override fun endpoints(): ComputerEndpoints? {
        val id = store.dockerSandboxId.takeIf { it.isNotBlank() } ?: return null
        // Past due, the manager goes through ensureRunning, which pushes the deadline back.
        if (store.dockerDesktopUrl.isBlank() || renewDue()) return null
        return ComputerEndpoints(DockerShell(api(), id), store.dockerDesktopUrl)
    }

    private fun renewDue() = System.currentTimeMillis() - store.dockerRenewedAt > RENEW_EVERY_MS

    override suspend fun pause(wait: Boolean): Boolean {
        val id = store.dockerSandboxId.takeIf { it.isNotBlank() } ?: return false
        val api = api()
        val sandbox = find(api, id) ?: return false
        if (sandbox.isRunning) api.stop(id)
        // Hibernating takes Docker a minute or two.
        if (wait && !sandbox.isStopped) waitFor(api, id, "stopped", attempts = 120)
        return true
    }

    override suspend fun delete() {
        val id = store.dockerSandboxId.takeIf { it.isNotBlank() } ?: return
        try {
            api().delete(id)
        } catch (e: DockerApi.ApiException) {
            if (e.status != 404) throw e
        }
    }

    override fun forgetMachine() {
        store.dockerSandboxId = ""; store.dockerDesktopUrl = ""; store.dockerRenewedAt = 0
    }

    private suspend fun find(api: DockerApi, id: String): DockerApi.Sandbox? = try {
        api.sandbox(id)
    } catch (e: DockerApi.ApiException) {
        if (e.status == 404) null else throw e
    }

    private suspend fun waitFor(api: DockerApi, id: String, status: String, attempts: Int): DockerApi.Sandbox {
        repeat(attempts) {
            val sandbox = api.sandbox(id)
            if (sandbox.status == status) return sandbox
            if (sandbox.status == "failed") throw IllegalStateException("Docker reports your computer failed. Delete it and set it up again.")
            delay(2_000)
        }
        throw IllegalStateException("Docker is still busy with your computer. Try again in a minute.")
    }

    companion object {
        const val NAME = "echoflow-computer"
        /** The sandbox hibernates itself this long after it was last used. */
        const val DEADLINE_SECONDS = 2 * 3600
        private const val RENEW_EVERY_MS = 30 * 60_000L

        internal fun statusOf(sandbox: DockerApi.Sandbox): MachineStatus = when (sandbox.status) {
            "running" -> MachineStatus.Running
            "stopped" -> MachineStatus.Paused()
            "stopping" -> MachineStatus.Busy("Pausing…", pausing = true)
            "creating", "starting" -> MachineStatus.Busy("Docker is starting your computer…")
            "deleting" -> MachineStatus.Missing
            else -> MachineStatus.Broken(sandbox.status)
        }

        /** Checks the account can use sandboxes; throws with a readable message otherwise. */
        suspend fun check(user: String, token: String) {
            val api = DockerApi(user, token)
            api.check()
            api.sandboxes(NAME)
        }
    }
}

/**
 * Commands through Docker's process API: start, then read the output as it comes, so long installs
 * aren't cut off by an HTTP timeout and the bot sees progress. A cancelled or timed-out command is
 * killed on the sandbox, not just abandoned.
 */
class DockerShell(private val api: DockerApi, private val sandboxId: String) : ComputerShell {
    override suspend fun run(command: String, timeoutMs: Long, cwd: String?, onOutput: (String) -> Unit): ShellResult {
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val stdoutDecoder = Utf8StreamDecoder()
        val stderrDecoder = Utf8StreamDecoder()
        fun flushStreams() {
            val outTail = stdoutDecoder.finish()
            if (outTail.isNotEmpty()) { stdout.appendTail(outTail); onOutput(outTail) }
            val errTail = stderrDecoder.finish()
            if (errTail.isNotEmpty()) { stderr.appendTail(errTail); onOutput(errTail) }
        }
        var process: String? = null
        var cursor: String? = null
        var wait = 300L
        var finished = false
        try {
            // Keep creation + ID capture cancellation-safe so a stop during startProcess still kills the process.
            process = withContext(NonCancellable) { api.startProcess(sandboxId, command, cwd) }
            coroutineContext.ensureActive()
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) {
                    flushStreams()
                    return ShellResult(stdout.toString(), stderr.toString() + "\n[timed out after ${timeoutMs / 1000}s]", 124)
                }
                val out = try {
                    withTimeoutOrNull(remaining) { api.output(sandboxId, process, cursor, timeoutMs = remaining) }
                } catch (e: java.io.InterruptedIOException) {
                    if (System.currentTimeMillis() >= deadline) null else throw e
                }
                if (out == null) {
                    flushStreams()
                    return ShellResult(stdout.toString(), stderr.toString() + "\n[timed out after ${timeoutMs / 1000}s]", 124)
                }
                cursor = out.next
                val outText = stdoutDecoder.decode(out.stdout)
                val errText = stderrDecoder.decode(out.stderr)
                if (outText.isNotEmpty()) { stdout.appendTail(outText); onOutput(outText) }
                if (errText.isNotEmpty()) { stderr.appendTail(errText); onOutput(errText) }
                if (System.currentTimeMillis() > deadline) {
                    flushStreams()
                    return ShellResult(stdout.toString(), stderr.toString() + "\n[timed out after ${timeoutMs / 1000}s]", 124)
                }
                out.exitCode?.let {
                    finished = true
                    flushStreams()
                    return ShellResult(stdout.toString(), stderr.toString(), it)
                }
                val sleepMs = wait.coerceAtMost((deadline - System.currentTimeMillis()).coerceAtLeast(0L))
                if (sleepMs > 0) delay(sleepMs)
                wait = (wait * 3 / 2).coerceAtMost(2_000)
                if (out.stdout.isNotEmpty() || out.stderr.isNotEmpty()) wait = 300L
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            val id = process
            if (!finished && id != null) withContext(NonCancellable) { api.kill(sandboxId, id) }
        }
    }

    private fun StringBuilder.appendTail(text: String) {
        append(text)
        if (length > ExecdFrames.MAX_OUTPUT) delete(0, length - ExecdFrames.MAX_OUTPUT)
    }
}

/** Incrementally decodes UTF-8 byte chunks without corrupting multi-byte characters split across reads. */
private class Utf8StreamDecoder {
    private val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE)
    private var pending = ByteArray(0)

    fun decode(chunk: ByteArray): String {
        if (chunk.isEmpty()) return ""
        val combined = if (pending.isEmpty()) chunk else pending + chunk
        val input = java.nio.ByteBuffer.wrap(combined)
        val output = java.nio.CharBuffer.allocate(combined.size + 4)
        decoder.decode(input, output, false)
        pending = if (input.hasRemaining()) {
            ByteArray(input.remaining()).also { input.get(it) }
        } else {
            ByteArray(0)
        }
        output.flip()
        return output.toString()
    }

    fun finish(): String {
        val input = java.nio.ByteBuffer.wrap(pending)
        val output = java.nio.CharBuffer.allocate(pending.size + 4)
        decoder.decode(input, output, true)
        decoder.flush(output)
        pending = ByteArray(0)
        output.flip()
        return output.toString()
    }
}
