package dev.imdeo.adb_tcpip.domain

import dev.imdeo.adb_tcpip.root.ShellExecutor
import dev.imdeo.adb_tcpip.root.ShellResult
import kotlinx.coroutines.delay

/** 열기/닫기 실행 단계. 실패 시 이 단위로 구분해 표시한다 (§3.1). */
enum class OperationStep(val label: String) {
    STOP("중지"),
    SET_PROP("속성 설정"),
    START("시작"),
    VERIFY("검증"),
}

enum class OperationAction { OPEN, CLOSE }

/** 단계별 실행 로그 1건. 실패 시 펼침 로그와 로그 복사에 사용한다. */
data class StepLog(
    val step: OperationStep,
    val command: String,
    val result: ShellResult,
)

/**
 * 열기/닫기 실행 결과.
 *
 * [keepOnRebootAfter]는 결과가 확정된 뒤 토글이 가져야 할 값이다 (닫으면 false).
 * [listeningCheckSkipped]는 `ss`/`netstat`가 모두 없어 리스닝 확인을 생략한 경우다.
 * [adbdStuckStopped]는 OEM 기기에서 `start adbd` 후에도 adbd가 멈춰 있는 경우다.
 */
data class OperationResult(
    val success: Boolean,
    val action: OperationAction,
    val port: Int?,
    val failedStep: OperationStep?,
    val logs: List<StepLog>,
    val keepOnRebootAfter: Boolean,
    val listeningCheckSkipped: Boolean = false,
    val adbdStuckStopped: Boolean = false,
)

/** 현재 adbd 포트 관련 속성 상태. 원본 문자열을 함께 보관해 토글 동기화에 쓴다 (§4). */
data class AdbdStatus(
    val servicePortRaw: String?,
    val persistPortRaw: String?,
    val adbdState: String?,
) {
    val servicePort: Int? get() = servicePortRaw?.toIntOrNull()
    val persistPort: Int? get() = persistPortRaw?.toIntOrNull()

    /** 속성값이 유효한 포트이고 adbd가 실제로 떠 있을 때만 열려 있는 것으로 본다. */
    val isPortOpen: Boolean
        get() = (servicePort?.let { it in PortValidator.MIN_PORT..PortValidator.MAX_PORT } == true) &&
            adbdState == "running"

    /** 재부팅 유지 토글의 기기 기준 상태. 영속 속성에 유효한 포트가 있으면 켜짐이다. */
    val isPersistEnabled: Boolean
        get() = (persistPort?.let { it in PortValidator.MIN_PORT..PortValidator.MAX_PORT } == true)
}

/**
 * 루트 셸로 adbd TCP 포트를 열고 닫는다 (§3.1, §3.2, FR-04~FR-06).
 *
 * 각 단계를 개별 `su -c` 호출로 실행해 단계별 exit code를 구분한다.
 * 명령에는 검증된 [Int] 포트만 전달하므로 셸 인젝션이 불가능하다.
 */
