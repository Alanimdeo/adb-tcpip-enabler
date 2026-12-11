package dev.imdeo.adb_tcpip.domain

/** 포트 입력 검증 오류 종류 (§3.3). */
enum class PortError {
    EMPTY,
    NON_NUMERIC,
    OUT_OF_RANGE,
}

/** 포트 입력 검증 결과. [Valid]인 경우에만 검증된 [port] 정수를 셸 명령에 사용할 수 있다. */
sealed interface PortValidation {
    data class Valid(val port: Int) : PortValidation
    data class Invalid(val error: PortError) : PortValidation
}

/**
 * 포트 번호 검증 (§3.3, FR-03).
 *
 * 사용자 입력 원본 문자열은 셸에 그대로 넣지 않고, 여기서 검증된 [Int]만 명령에 사용해 명령 주입을 방지한다.
 */
object PortValidator {

    const val DEFAULT_PORT = 5555
    const val MIN_PORT = 1
    const val MAX_PORT = 65535

    fun validate(input: String): PortValidation {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return PortValidation.Invalid(PortError.EMPTY)
        if (trimmed.any { !it.isDigit() }) return PortValidation.Invalid(PortError.NON_NUMERIC)
        // 자리수가 큰 숫자 문자열은 Int로 변환이 실패하므로 범위 오류로 처리한다.
        val value = trimmed.toLongOrNull() ?: return PortValidation.Invalid(PortError.OUT_OF_RANGE)
        if (value < MIN_PORT || value > MAX_PORT) return PortValidation.Invalid(PortError.OUT_OF_RANGE)
        return PortValidation.Valid(value.toInt())
    }

    /** 오류 종류에 대응하는 한국어 안내 문구. */
    fun errorMessage(error: PortError): String = when (error) {
        PortError.EMPTY -> "포트 번호를 입력하세요."
        PortError.NON_NUMERIC -> "숫자만 입력할 수 있습니다."
        PortError.OUT_OF_RANGE -> "1~65535 사이의 포트 번호를 입력하세요."
    }
}
