package dev.imdeo.adb_tcpip.root

/** 루트 확인 결과. [detail]은 화면 안내와 상세 로그에 쓸 수 있는 요약이다. */
data class RootCheckResult(
    val status: RootStatus,
    val result: ShellResult,
) {
    val detail: String
        get() = result.describeFailure() +
            if (result.stderr.isNotBlank()) " / ${result.stderr.trim()}" else ""
}

/**
 * `su -c id`로 루트 권한을 확인한다 (§2, FR-01).
 *
 * 자동 확인은 [AUTO_TIMEOUT_MS], 사용자가 명시적으로 요청한 확인은
 * 루트 관리자 다이얼로그 응답 시간을 고려해 [EXPLICIT_TIMEOUT_MS]를 쓴다.
 */
class RootChecker(
    private val executor: ShellExecutor = RootShellExecutor(),
) {

    suspend fun check(timeoutMs: Long = AUTO_TIMEOUT_MS): RootCheckResult {
        val result = executor.execute(ID_COMMAND, timeoutMs)
        return RootCheckResult(status = RootResultClassifier.classify(result), result = result)
    }

    companion object {
        const val AUTO_TIMEOUT_MS = 10_000L
        const val EXPLICIT_TIMEOUT_MS = 60_000L

        val ID_COMMAND: List<String> = listOf("su", "-c", "id")
    }
}