class AdbTcpController(
    private val executor: ShellExecutor,
    private val verifyAttempts: Int = DEFAULT_VERIFY_ATTEMPTS,
    private val verifyIntervalMs: Long = DEFAULT_VERIFY_INTERVAL_MS,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
) {

    /** 포트 열기: stop → 속성 설정([service]) → (토글 시 persist) → start → 검증 폴링. */
    suspend fun open(
        port: Int,
        keepOnReboot: Boolean,
        onStep: (OperationStep) -> Unit = {},
    ): OperationResult {
        require(port in PortValidator.MIN_PORT..PortValidator.MAX_PORT) {
            "포트는 ${PortValidator.MIN_PORT}~${PortValidator.MAX_PORT} 범위여야 합니다: $port"
        }
        val logs = mutableListOf<StepLog>()

        val stop = runStep("stop adbd", OperationStep.STOP, logs, onStep)
        if (!stop.succeeded) {
            return failure(OperationAction.OPEN, port, OperationStep.STOP, logs, keepOnReboot)
        }

        val serviceProp = runStep("setprop service.adb.tcp.port $port", OperationStep.SET_PROP, logs, onStep)
        if (!serviceProp.succeeded) {
            recoverStart(logs, onStep)
            return failure(OperationAction.OPEN, port, OperationStep.SET_PROP, logs, keepOnReboot)
        }

        // 토글이 꺼져 있으면 기존 persist 값을 지운다(-1). 건너뛰면 이전에 켠 포트가 재부팅 후 되살아난다.
        val persistValue = if (keepOnReboot) port else -1
        val persistProp = runStep("setprop persist.adb.tcp.port $persistValue", OperationStep.SET_PROP, logs, onStep)
        if (!persistProp.succeeded) {
            recoverStart(logs, onStep)
            return failure(OperationAction.OPEN, port, OperationStep.SET_PROP, logs, keepOnReboot)
        }

        val start = runStep("start adbd", OperationStep.START, logs, onStep)
        if (!start.succeeded) {
            return failure(OperationAction.OPEN, port, OperationStep.START, logs, keepOnReboot)
        }

        val verify = verifyOpen(port, logs, onStep)
        return if (verify.success) {
            OperationResult(
                success = true,
                action = OperationAction.OPEN,
                port = port,
                failedStep = null,
                logs = logs.toList(),
                keepOnRebootAfter = keepOnReboot,
                listeningCheckSkipped = verify.listeningSkipped,
            )
        } else {
            failure(
                OperationAction.OPEN, port, OperationStep.VERIFY, logs, keepOnReboot,
                adbdStuckStopped = verify.adbdStuckStopped,
            )
        }
    }

    /** 포트 닫기: stop → 두 속성 모두 -1 → start → 검증. 성공하면 재부팅 유지 토글도 꺼진다. */
    suspend fun close(
        currentPort: Int?,
        onStep: (OperationStep) -> Unit = {},
    ): OperationResult {
        val logs = mutableListOf<StepLog>()

        val stop = runStep("stop adbd", OperationStep.STOP, logs, onStep)
        if (!stop.succeeded) {
            return failure(OperationAction.CLOSE, currentPort, OperationStep.STOP, logs, keepOnRebootAfter = false)
        }

        val serviceProp = runStep("setprop service.adb.tcp.port -1", OperationStep.SET_PROP, logs, onStep)
        if (!serviceProp.succeeded) {
            recoverStart(logs, onStep)
            return failure(OperationAction.CLOSE, currentPort, OperationStep.SET_PROP, logs, keepOnRebootAfter = false)
        }

        val persistProp = runStep("setprop persist.adb.tcp.port -1", OperationStep.SET_PROP, logs, onStep)
        if (!persistProp.succeeded) {
            recoverStart(logs, onStep)
            return failure(OperationAction.CLOSE, currentPort, OperationStep.SET_PROP, logs, keepOnRebootAfter = false)
        }

        val start = runStep("start adbd", OperationStep.START, logs, onStep)
        if (!start.succeeded) {
            return failure(OperationAction.CLOSE, currentPort, OperationStep.START, logs, keepOnRebootAfter = false)
        }

        val verify = verifyClose(currentPort, logs, onStep)
        return if (verify.success) {
            OperationResult(
                success = true,
                action = OperationAction.CLOSE,
                port = currentPort,
                failedStep = null,
                logs = logs.toList(),
                keepOnRebootAfter = false,
                listeningCheckSkipped = verify.listeningSkipped,
            )
        } else {
            failure(
                OperationAction.CLOSE, currentPort, OperationStep.VERIFY, logs, keepOnRebootAfter = false,
                adbdStuckStopped = verify.adbdStuckStopped,
            )
        }
    }

    /** 현재 포트 속성값과 adbd 실행 상태를 조회한다 (§4 토글 동기화, 닫기 버튼 활성화 판정). */
    suspend fun currentStatus(): AdbdStatus {
        val service = executor.execute(suCommand("getprop service.adb.tcp.port"), commandTimeoutMs)
        val persist = executor.execute(suCommand("getprop persist.adb.tcp.port"), commandTimeoutMs)
        val state = executor.execute(suCommand("getprop init.svc.adbd"), commandTimeoutMs)
        return AdbdStatus(
            servicePortRaw = service.stdout.trim().ifEmpty { null },
            persistPortRaw = persist.stdout.trim().ifEmpty { null },
            adbdState = state.stdout.trim().ifEmpty { null },
        )
    }

    /** 재부팅 유지 속성에 포트를 즉시 반영한다 (토글을 켤 때). */
    suspend fun setPersistPort(port: Int): Boolean {
        require(port in PortValidator.MIN_PORT..PortValidator.MAX_PORT) {
            "포트는 ${PortValidator.MIN_PORT}~${PortValidator.MAX_PORT} 범위여야 합니다: $port"
        }
        return executor.execute(suCommand("setprop persist.adb.tcp.port $port"), commandTimeoutMs).succeeded
    }

    /** 재부팅 유지 속성을 즉시 지운다 (토글을 끌 때). */
    suspend fun clearPersistPort(): Boolean =
        executor.execute(suCommand("setprop persist.adb.tcp.port -1"), commandTimeoutMs).succeeded

    // -- 내부 헬퍼 --

    private suspend fun runStep(
        payload: String,
        step: OperationStep,
        logs: MutableList<StepLog>,
        onStep: (OperationStep) -> Unit,
    ): ShellResult {
        onStep(step)
        val result = executor.execute(suCommand(payload), commandTimeoutMs)
        logs += StepLog(step = step, command = payload, result = result)
        return result
    }

    /** `stop adbd` 이후 단계가 실패하면 원래 모드로 돌리려 `start adbd`를 best-effort로 한 번 더 시도한다. */
    private suspend fun recoverStart(logs: MutableList<StepLog>, onStep: (OperationStep) -> Unit) {
        runStep("start adbd", OperationStep.START, logs, onStep)
    }

    private data class VerifyOutcome(
        val success: Boolean,
        val listeningSkipped: Boolean = false,
        val adbdStuckStopped: Boolean = false,
    )

    private suspend fun verifyOpen(
        port: Int,
        logs: MutableList<StepLog>,
        onStep: (OperationStep) -> Unit,
    ): VerifyOutcome {
        var lastAttemptLogs: List<StepLog> = emptyList()
        var lastAdbdState: String? = null
        for (attempt in 1..verifyAttempts) {
            val attemptLogs = mutableListOf<StepLog>()
            val serviceProp = runStep("getprop service.adb.tcp.port", OperationStep.VERIFY, attemptLogs, onStep)
            val adbdState = runStep("getprop init.svc.adbd", OperationStep.VERIFY, attemptLogs, onStep)
            val listening = checkListening(port, attemptLogs, onStep)
            lastAttemptLogs = attemptLogs
            lastAdbdState = adbdState.stdout.trim()

            val propsOk = serviceProp.stdout.trim() == port.toString()
            val stateOk = lastAdbdState == "running"
            if (propsOk && stateOk && listening != ListeningState.NOT_LISTENING) {
                logs += attemptLogs
                return VerifyOutcome(success = true, listeningSkipped = listening == ListeningState.UNAVAILABLE)
            }
            if (attempt < verifyAttempts) delay(verifyIntervalMs)
        }
        logs += lastAttemptLogs
        return VerifyOutcome(success = false, adbdStuckStopped = lastAdbdState == "stopped")
    }

    private suspend fun verifyClose(
        currentPort: Int?,
        logs: MutableList<StepLog>,
        onStep: (OperationStep) -> Unit,
    ): VerifyOutcome {
        var lastAttemptLogs: List<StepLog> = emptyList()
        var lastAdbdState: String? = null
        for (attempt in 1..verifyAttempts) {
            val attemptLogs = mutableListOf<StepLog>()
            val serviceProp = runStep("getprop service.adb.tcp.port", OperationStep.VERIFY, attemptLogs, onStep)
            val persistProp = runStep("getprop persist.adb.tcp.port", OperationStep.VERIFY, attemptLogs, onStep)
            val adbdState = runStep("getprop init.svc.adbd", OperationStep.VERIFY, attemptLogs, onStep)
            val listening = if (currentPort != null) {
                checkListening(currentPort, attemptLogs, onStep)
            } else {
                ListeningState.UNAVAILABLE
            }
            lastAttemptLogs = attemptLogs
            lastAdbdState = adbdState.stdout.trim()

            val propsOk = serviceProp.stdout.trim() == "-1" && persistProp.stdout.trim() == "-1"
            if (propsOk && listening != ListeningState.LISTENING) {
                logs += attemptLogs
                return VerifyOutcome(
                    success = true,
                    listeningSkipped = currentPort == null || listening == ListeningState.UNAVAILABLE,
                )
            }
            if (attempt < verifyAttempts) delay(verifyIntervalMs)
        }
        logs += lastAttemptLogs
        return VerifyOutcome(success = false, adbdStuckStopped = lastAdbdState == "stopped")
    }

    private enum class ListeningState { LISTENING, NOT_LISTENING, UNAVAILABLE }

    /** `ss -ltn`을 먼저 시도하고 실패하면 `netstat -ltn`으로 폴백한다 (§3.1). */
    private suspend fun checkListening(
        port: Int,
        logs: MutableList<StepLog>,
        onStep: (OperationStep) -> Unit,
    ): ListeningState {
        val ss = runStep("ss -ltn", OperationStep.VERIFY, logs, onStep)
        if (ss.ioError == null && ss.exitCode == 0) {
            return if (ListeningPorts.isListening(ss.stdout, port)) {
                ListeningState.LISTENING
            } else {
                ListeningState.NOT_LISTENING
            }
        }
        val netstat = runStep("netstat -ltn", OperationStep.VERIFY, logs, onStep)
        if (netstat.ioError == null && netstat.exitCode == 0) {
            return if (ListeningPorts.isListening(netstat.stdout, port)) {
                ListeningState.LISTENING
            } else {
                ListeningState.NOT_LISTENING
            }
        }
        return ListeningState.UNAVAILABLE
    }

    private fun failure(
        action: OperationAction,
        port: Int?,
        failedStep: OperationStep,
        logs: List<StepLog>,
        keepOnRebootAfter: Boolean,
        adbdStuckStopped: Boolean = false,
    ): OperationResult = OperationResult(
        success = false,
        action = action,
        port = port,
        failedStep = failedStep,
        logs = logs.toList(),
        keepOnRebootAfter = keepOnRebootAfter,
        adbdStuckStopped = adbdStuckStopped,
    )

    private fun suCommand(payload: String): List<String> = listOf("su", "-c", payload)

    companion object {
        const val DEFAULT_VERIFY_ATTEMPTS = 10
        const val DEFAULT_VERIFY_INTERVAL_MS = 500L
        const val DEFAULT_COMMAND_TIMEOUT_MS = 10_000L
    }
}
