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

            // 리더 스레드와 안전하게 주고받기 위해 AtomicReference를 쓴다.
            val stdoutRef = java.util.concurrent.atomic.AtomicReference("")
            val stderrRef = java.util.concurrent.atomic.AtomicReference("")
            val stdoutThread = Thread({
                stdoutRef.set(
                    try {
                        process.inputStream.bufferedReader().readText()
                    } catch (e: IOException) {
                        stdoutRef.get()
                    },
                )
            }, "root-shell-stdout-drain").apply { isDaemon = true }
            val stderrThread = Thread({
                stderrRef.set(
                    try {
                        process.errorStream.bufferedReader().readText()
                    } catch (e: IOException) {
                        stderrRef.get()
                    },
                )
            }, "root-shell-stderr-drain").apply { isDaemon = true }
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
                // 강제 종료 뒤 스트림을 닫아 리더 스레드가 블로킹에서 벗어나게 한 뒤 회수한다.
                closeStreamsQuietly(process)
                joinQuietly(stdoutThread, 2_000)
                joinQuietly(stderrThread, 2_000)
                return@withContext ShellResult(
                    exitCode = null,
                    stdout = stdoutRef.get(),
                    stderr = stderrRef.get(),
                    timedOut = true,
                )
            }

            val exitCode = process.exitValue()
            joinQuietly(stdoutThread, 1_000)
            joinQuietly(stderrThread, 1_000)
            closeStreamsQuietly(process)
            joinQuietly(stdoutThread, 1_000)
            joinQuietly(stderrThread, 1_000)
            ShellResult(exitCode = exitCode, stdout = stdoutRef.get(), stderr = stderrRef.get())
        }

    private fun closeStreamsQuietly(process: Process) {
        try {
            process.inputStream.close()
        } catch (e: Exception) {
            // 이미 닫힌 스트림 등 무시
        }
        try {
            process.errorStream.close()
        } catch (e: Exception) {
            // 이미 닫힌 스트림 등 무시
        }
        try {
            process.outputStream.close()
        } catch (e: Exception) {
            // 이미 닫힌 스트림 등 무시
        }
    }

    private fun joinQuietly(thread: Thread, timeoutMs: Long) {
        try {
            thread.join(timeoutMs)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
