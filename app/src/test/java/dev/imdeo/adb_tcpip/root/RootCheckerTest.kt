package dev.imdeo.adb_tcpip.root

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class RootCheckerTest {

    private class FakeExecutor(private val result: ShellResult) : ShellExecutor {
        var lastCommand: List<String>? = null
        var lastTimeoutMs: Long? = null

        override suspend fun execute(command: List<String>, timeoutMs: Long): ShellResult {
            lastCommand = command
            lastTimeoutMs = timeoutMs
            return result
        }
    }

    @Test fun `granted when su returns uid=0`() = runBlocking {
        val fake = FakeExecutor(ShellResult(exitCode = 0, stdout = "uid=0(root) gid=0(root)\n"))
        val result = RootChecker(fake).check()
        assertEquals(RootStatus.GRANTED, result.status)
        assertEquals(listOf("su", "-c", "id"), fake.lastCommand)
        assertEquals(RootChecker.AUTO_TIMEOUT_MS, fake.lastTimeoutMs)
    }

    @Test fun `explicit timeout is passed through`() = runBlocking {
        val fake = FakeExecutor(ShellResult(exitCode = 0, stdout = "uid=0(root)\n"))
        RootChecker(fake).check(RootChecker.EXPLICIT_TIMEOUT_MS)
        assertEquals(RootChecker.EXPLICIT_TIMEOUT_MS, fake.lastTimeoutMs)
    }

    @Test fun `denied when su rejects`() = runBlocking {
        val fake = FakeExecutor(ShellResult(exitCode = 1, stderr = "Permission denied\n"))
        assertEquals(RootStatus.DENIED, RootChecker(fake).check().status)
    }

    @Test fun `unavailable when su binary missing`() = runBlocking {
        val fake = FakeExecutor(ShellResult(exitCode = null, ioError = IOException("su not found")))
        assertEquals(RootStatus.UNAVAILABLE, RootChecker(fake).check().status)
    }

    @Test fun `timeout when no response in time`() = runBlocking {
        val fake = FakeExecutor(ShellResult(exitCode = null, timedOut = true))
        assertEquals(RootStatus.TIMEOUT, RootChecker(fake).check().status)
    }
}
