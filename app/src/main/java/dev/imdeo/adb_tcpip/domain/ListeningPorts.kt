package dev.imdeo.adb_tcpip.domain

/**
 * `ss -ltn` / `netstat -ltn` 출력에서 특정 포트가 리스닝 중인지 판정한다 (§3.1, FR-05).
 *
 * 로컬 주소 열(4번째 토큰)의 포트 부분만 정확히 일치하는지 비교하므로
 * `15555`를 `5555`로 오인하지 않고, 피어 주소에 같은 포트가 있어도 리스닝으로 보지 않는다.
 */
object ListeningPorts {

    private const val LOCAL_ADDRESS_TOKEN_INDEX = 3

    fun isListening(output: String, port: Int): Boolean {
        val wanted = port.toString()
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val tokens = line.split(WHITESPACE)
            val local = tokens.getOrNull(LOCAL_ADDRESS_TOKEN_INDEX) ?: continue
            // "0.0.0.0:5555", "*:5555", "[::]:5555" 모두 마지막 콜론 뒤가 포트다.
            val localPort = local.substringAfterLast(':')
            if (localPort == wanted) return true
        }
        return false
    }

    private val WHITESPACE = Regex("\\s+")
}
