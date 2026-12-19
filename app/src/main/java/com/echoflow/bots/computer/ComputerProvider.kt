package com.echoflow.bots.computer

/** Where the person's bot computer runs. Each is bring-your-own-key: whichever they have a key for. */
enum class ComputerKind(val id: String, val label: String) {
    Nirvana("nirvana", "Nirvana Labs"),
    Docker("docker", "Docker"),
    ;

    companion object {
        fun of(id: String): ComputerKind? = entries.firstOrNull { it.id == id }
    }
}

/** Runs shell commands on the computer, as root, in [ComputerSession.WORKSPACE] unless told otherwise. */
interface ComputerShell {
    suspend fun run(
        command: String,
        timeoutMs: Long = 120_000,
        cwd: String? = null,
        onOutput: (String) -> Unit = {},
    ): ShellResult
}

data class ShellResult(val stdout: String, val stderr: String, val exitCode: Int) {
    val ok get() = exitCode == 0

    /** Output as the bot reads it: stdout, then stderr when there is any, both trimmed to [limit]. */
    fun forModel(limit: Int = 6_000): String = buildString {
        append(stdout.takeLast(limit))
        if (stderr.isNotBlank()) append("\n[stderr]\n").append(stderr.takeLast(limit / 2))
        append("\n[exit code ").append(exitCode).append(']')
    }.trim()
}

/** How the provider sees the machine right now. */
sealed interface MachineStatus {
    /** Nothing there: never made, or deleted outside the app. */
    data object Missing : MachineStatus
    data object Running : MachineStatus
    data class Paused(val poweredOff: Boolean = false) : MachineStatus
    /** The provider is mid-change (creating, pausing, resuming); look again shortly. */
    data class Busy(val label: String, val pausing: Boolean = false) : MachineStatus
    data class Broken(val state: String) : MachineStatus
}

/** The two ways in: a shell for setup and bot commands, and echod's address for the desktop. */
data class ComputerEndpoints(val shell: ComputerShell, val desktopUrl: String)

/**
 * One cloud that can run the bot computer. [ComputerManager] owns the lifecycle around it (one
 * lock, the state the hub shows, installing the desktop software, the idle pause); a provider only
 * knows how to make, wake, reach, pause and delete its own machine.
 */
interface ComputerProvider {
    val kind: ComputerKind

    /** What the person gets, for the Computer page: "Debian · 2 CPU · 4 GB · 20 GB disk". */
    val specs: String

    suspend fun status(): MachineStatus

    /**
     * Makes, adopts, wakes or waits for the machine until it runs, reporting each stage through
     * [progress] (a label and a step of [ComputerSetup.STEPS]). Returns true when the machine is not
     * the one the desktop software was installed on, so it must be installed again.
     */
    suspend fun ensureRunning(progress: (String, Int) -> Unit): Boolean

    /** Renews anything that expires (signed URLs, tokens) so [endpoints] has something to give. */
    suspend fun ensureEndpoints()

    /** The endpoints from what's cached, with no network call; null when missing or about to expire. */
    fun endpoints(): ComputerEndpoints?

    /** Pauses the machine. Returns false if the machine is already gone; otherwise true once paused (or requested). */
    suspend fun pause(wait: Boolean = true): Boolean

    /** Deletes the machine and its disk. Already gone counts as done. */
    suspend fun delete()

    /** Forgets the machine's ids, after it was deleted outside the app. */
    fun forgetMachine()
}
