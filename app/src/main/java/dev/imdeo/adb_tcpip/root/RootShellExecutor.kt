package dev.imdeo.adb_tcpip.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 루트 셸 실행 결과. 단계별 exit code와 stdout/stderr를 수집한다 (§2, FR-04). */
data class ShellResult(
    val exitCode: Int?,
    val stdout: String = "",
    val stderr: String = "",
    val timedOut: Boolean = false,
    /** 프로세스 실행 자체가 불가능했을 때의 예외 (`su` 없음 등). null이면 실행은 됐다. */
    val ioError: IOException? = null,
) {
    val succeeded: Boolean get() = !timedOut && ioError == null && exitCode == 0

    fun describeFailure(): String = when {
        timedOut -> "timeout"
        ioError != null -> "io: ${ioError.message ?: ioError.javaClass.simpleName}"
        exitCode != null -> "exit=$exitCode"
        else -> "unknown"
    }
}

/** 셸 실행 추상화. 단위테스트에서 Fake로 대체할 수 있게 인터페이스로 분리한다. */
fun interface ShellExecutor {
    suspend fun execute(command: List<String>, timeoutMs: Long): ShellResult
}

/**
 * 표준 `su -c <command>` 실행 (§2).
 *
 * stdout/stderr를 별도 스레드로 비동기 drain해 파이프가 차서 프로세스가 멈추는 상황을 방지하고,
 * 타임아웃 시 프로세스를 강제 종료한다. 실행은 IO 디스패처에서 수행한다.
 */
class RootShellExecutor : ShellExecutor {

    override suspend fun execute(command: List<String>, timeoutMs: Long): ShellResult =
        withContext(Dispatchers.IO) {
            val process = try {
                ProcessBuilder(command).start()
            } catch (e: IOException) {
                return@withContext ShellResult(exitCode = null, ioError = e)
            } catch (e: Exception) {
                return@withContext ShellResult(exitCode = null, ioError = IOException(e.message ?: "failed to start process", e))
            }

            var stdout = ""
            var stderr = ""
            val stdoutThread = Thread {
                stdout = try {
                    process.inputStream.bufferedReader().readText()
                } catch (e: IOException) {
                    ""
                }
            }
            val stderrThread = Thread {
                stderr = try {
                    process.errorStream.bufferedReader().readText()
                } catch (e: IOException) {
                    ""
                }
            }
            stdoutThread.start()
            stderrThread.start()

            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                try {
                    process.waitFor(1, TimeUnit.SECONDS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                joinQuietly(stdoutThread)
                joinQuietly(stderrThread)
                return@withContext ShellResult(
                    exitCode = null,
                    stdout = stdout,
                    stderr = stderr,
                    timedOut = true,
                )
            }

            val exitCode = process.exitValue()
            joinQuietly(stdoutThread)
            joinQuietly(stderrThread)
            ShellResult(exitCode = exitCode, stdout = stdout, stderr = stderr)
        }

    private fun joinQuietly(thread: Thread) {
        try {
            thread.join(1_000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
