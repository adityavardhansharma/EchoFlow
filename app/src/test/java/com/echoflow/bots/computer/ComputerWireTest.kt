package com.echoflow.bots.computer

import java.io.ByteArrayInputStream
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Wire formats captured from a live Nirvana sandbox (2026-12-18). */
@RunWith(RobolectricTestRunner::class)
class ComputerWireTest {
    @Test
    fun execdLegacyFramesCollectOutputAndExitCode() {
        val frames = ExecdFrames()
        listOf(
            """{"type":"init","text":"9f05","timestamp":1}""", "",
            """{"type":"stdout","text":"hello\n","timestamp":2}""", "",
            """{"type":"ping","text":"pong","timestamp":3}""",
            """{"type":"stderr","text":"err\n","timestamp":4}""",
            """{"type":"error","timestamp":5,"error":{"ename":"CommandExecError","evalue":"3","traceback":["exit status 3"],"exit_code":3}}""",
        ).forEach { frames.feed(it) }
        val result = frames.result()
        assertTrue(frames.done)
        assertEquals("hello\n", result.stdout)
        assertEquals("err\n", result.stderr)
        assertEquals(3, result.exitCode)
    }

    @Test
    fun execdSseFramesAndSuccess() {
        val frames = ExecdFrames()
        assertEquals("up\n", frames.feed("""data: {"type":"stdout","text":"up\n"}"""))
        frames.feed("""data: {"type":"execution_complete","exit_code":0,"execution_time":1004}""")
        assertTrue(frames.result().ok)
    }

    @Test
    fun mjpegReaderSplitsParts() {
        val a = byteArrayOf(1, 2, 3)
        val b = byteArrayOf(9, 8, 7, 6)
        val stream = ("--echoframe\r\nContent-Type: image/jpeg\r\nContent-Length: 3\r\n\r\n").toByteArray() + a + "\r\n".toByteArray() +
            ("--echoframe\r\nContent-Type: image/jpeg\r\nContent-Length: 4\r\n\r\n").toByteArray() + b + "\r\n".toByteArray()
        val reader = MjpegReader(ByteArrayInputStream(stream))
        assertArrayEquals(a, reader.next())
        assertArrayEquals(b, reader.next())
        assertNull(reader.next())
    }

    @Test
    fun mjpegRejectsAbsurdFrameSizes() {
        for (length in listOf("0", "-5", (MjpegReader.MAX_FRAME_BYTES + 1).toString())) {
            val stream = "--echoframe\r\nContent-Type: image/jpeg\r\nContent-Length: $length\r\n\r\nxx".toByteArray()
            assertThrows(java.io.IOException::class.java) { MjpegReader(ByteArrayInputStream(stream)).next() }
        }
    }

    @Test
    fun execdKeepsOnlyTheTailOfHugeOutput() {
        val frames = ExecdFrames()
        val chunk = "y\n".repeat(50_000)
        repeat(10) { frames.feed(JSONObject().put("type", "stdout").put("text", chunk).toString()) }
        frames.feed("""{"type":"execution_complete"}""")
        val out = frames.result().stdout
        assertEquals(ExecdFrames.MAX_OUTPUT, out.length)
        assertTrue(out.endsWith("y\n"))
    }

    @Test
    fun costQuoteSplitsRunningAndPaused() {
        val quote = NirvanaApi.costQuote(JSONObject(
            """{"usage_dimensions":[
              {"dimension":"sandbox_vm_vcpu","quantity":2,"unit_price":"0.0264"},
              {"dimension":"sandbox_vm_memory_gb","quantity":4,"unit_price":"0.007"},
              {"dimension":"sandbox_vm_storage_gb","quantity":30,"unit_price":"0.00015"},
              {"dimension":"sandbox_vms","quantity":1,"unit_price":"0"}],"currency":"USD"}"""
        ))!!
        assertEquals(0.0853, quote.runningPerHour, 1e-6)
        assertEquals(0.0045, quote.pausedPerHour, 1e-6)
    }

    @Test
    fun apiErrorsReadBothErrorShapes() {
        val paused = NirvanaApi.apiError(409, """{"code":"SANDBOX_VM_PAUSED","message":"Agent Sandbox x is paused"}""")
        assertEquals("SANDBOX_VM_PAUSED", paused.type)
        val missing = NirvanaApi.apiError(400, """{"message":"project_id query parameter is required","type":"PROJECT_ID_NOT_SET_ERROR"}""")
        assertEquals("PROJECT_ID_NOT_SET_ERROR", missing.type)
        assertEquals("Nirvana didn't accept this API key.", NirvanaApi.apiError(401, "").message)
    }

    @Test
    fun sandboxVmStates() {
        val vm = NirvanaApi.sandboxVm(JSONObject(
            """{"id":"c7","name":"echoflow-computer","region":"us-sva-2","status":"ready","power_state":"paused","powers_off_at":"2026-12-18T01:03:04Z"}"""
        ))
        assertTrue(vm.isPaused)
        assertEquals(false, vm.isRunning)
    }
}
