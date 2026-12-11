package dev.imdeo.adb_tcpip.root

/** 루트 확인 상태 (§2, FR-01). */
enum class RootStatus {
    GRANTED,
    DENIED,
    UNAVAILABLE,
    TIMEOUT,
}

/**
 * `su -c id` 결과 분류 휴리스틱 (§2). 순수 함수라 JVM 단위테스트가 가능하다.
 *
 * - granted: 실행 성공하고 출력에 `uid=0` 포함
 * - denied: `su`는 있으나 exit code가 0이 아니거나 거절 문구가 포함됨
 * - unavailable: `su` 바이너리가 없거나 실행 자체가 불가능함 ([IOException])
 * - timeout: 제한 시간 안에 결과 없음
 */
object RootResultClassifier {

    private val DENIED_PHRASES = listOf(
        "permission denied",
        "not allowed",
        "access denied",
        "denied",
        "su: not found",
        "unable to obtain root",
    )

    fun classify(result: ShellResult): RootStatus {
        if (result.timedOut) return RootStatus.TIMEOUT
        if (result.ioError != null) return RootStatus.UNAVAILABLE

        val combinedOutput = (result.stdout + "\n" + result.stderr).lowercase()
        val hasUidZero = "uid=0" in combinedOutput

        return when {
            result.exitCode == 0 && hasUidZero -> RootStatus.GRANTED
            result.exitCode == 0 -> RootStatus.DENIED
            DENIED_PHRASES.any { it in combinedOutput } -> RootStatus.DENIED
            // 거절 문구가 특정되지 않아도 종료 코드가 0이 아니면 루트 획득 실패로 본다.
            else -> RootStatus.DENIED
        }
    }
}
