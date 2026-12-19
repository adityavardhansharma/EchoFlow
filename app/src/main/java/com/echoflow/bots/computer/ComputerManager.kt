package com.echoflow.bots.computer

import android.content.Context
import android.util.Base64
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the bot computer is doing, as the Bots hub shows it. */
sealed interface ComputerState {
    /** No computer connected yet. */
    data object NotConnected : ComputerState
    /** Connected, state not read yet (app just started). */
    data object Unknown : ComputerState
    /** A setup, resume or pause in progress; [step] counts toward [ComputerSetup.STEPS]. */
    data class Working(val label: String, val step: Int = 0, val pausing: Boolean = false) : ComputerState
    data object Ready : ComputerState
    data class Paused(val poweredOff: Boolean) : ComputerState
    data class Failed(val message: String) : ComputerState
}

object ComputerSetup {
    /** The steps a first-time setup walks through, shown as a checklist. */
    val STEPS = listOf("Checking your key", "Creating your computer", "Starting the desktop", "Installing Chrome and tools", "Ready")
}

/** A ready computer: the clients a bot uses, valid until the endpoints expire. */
data class ComputerSession(val shell: ComputerShell, val desktop: EchodClient) {
    companion object {
        /** Where bots work on the computer, whichever cloud it's on. */
        const val WORKSPACE = "/root/workspace"
    }
}

/**
 * Owns the person's bot computer on whichever cloud they connected ([ComputerProvider]): one
 * machine with one desktop that every bot shares (each on its own display). Process-wide: the Bots
 * hub, every bot run and the idle worker see the same state, and one [mutex] serialises lifecycle
 * changes so a resume and a pause can never race.
 */
class ComputerManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    val store = ComputerStore(appContext)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<ComputerState>(if (store.isConnected) ComputerState.Unknown else ComputerState.NotConnected)
    val state: StateFlow<ComputerState> = _state.asStateFlow()

    /** Bot runs in flight; the idle pause waits for them. */
    private val runs = AtomicInteger(0)
    val activeRuns: Int get() = runs.get()

    /** The cloud the computer runs on, or null before one is connected. */
    fun provider(): ComputerProvider? = when (store.kind) {
        ComputerKind.Nirvana -> NirvanaComputer(store)
        ComputerKind.Docker -> DockerComputer(store)
        null -> null
    }

    private fun requireProvider(): ComputerProvider =
        provider()?.takeIf { store.isConnected } ?: throw IllegalStateException("Connect a computer in Bots → Computer first.")

    /** Validates a Nirvana [apiKey], remembers it, and sets the computer up end to end. */
    suspend fun connect(apiKey: String, region: String = NirvanaApi.REGIONS.first()) = connectWith(ComputerKind.Nirvana) {
        val key = apiKey.trim()
        val project = NirvanaComputer.check(key)
        val same = store.kind == ComputerKind.Nirvana && store.apiKey == key && store.projectId == project.id
        if (!same) leaveCurrent()
        store.kind = ComputerKind.Nirvana
        store.apiKey = key
        store.projectId = project.id
        store.region = region
        NirvanaApi(key).costQuote(project.id, region)?.let {
            store.runningPerHour = it.runningPerHour.toFloat(); store.pausedPerHour = it.pausedPerHour.toFloat()
        }
    }

    /** Validates a Docker account ([user] and a personal access [token]), remembers it, and sets the computer up. */
    suspend fun connectDocker(user: String, token: String) = connectWith(ComputerKind.Docker) {
        val name = user.trim()
        val secret = token.trim()
        DockerComputer.check(name, secret)
        val same = store.kind == ComputerKind.Docker && store.dockerUser.equals(name, ignoreCase = true) && store.dockerToken == secret
        if (!same) leaveCurrent()
        store.kind = ComputerKind.Docker
        store.dockerUser = name
        store.dockerToken = secret
    }

    /** Checks and saves a provider's credentials ([save]), then sets the computer up. */
    private suspend fun connectWith(kind: ComputerKind, save: suspend () -> Unit) = mutex.withLock {
        try {
            _state.value = ComputerState.Working(ComputerSetup.STEPS[0], 0)
            save()
            check(store.kind == kind)
            provisionLocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
        }
    }

    /**
     * Forgets the current computer before switching key or cloud. A computer left running would
     * keep billing unseen once we forget it, so it's asked to pause on the way out (it stays in
     * that account to resume or delete).
     */
    private suspend fun leaveCurrent() {
        provider()?.takeIf { store.isConnected }?.let { old ->
            try {
                old.pause(wait = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Already paused, deleted, or the old key was revoked: nothing to stop.
            }
        }
        store.clearAll()
    }

    /** Reads the computer's real state (the Bots hub calls this when it opens). */
    fun refresh() {
        if (!store.isConnected) { _state.value = ComputerState.NotConnected; return }
        if (mutex.isLocked) return
        scope.launch {
            mutex.withLock {
                try {
                    val status = requireProvider().status()
                    _state.value = when (status) {
                        MachineStatus.Missing -> missing()
                        is MachineStatus.Paused -> ComputerState.Paused(status.poweredOff)
                        MachineStatus.Running -> ComputerState.Ready
                        is MachineStatus.Busy -> ComputerState.Working(status.label, 2, pausing = status.pausing)
                        is MachineStatus.Broken -> ComputerState.Failed("Your computer is in state “${status.state}”.")
                    }
                    // Mid-change: look again until it settles, so the hub doesn't sit on the
                    // progress page with pause and delete hidden.
                    if (status is MachineStatus.Busy) scope.launch { delay(5_000); if (_state.value is ComputerState.Working) refresh() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Offline: keep whatever the hub showed last rather than flashing an error.
                    if (_state.value is ComputerState.Unknown || e is NirvanaApi.ApiException) fail(e)
                }
            }
        }
    }

    /** The machine is gone (deleted in the provider's dashboard, or never finished): say so plainly. */
    private fun missing(): ComputerState {
        val hadOne = store.installedVersion > 0 || store.machineGone
        provider()?.forgetMachine()
        store.installedVersion = 0
        store.machineGone = hadOne
        return ComputerState.Failed(
            if (hadOne) "Your computer was deleted outside EchoFlow. Set it up again to get a fresh one."
            else "Your computer isn't set up yet.",
        )
    }

    /**
     * Returns a working session, resuming or repairing the computer first when needed. Bots
     * call this before every task, so a paused computer simply wakes up when there's work.
     */
    suspend fun session(): ComputerSession = mutex.withLock {
        requireProvider()
        val idleMs = System.currentTimeMillis() - store.lastUsedAt
        touch()
        val cached = cachedSession()
        // The computer may have been paused or deleted outside the app (the provider's dashboard,
        // another device), so a session unused for a while is checked before it is handed out.
        if (_state.value is ComputerState.Ready && cached != null && (idleMs < 120_000 || cached.desktop.healthy())) {
            return@withLock cached
        }
        try {
            provisionLocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e); throw e
        }
        cachedSession() ?: throw IllegalStateException("The computer started but its endpoints aren't available.")
    }

    /** The current session when the computer is already running, without waking it (for the live view). */
    fun peekSession(): ComputerSession? = if (_state.value is ComputerState.Ready) cachedSession() else null

    /**
     * Like [peekSession], but renews endpoints that are about to expire, so a live view left open
     * for a day keeps working. Never wakes a paused computer.
     */
    suspend fun liveSession(): ComputerSession? {
        if (_state.value !is ComputerState.Ready) return null
        cachedSession()?.let { return it }
        return mutex.withLock {
            try {
                provider()?.ensureEndpoints(); cachedSession()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    private val inputLocks = java.util.concurrent.ConcurrentHashMap<Int, Mutex>()

    /**
     * A person's input on a bot's screen during a take-over. Inputs for one display run one at a
     * time in the order given (so typed text lands before the Enter after it), and each counts as
     * activity for the idle pause.
     */
    suspend fun act(display: Int, action: org.json.JSONObject) {
        touch()
        val session = liveSession() ?: throw IllegalStateException("The computer isn't running.")
        inputLocks.getOrPut(display) { Mutex() }.withLock { session.desktop.act(display, action) }
    }

    suspend fun pause() = mutex.withLock { pauseLocked() }

    private suspend fun pauseLocked() {
        val provider = provider() ?: return
        try {
            _state.value = ComputerState.Working("Pausing…", pausing = true)
            if (provider.pause(wait = true)) _state.value = ComputerState.Paused(poweredOff = false)
            else _state.value = missing()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
        }
    }

    suspend fun resume() {
        try {
            session()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The state already shows the failure.
        }
    }

    /**
     * Forgets the key. With [deleteComputer] the computer (and its disk) is deleted first;
     * otherwise it is paused, since nothing here will pause it once the key is gone.
     * Returns false when that failed — the key is then kept so the person can try again.
     */
    suspend fun disconnect(deleteComputer: Boolean): Boolean = mutex.withLock {
        try {
            val provider = provider()?.takeIf { store.isConnected }
            if (provider != null) {
                if (deleteComputer) {
                    _state.value = ComputerState.Working("Deleting your computer…", pausing = true)
                    provider.delete()
                } else {
                    _state.value = ComputerState.Working("Pausing your computer…", pausing = true)
                    if (provider.status() == MachineStatus.Running) provider.pause(wait = true)
                }
            }
            store.clearAll()
            WorkManager.getInstance(appContext).cancelUniqueWork(ComputerIdleWorker.NAME)
            _state.value = ComputerState.NotConnected
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
            false
        }
    }

    fun setAutoPause(minutes: Int) {
        store.autoPauseMinutes = minutes
        if (minutes > 0) scheduleIdlePause() else WorkManager.getInstance(appContext).cancelUniqueWork(ComputerIdleWorker.NAME)
    }

    /** Marks bot activity, pushing the idle pause back. */
    fun touch() {
        store.lastUsedAt = System.currentTimeMillis()
        scheduleIdlePause()
    }

    fun runStarted() { runs.incrementAndGet(); touch() }
    fun runFinished() { runs.updateAndGet { (it - 1).coerceAtLeast(0) }; touch() }

    /**
     * Called by [ComputerIdleWorker]: pauses when nothing has used the computer for a while.
     * Checked under [mutex], so a bot that grabs a session meanwhile either finishes first or
     * sees the pause and wakes the computer again. Throws on network errors so the worker retries.
     */
    suspend fun pauseIfIdle(): Boolean = mutex.withLock {
        val minutes = store.autoPauseMinutes
        val provider = provider()
        if (minutes <= 0 || activeRuns > 0 || !store.isConnected || provider == null) return@withLock false
        val idleFor = System.currentTimeMillis() - store.lastUsedAt
        if (idleFor < TimeUnit.MINUTES.toMillis(minutes.toLong()) - 30_000) { scheduleIdlePause(); return@withLock false }
        if (provider.status() != MachineStatus.Running) return@withLock false
        pauseLocked()
        _state.value is ComputerState.Paused
    }

    // ---- Provisioning ----

    private suspend fun provisionLocked() {
        val provider = requireProvider()
        val changed = provider.ensureRunning { label, step -> _state.value = ComputerState.Working(label, step) }
        if (changed) store.installedVersion = 0
        provider.ensureEndpoints()
        val endpoints = provider.endpoints() ?: throw IllegalStateException("The computer started but its endpoints aren't available.")
        val echod = EchodClient(endpoints.desktopUrl, store.token)
        if (store.installedVersion != INSTALL_VERSION || store.token.isBlank() || !waitHealthy(echod, quick = store.installedVersion == INSTALL_VERSION)) {
            _state.value = ComputerState.Working(ComputerSetup.STEPS[3], 3)
            install(endpoints)
        }
        _state.value = ComputerState.Ready
        touch()
    }

    private fun cachedSession(): ComputerSession? {
        if (store.token.isBlank()) return null
        // A setup that failed part-way leaves endpoints and a token but no working desktop.
        if (store.installedVersion != INSTALL_VERSION) return null
        val endpoints = provider()?.endpoints() ?: return null
        return ComputerSession(endpoints.shell, EchodClient(endpoints.desktopUrl, store.token))
    }

    /** Uploads echod and its scripts, then runs the idempotent setup (apt + Chrome on first run). */
    private suspend fun install(endpoints: ComputerEndpoints) {
        if (store.token.isBlank()) store.token = newToken()
        val files = listOf("echod.py", "start.sh", "setup.sh").associateWith { name ->
            appContext.assets.open("computer/$name").use { it.readBytes() }
        }
        val command = buildString {
            append("set -e; mkdir -p /opt/echoflow; ")
            files.forEach { (name, bytes) ->
                append("echo ").append(Base64.encodeToString(bytes, Base64.NO_WRAP)).append(" | base64 -d > /opt/echoflow/").append(name).append("; ")
            }
            append("printf %s '").append(store.token).append("' > /opt/echoflow/token; chmod 600 /opt/echoflow/token; ")
            append("chmod +x /opt/echoflow/*.sh; sh /opt/echoflow/setup.sh")
        }
        val result = endpoints.shell.run(command, timeoutMs = 15 * 60_000L)
        if (!result.stdout.contains("echoflow-setup-ok")) {
            throw IllegalStateException("Setting up the desktop failed: " + (result.stderr.ifBlank { result.stdout }).takeLast(300).trim())
        }
        if (!waitHealthy(EchodClient(endpoints.desktopUrl, store.token), quick = false)) {
            throw IllegalStateException("The desktop was installed but isn't answering yet. Try again in a moment.")
        }
        store.installedVersion = INSTALL_VERSION
        store.machineGone = false
    }

    private suspend fun waitHealthy(echod: EchodClient, quick: Boolean): Boolean {
        // After a resume the supervisor loop restarts echod within ~20s.
        repeat(if (quick) 14 else 10) {
            if (echod.healthy()) return true
            delay(2_500)
        }
        return false
    }

    private fun scheduleIdlePause() {
        val minutes = store.autoPauseMinutes
        if (minutes <= 0 || !store.isConnected) return
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            ComputerIdleWorker.NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ComputerIdleWorker>().setInitialDelay(minutes.toLong(), TimeUnit.MINUTES).build(),
        )
    }

    private fun fail(e: Exception) {
        _state.value = ComputerState.Failed(friendly(e))
    }

    private fun newToken(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    companion object {
        /** Bump when echod or the scripts change, so existing computers get the new files. */
        const val INSTALL_VERSION = 4

        /** An error as the hub shows it: the provider's raw "resource not found" becomes plain words. */
        internal fun friendly(e: Exception): String {
            val message = e.message?.takeIf { it.isNotBlank() } ?: return e.javaClass.simpleName
            // Only the cloud saying the machine itself is gone counts: a setup command failing with
            // "404 Not Found" or "No such file" keeps its real message.
            val notFound = (e is NirvanaApi.ApiException && e.status == 404) || (e is DockerApi.ApiException && e.status == 404) ||
                Regex("\\b(sandbox|sandbox_vm|vm)\\b[^\\n]{0,80}\\b(not found|does not exist)", RegexOption.IGNORE_CASE).containsMatchIn(message)
            return if (notFound) "Your computer was deleted outside EchoFlow. Set it up again to get a fresh one." else message
        }

        @Volatile private var instance: ComputerManager? = null
        fun get(context: Context): ComputerManager = instance ?: synchronized(this) {
            instance ?: ComputerManager(context).also { instance = it }
        }
    }
}
