package com.echoflow.bots.computer

import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * The bot computer on Nirvana Labs: one Agent Sandbox VM with one desktop container that every
 * bot shares (each on its own display). The shell is OpenSandbox's execd and the desktop is echod,
 * both reached at signed endpoint URLs that last up to a day.
 */
class NirvanaComputer(private val store: ComputerStore) : ComputerProvider {
    override val kind = ComputerKind.Nirvana
    override val specs: String
        get() = "Ubuntu 24.04 · 2 vCPU · 4 GB · 30 GB disk · ${if (store.region == NirvanaApi.REGIONS[1]) "US East" else "US West"}"

    private fun api() = NirvanaApi(store.apiKey)

    override suspend fun status(): MachineStatus {
        val id = store.vmId.takeIf { it.isNotBlank() } ?: return MachineStatus.Missing
        val vm = try {
            api().sandboxVm(id)
        } catch (e: NirvanaApi.ApiException) {
            if (e.status == 404) return MachineStatus.Missing
            throw e
        }
        return when {
            vm.isPaused -> MachineStatus.Paused(vm.powerState == "powered_off")
            vm.isRunning -> MachineStatus.Running
            vm.isBusy -> MachineStatus.Busy("Nirvana is updating your computer…")
            else -> MachineStatus.Broken(vm.status)
        }
    }

    override suspend fun ensureRunning(progress: (String, Int) -> Unit): Boolean {
        val api = api()
        var changed = false
        // 1. The VM: reuse ours, adopt one created earlier (e.g. after a reinstall), or create it.
        var vm = store.vmId.takeIf { it.isNotBlank() }?.let { id ->
            runCatching { api.sandboxVm(id) }.getOrElse { if (it is NirvanaApi.ApiException && it.status == 404) null else throw it }
        } ?: api.sandboxVms(store.projectId, VM_NAME).firstOrNull { it.name == VM_NAME && it.isUsable }
        if (vm == null) {
            progress(ComputerSetup.STEPS[1], 1)
            val op = api.createSandboxVm(store.projectId, VM_NAME, store.region, idempotencyKey = "echoflow-${store.projectId}-${newToken()}")
            store.vmId = op.resourceId.orEmpty()
            store.sandboxId = ""; store.clearEndpoints(); store.installedVersion = 0; changed = true
            api.await(op)
            vm = api.sandboxVm(store.vmId)
        }
        if (store.vmId != vm.id) {
            // Adopted another VM: nothing cached for the old one applies.
            store.sandboxId = ""; store.clearEndpoints(); store.installedVersion = 0; changed = true
        }
        store.vmId = vm.id
        if (vm.isBusy) {
            progress("Waiting for Nirvana…", 1)
            vm = waitUntilSettled(api, vm.id)
        }
        if (vm.isPaused) {
            progress(if (vm.powerState == "powered_off") "Booting your computer…" else "Waking your computer…", 2)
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
            store.clearEndpoints(); store.installedVersion = 0; changed = true
        }
        if (sandbox == null) {
            progress(ComputerSetup.STEPS[2], 2)
            sandbox = api.createSandbox(vm.id, idempotencyKey = "echoflow-${vm.id}-${newToken()}")
            store.clearEndpoints(); store.installedVersion = 0; changed = true
        }
        store.sandboxId = sandbox.id
        var waits = 0
        while (!sandbox!!.state.equals("Running", true)) {
            if (++waits > 60) throw IllegalStateException("The desktop container didn't start (state: ${sandbox!!.state}).")
            delay(2_000)
            sandbox = api.sandbox(sandbox!!.id)
        }
        return changed
    }

    private suspend fun waitUntilSettled(api: NirvanaApi, id: String): NirvanaApi.SandboxVm {
        repeat(120) {
            val vm = api.sandboxVm(id)
            if (!vm.isBusy) return vm
            delay(3_000)
        }
        throw IllegalStateException("Nirvana is still busy with your computer. Try again in a minute.")
    }

    override suspend fun ensureEndpoints() {
        val now = System.currentTimeMillis() / 1000
        if (store.execdUrl.isNotBlank() && store.echodUrl.isNotBlank() && store.endpointsExpireAt - now > 3600) return
        val api = api()
        val expires = now + 23 * 3600
        store.execdUrl = api.endpoint(store.sandboxId, ExecdClient.PORT, expires)
        store.echodUrl = api.endpoint(store.sandboxId, EchodClient.PORT, expires)
        store.endpointsExpireAt = expires
    }

    override fun endpoints(): ComputerEndpoints? {
        val now = System.currentTimeMillis() / 1000
        if (store.execdUrl.isBlank() || store.echodUrl.isBlank() || store.endpointsExpireAt - now < 600) return null
        return ComputerEndpoints(ExecdClient(store.execdUrl), store.echodUrl)
    }

    override suspend fun pause(wait: Boolean): Boolean {
        val vmId = store.vmId.takeIf { it.isNotBlank() } ?: return false
        val api = api()
        return try {
            val op = api.pause(vmId)
            if (wait) api.await(op)
            true
        } catch (e: NirvanaApi.ApiException) {
            if (e.status == 404) false else throw e
        }
    }

    override suspend fun delete() {
        val vmId = store.vmId.takeIf { it.isNotBlank() } ?: return
        val api = api()
        try {
            if (api.sandboxVm(vmId).isBusy) delay(5_000)
            api.await(api.deleteSandboxVm(vmId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: NirvanaApi.ApiException) {
            if (e.status != 404) throw e
        }
    }

    override fun forgetMachine() {
        store.vmId = ""; store.sandboxId = ""; store.clearEndpoints()
    }

    companion object {
        const val VM_NAME = "echoflow-computer"

        /** Checks [apiKey] and picks the project to use; throws with a readable message otherwise. */
        suspend fun check(apiKey: String): NirvanaApi.Project {
            val projects = NirvanaApi(apiKey).projects()
            return projects.firstOrNull { it.name.equals("Default", ignoreCase = true) } ?: projects.firstOrNull()
                ?: throw NirvanaApi.ApiException(0, null, "This key can't see any Nirvana project. Give it access to one.")
        }

        private fun newToken(): String {
            val bytes = ByteArray(9).also { SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(it) }.take(12)
        }
    }
}
