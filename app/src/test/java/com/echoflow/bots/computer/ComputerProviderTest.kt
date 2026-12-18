package com.echoflow.bots.computer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComputerProviderTest {
    @Test
    fun providersAreFoundByTheirStoredId() {
        assertEquals(ComputerKind.Nirvana, ComputerKind.of("nirvana"))
        assertEquals(ComputerKind.Docker, ComputerKind.of("docker"))
        assertNull(ComputerKind.of(""))
    }

    @Test
    fun aMachineDeletedElsewhereGetsAPlainMessage() {
        val gone = "Your computer was deleted outside EchoFlow. Set it up again to get a fresh one."
        assertEquals(gone, ComputerManager.friendly(NirvanaApi.ApiException(404, null, "resource of type sandbox_vm with id x not found")))
        assertEquals(gone, ComputerManager.friendly(IllegalStateException("sandbox sbx_1 does not exist")))
        assertEquals("Setting up the desktop failed: curl: (22) 404 Not Found",
            ComputerManager.friendly(IllegalStateException("Setting up the desktop failed: curl: (22) 404 Not Found")))
        assertEquals("Out of credits", ComputerManager.friendly(NirvanaApi.ApiException(402, null, "Out of credits")))
    }

    @Test
    fun shellOutputForTheModelEndsWithTheExitCode() {
        assertEquals("hi\n[stderr]\noops\n[exit code 1]", ShellResult("hi", "oops", 1).forModel())
    }
}
