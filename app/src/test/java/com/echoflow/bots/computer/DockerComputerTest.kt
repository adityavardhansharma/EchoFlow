package com.echoflow.bots.computer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockerComputerTest {
    private fun sandbox(status: String) = DockerApi.Sandbox("sbx_1", DockerComputer.NAME, status, emptyMap())

    @Test
    fun sandboxStatesMapToWhatTheComputerPageShows() {
        assertEquals(MachineStatus.Running, DockerComputer.statusOf(sandbox("running")))
        assertEquals(MachineStatus.Paused(), DockerComputer.statusOf(sandbox("stopped")))
        assertEquals(MachineStatus.Busy("Pausing…", pausing = true), DockerComputer.statusOf(sandbox("stopping")))
        assertTrue(DockerComputer.statusOf(sandbox("starting")) is MachineStatus.Busy)
        assertEquals(MachineStatus.Missing, DockerComputer.statusOf(sandbox("deleting")))
        assertEquals(MachineStatus.Broken("failed"), DockerComputer.statusOf(sandbox("failed")))
    }

    @Test
    fun dockerErrorsReadPlainly() {
        assertEquals("Docker didn't accept that username and access token.", DockerApi.apiError(401, "").message)
        val gone = DockerApi.apiError(404, "")
        assertEquals("Your computer was deleted outside EchoFlow. Set it up again to get a fresh one.", ComputerManager.friendly(gone))
    }
}
