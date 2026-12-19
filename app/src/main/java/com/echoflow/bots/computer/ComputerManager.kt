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
    /** No Nirvana key yet. */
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
data class ComputerSession(val shell: ExecdClient, val desktop: EchodClient)

/**
 * Owns the person's bot computer on Nirvana — one Agent Sandbox VM with one desktop container
 * that every bot shares (each on its own display). Process-wide: the Bots hub, every bot run and
 * the idle worker see the same state, and one [mutex] serialises lifecycle changes so a resume
 * and a pause can never race.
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

    private fun api() = NirvanaApi(store.apiKey)

    /** Validates [apiKey], remembers it, and sets the computer up end to end. */
    suspend fun connect(apiKey: String, region: String = NirvanaApi.REGIONS.first()) = mutex.withLock {
        try {
            _state.value = ComputerState.Working(ComputerSetup.STEPS[0], 0)
            val api = NirvanaApi(apiKey.trim())
            val projects = api.projects()
            val project = projects.firstOrNull { it.name.equals("Default", ignoreCase = true) } ?: projects.firstOrNull()
                ?: throw NirvanaApi.ApiException(0, null, "This key can't see any Nirvana project. Give it access to one.")
            if (store.apiKey != apiKey.trim() || store.projectId != project.id) {
                // A computer made with the old key would keep billing unseen once we forget it,
                // so pause it on the way out (it stays in that Nirvana account to resume or delete).
                if (store.apiKey.isNotBlank() && store.vmId.isNotBlank()) {
                    try {
                        NirvanaApi(store.apiKey).pause(store.vmId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Already paused, deleted, or the old key was revoked: nothing to stop.
                    }
                }
                store.clearAll()
            }
            store.apiKey = apiKey.trim()
            store.projectId = project.id
            store.region = region
            api.costQuote(project.id, region)?.let {
                store.runningPerHour = it.runningPerHour.toFloat(); store.pausedPerHour = it.pausedPerHour.toFloat()
            }
            provisionLocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
        }
    }

    /** Reads the computer's real state (the Bots hub calls this when it opens). */
    fun refresh() {
        if (!store.isConnected) { _state.value = ComputerState.NotConnected; return }
        if (mutex.isLocked) return
        scope.launch {
            mutex.withLock {
                try {
                    val vm = store.vmId.takeIf { it.isNotBlank() }?.let { api().sandboxVm(it) }
                    _state.value = when {
                        vm == null -> ComputerState.Failed("Your computer isn't set up yet.")
                        vm.isPaused -> ComputerState.Paused(vm.powerState == "powered_off")
                        vm.isRunning -> ComputerState.Ready
                        vm.isBusy -> ComputerState.Working("Nirvana is updating your computer…", 2)
                        else -> ComputerState.Failed("Your computer is in state “${vm.status}”.")
                    }
                    // Nirvana is mid-change: look again until it settles, so the hub doesn't sit
                    // on the progress page with pause and delete hidden.
                    if (vm?.isBusy == true) scope.launch { delay(5_000); if (_state.value is ComputerState.Working) refresh() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NirvanaApi.ApiException) {
                    if (e.status == 404) { store.vmId = ""; store.sandboxId = "" }
                    fail(e)
                } catch (e: Exception) {
                    // Offline: keep whatever the hub showed last rather than flashing an error.
                    if (_state.value is ComputerState.Unknown) fail(e)
                }
            }
        }
    }

    /**
     * Returns a working session, resuming or repairing the computer first when needed. Bots
     * call this before every task, so a paused computer simply wakes up when there's work.
     */
    suspend fun session(): ComputerSession = mutex.withLock {
        if (!store.isConnected) throw IllegalStateException("Connect a Nirvana key in Bots → Computer first.")
        val idleMs = System.currentTimeMillis() - store.lastUsedAt
        touch()
        val cached = cachedSession()
        // The computer may have been paused or deleted outside the app (Nirvana dashboard, another
        // device), so a session unused for a while is checked before it is handed out.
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
     * Like [peekSession], but renews the signed endpoints when they're about to expire, so a
     * live view left open for a day keeps working. Never wakes a paused computer.
     */
    suspend fun liveSession(): ComputerSession? {
        if (_state.value !is ComputerState.Ready) return null
        cachedSession()?.let { return it }
        return mutex.withLock {
            try {
                ensureEndpoints(api()); cachedSession()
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
        val vmId = store.vmId.takeIf { it.isNotBlank() } ?: return
        try {
            _state.value = ComputerState.Working("Pausing…", pausing = true)
            val api = api()
            api.await(api.pause(vmId))
            _state.value = ComputerState.Paused(poweredOff = false)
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
     * Forgets the key. With [deleteComputer] the computer (and its disk) is deleted on Nirvana
     * first; otherwise it is paused, since nothing here will pause it once the key is gone.
     * Returns false when that failed — the key is then kept so the person can try again.
     */
    suspend fun disconnect(deleteComputer: Boolean): Boolean = mutex.withLock {
        try {
            if (!deleteComputer && store.vmId.isNotBlank()) {
                _state.value = ComputerState.Working("Pausing your computer…", pausing = true)
                val api = api()
                runCatching { if (api.sandboxVm(store.vmId).isRunning) api.await(api.pause(store.vmId)) }
                    .onFailure { if (it is CancellationException || it !is NirvanaApi.ApiException || it.status != 404) throw it }
            }
            if (deleteComputer && store.vmId.isNotBlank()) {
                _state.value = ComputerState.Working("Deleting your computer…", pausing = true)
                val api = api()
                runCatching {
                    val vm = api.sandboxVm(store.vmId)
                    if (vm.isBusy) delay(5_000)
                    api.await(api.deleteSandboxVm(store.vmId))
                }.onFailure { if (it !is NirvanaApi.ApiException || it.status != 404) throw it }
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
        if (minutes <= 0 || activeRuns > 0 || !store.isConnected || store.vmId.isBlank()) return@withLock false
        val idleFor = System.currentTimeMillis() - store.lastUsedAt
        if (idleFor < TimeUnit.MINUTES.toMillis(minutes.toLong()) - 30_000) { scheduleIdlePause(); return@withLock false }
        val vm = api().sandboxVm(store.vmId)
        if (!vm.isRunning) return@withLock false
        pauseLocked()
        _state.value is ComputerState.Paused
    }

    // ---- Provisioning ----

    private suspend fun provisionLocked() {
        val api = api()
        // 1. The VM: reuse ours, adopt one created earlier (e.g. after a reinstall), or create it.
        var vm = store.vmId.takeIf { it.isNotBlank() }?.let { id ->
            runCatching { api.sandboxVm(id) }.getOrElse { if (it is NirvanaApi.ApiException && it.status == 404) null else throw it }
        } ?: api.sandboxVms(store.projectId, VM_NAME).firstOrNull { it.name == VM_NAME && it.isUsable }
        if (vm == null) {
            _state.value = ComputerState.Working(ComputerSetup.STEPS[1], 1)
            val op = api.createSandboxVm(store.projectId, VM_NAME, store.region, idempotencyKey = "echoflow-${store.projectId}-${newToken().take(12)}")
            store.vmId = op.resourceId.orEmpty()
            store.sandboxId = ""; store.installedVersion = 0; store.clearEndpoints()
            api.await(op)
            vm = api.sandboxVm(store.vmId)
        }
        if (store.vmId != vm.id) {
            // Adopted another VM: nothing cached for the old one applies.
            store.sandboxId = ""; store.installedVersion = 0; store.clearEndpoints()
        }
        store.vmId = vm.id
        if (vm.isBusy) {
            _state.value = ComputerState.Working("Waiting for Nirvana…", 1)
            vm = waitUntilSettled(api, vm.id)
        }
        if (vm.isPaused) {
            _state.value = ComputerState.Working(if (vm.powerState == "powered_off") "Booting your computer…" else "Waking your computer…", 2)
            api.await(api.resume(vm.id))
            store.clearEndpoints()
        }

        // 2. The desktop container.
        var sandbox = store.sandboxId.takeIf { it.isNotBlank() }?.let { id ->
            runCatching { api.sandbox(id) }.getOrElse { if (it is NirvanaApi.ApiException && it.status == 404) null else throw it }
        }?.takeUnless { it.state.equals("Terminated", true) || it.state.equals("Failed", true) }
            ?: api.sandboxes().firstOrNull {
                it.vmId == vm.id && it.metadata["echoflow"] == "computer" &&
                    !it.state.equals("Terminated", true) && !it.state.equals("Failed", true)
            }
        if (sandbox != null && sandbox.id != store.sandboxId) {
            store.installedVersion = 0; store.clearEndpoints()
        }
        if (sandbox == null) {
            _state.value = ComputerState.Working(ComputerSetup.STEPS[2], 2)
            sandbox = api.createSandbox(vm.id, idempotencyKey = "echoflow-${vm.id}-${newToken().take(12)}")
            store.installedVersion = 0
            store.clearEndpoints()
        }
        store.sandboxId = sandbox.id
        var waits = 0
        while (!sandbox!!.state.equals("Running", true)) {
            if (++waits > 60) throw IllegalStateException("The desktop container didn't start (state: ${sandbox!!.state}).")
            delay(2_000)
            sandbox = api.sandbox(sandbox!!.id)
        }

        // 3. Endpoints (signed, ≤24h) and the desktop software.
        ensureEndpoints(api)
        val echod = EchodClient(store.echodUrl, store.token)
        if (store.installedVersion != INSTALL_VERSION || store.token.isBlank() || !waitHealthy(echod, quick = store.installedVersion == INSTALL_VERSION)) {
            _state.value = ComputerState.Working(ComputerSetup.STEPS[3], 3)
            install()
        }
        _state.value = ComputerState.Ready
        touch()
    }

    private suspend fun waitUntilSettled(api: NirvanaApi, id: String): NirvanaApi.SandboxVm {
        repeat(120) {
            val vm = api.sandboxVm(id)
            if (!vm.isBusy) return vm
            delay(3_000)
        }
        throw IllegalStateException("Nirvana is still busy with your computer. Try again in a minute.")
    }

    private suspend fun ensureEndpoints(api: NirvanaApi) {
        val now = System.currentTimeMillis() / 1000
        if (store.execdUrl.isNotBlank() && store.echodUrl.isNotBlank() && store.endpointsExpireAt - now > 3600) return
        val expires = now + 23 * 3600
        store.execdUrl = api.endpoint(store.sandboxId, ExecdClient.PORT, expires)
        store.echodUrl = api.endpoint(store.sandboxId, EchodClient.PORT, expires)
        store.endpointsExpireAt = expires
    }

    private fun cachedSession(): ComputerSession? {
        val now = System.currentTimeMillis() / 1000
        if (store.execdUrl.isBlank() || store.echodUrl.isBlank() || store.token.isBlank() || store.endpointsExpireAt - now < 600) return null
        // A setup that failed part-way leaves endpoints and a token but no working desktop.
        if (store.installedVersion != INSTALL_VERSION) return null
        return ComputerSession(ExecdClient(store.execdUrl), EchodClient(store.echodUrl, store.token))
    }

    /** Uploads echod and its scripts, then runs the idempotent setup (apt + Chrome on first run). */
    private suspend fun install() {
        if (store.token.isBlank()) store.token = newToken()
        val shell = ExecdClient(store.execdUrl)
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
        val result = shell.run(command, timeoutMs = 15 * 60_000L)
        if (!result.stdout.contains("echoflow-setup-ok")) {
            throw IllegalStateException("Setting up the desktop failed: " + (result.stderr.ifBlank { result.stdout }).takeLast(300).trim())
        }
        if (!waitHealthy(EchodClient(store.echodUrl, store.token), quick = false)) {
            throw IllegalStateException("The desktop was installed but isn't answering yet. Try again in a moment.")
        }
        store.installedVersion = INSTALL_VERSION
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
        _state.value = ComputerState.Failed(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
    }

    private fun newToken(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    companion object {
        const val VM_NAME = "echoflow-computer"
        /** Bump when echod or the scripts change, so existing computers get the new files. */
        const val INSTALL_VERSION = 3

        @Volatile private var instance: ComputerManager? = null
        fun get(context: Context): ComputerManager = instance ?: synchronized(this) {
            instance ?: ComputerManager(context).also { instance = it }
        }
    }
}
