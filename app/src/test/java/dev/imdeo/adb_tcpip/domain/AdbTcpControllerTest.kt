package dev.imdeo.adb_tcpip.domain

import dev.imdeo.adb_tcpip.root.ShellExecutor
import dev.imdeo.adb_tcpip.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbTcpControllerTest {

    private class FakeExecutor(
        private val handler: (String) -> ShellResult,
    ) : ShellExecutor {
        val payloads = mutableListOf<String>()

        override suspend fun execute(command: List<String>, timeoutMs: Long): ShellResult {
            val payload = command.last()
            payloads += payload
            return handler(payload)
        }
    }

    private fun ok(stdout: String = "") = ShellResult(exitCode = 0, stdout = stdout)
    private fun fail(stdout: String = "", stderr: String = "failed") =
        ShellResult(exitCode = 1, stdout = stdout, stderr = stderr)

    private fun ssListening(port: Int) = ok(
        "State Recv-Q Send-Q Local Address:Port Peer Address:Port\n" +
            "LISTEN 0 4096 *:$port *:*\n",
    )

    /** 기본 성공 핸들러. 열기 검증(getprop=포트, running, ss 리스닝)을 통과하는 응답을 돌려준다. */
    private fun openSuccessHandler(overrides: Map<String, ShellResult> = emptyMap()): (String) -> ShellResult = { payload ->
        overrides[payload] ?: when (payload) {
            "getprop service.adb.tcp.port" -> ok("5555\n")
            "getprop persist.adb.tcp.port" -> ok("5555\n")
            "getprop init.svc.adbd" -> ok("running\n")
            "ss -ltn" -> ssListening(5555)
            else -> ok()
        }
    }

    private fun controller(fake: FakeExecutor) =
        AdbTcpController(fake, verifyAttempts = 2, verifyIntervalMs = 0)

    @Test fun `open success without keep clears persist prop`() = runBlocking {
        val fake = FakeExecutor(openSuccessHandler())
        val result = controller(fake).open(5555, keepOnReboot = false)

        assertTrue(result.success)
        assertEquals(5555, result.port)
        assertFalse(result.keepOnRebootAfter)
        assertTrue(fake.payloads.contains("setprop service.adb.tcp.port 5555"))
        // 기존에 켜져 있던 persist가 재부팅 후 포트를 되살리지 않도록 -1로 지운다.
        assertTrue(fake.payloads.contains("setprop persist.adb.tcp.port -1"))
        assertFalse(fake.payloads.contains("setprop persist.adb.tcp.port 5555"))
    }

    @Test fun `open success with keep sets persist prop`() = runBlocking {
        val fake = FakeExecutor(openSuccessHandler())
        val result = controller(fake).open(5555, keepOnReboot = true)

        assertTrue(result.success)
        assertTrue(result.keepOnRebootAfter)
        assertTrue(fake.payloads.contains("setprop persist.adb.tcp.port 5555"))
    }

    @Test fun `stop failure halts before setprop`() = runBlocking {
        val fake = FakeExecutor(openSuccessHandler(mapOf("stop adbd" to fail())))
        val result = controller(fake).open(5555, keepOnReboot = false)

        assertFalse(result.success)
        assertEquals(OperationStep.STOP, result.failedStep)
        assertFalse(fake.payloads.any { it.startsWith("setprop") })
    }

    @Test fun `setprop failure recovers with start adbd`() = runBlocking {
        val fake = FakeExecutor(
            openSuccessHandler(mapOf("setprop service.adb.tcp.port 5555" to fail())),
        )
        val result = controller(fake).open(5555, keepOnReboot = false)

        assertFalse(result.success)
        assertEquals(OperationStep.SET_PROP, result.failedStep)
        // 실패 뒤 복구용 start가 한 번 실행되어야 한다.
        assertEquals("start adbd", fake.payloads.last())
        assertTrue(fake.payloads.count { it == "start adbd" } >= 1)
    }

    @Test fun `verify failure when prop does not match`() = runBlocking {
        val fake = FakeExecutor(
            openSuccessHandler(mapOf("getprop service.adb.tcp.port" to ok("-1\n"))),
        )
        val result = controller(fake).open(5555, keepOnReboot = false)

        assertFalse(result.success)
        assertEquals(OperationStep.VERIFY, result.failedStep)
        assertTrue(result.logs.any { it.command == "getprop service.adb.tcp.port" })
    }

    @Test fun `open succeeds with skipped listening check when ss and netstat missing`() = runBlocking {
        val notFound = ShellResult(exitCode = 127, stderr = "sh: ss: not found\n")
        val fake = FakeExecutor(
            openSuccessHandler(mapOf("ss -ltn" to notFound, "netstat -ltn" to notFound)),
        )
        val result = controller(fake).open(5555, keepOnReboot = false)

        assertTrue(result.success)
        assertTrue(result.listeningCheckSkipped)
    }

    @Test fun `verify failure flags stuck stopped adbd`() = runBlocking {
        val fake = FakeExecutor(
            openSuccessHandler(
                mapOf(
                    "getprop init.svc.adbd" to ok("stopped\n"),
                    "ss -ltn" to ok("State Recv-Q Send-Q Local Address:Port Peer Address:Port\n"),
                ),
            ),
        )
        val result = controller(fake).open(5555, keepOnReboot = false)

        assertFalse(result.success)
        assertEquals(OperationStep.VERIFY, result.failedStep)
        assertTrue(result.adbdStuckStopped)
    }

    @Test fun `close success clears both props and turns keep off`() = runBlocking {
        val fake = FakeExecutor { payload ->
            when (payload) {
                "getprop service.adb.tcp.port" -> ok("-1\n")
                "getprop persist.adb.tcp.port" -> ok("-1\n")
                "getprop init.svc.adbd" -> ok("running\n")
                "ss -ltn" -> ok(
                    "State Recv-Q Send-Q Local Address:Port Peer Address:Port\n" +
                        "LISTEN 0 4096 127.0.0.1:5037 *:*\n",
                )
                else -> ok()
            }
        }
        val result = controller(fake).close(currentPort = 5555)

        assertTrue(result.success)
        assertFalse(result.keepOnRebootAfter)
        assertTrue(fake.payloads.contains("setprop service.adb.tcp.port -1"))
        assertTrue(fake.payloads.contains("setprop persist.adb.tcp.port -1"))
    }

    @Test fun `close verify failure when persist prop remains`() = runBlocking {
        val fake = FakeExecutor { payload ->
            when (payload) {
                "getprop service.adb.tcp.port" -> ok("-1\n")
                "getprop persist.adb.tcp.port" -> ok("5555\n")
                "getprop init.svc.adbd" -> ok("running\n")
                "ss -ltn" -> ok("State Recv-Q Send-Q Local Address:Port Peer Address:Port\n")
                else -> ok()
            }
        }
        val result = controller(fake).close(currentPort = 5555)

        assertFalse(result.success)
        assertEquals(OperationStep.VERIFY, result.failedStep)
    }

    @Test fun `setPersistPort applies port immediately`() = runBlocking {
        val fake = FakeExecutor(openSuccessHandler())
        assertTrue(controller(fake).setPersistPort(5556))
        assertTrue(fake.payloads.contains("setprop persist.adb.tcp.port 5556"))
    }

    @Test fun `clearPersistPort clears persist immediately`() = runBlocking {
        val fake = FakeExecutor(openSuccessHandler())
        assertTrue(controller(fake).clearPersistPort())
        assertTrue(fake.payloads.contains("setprop persist.adb.tcp.port -1"))
    }

    @Test fun `current status parses props`() = runBlocking {
        val fake = FakeExecutor(openSuccessHandler())
        val status = controller(fake).currentStatus()

        assertEquals("5555", status.servicePortRaw)
        assertEquals(5555, status.servicePort)
        assertTrue(status.isPortOpen)
        assertTrue(status.isPersistEnabled)
        assertEquals("running", status.adbdState)
    }
}
