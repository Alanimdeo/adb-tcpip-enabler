package dev.imdeo.adb_tcpip.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.imdeo.adb_tcpip.data.PreferencesStore
import dev.imdeo.adb_tcpip.domain.AdbTcpController
import dev.imdeo.adb_tcpip.domain.OperationAction
import dev.imdeo.adb_tcpip.domain.OperationResult
import dev.imdeo.adb_tcpip.domain.OperationStep
import dev.imdeo.adb_tcpip.domain.PortValidation
import dev.imdeo.adb_tcpip.domain.PortValidator
import dev.imdeo.adb_tcpip.network.InterfaceCatalog
import dev.imdeo.adb_tcpip.network.NetworkAddressInfo
import dev.imdeo.adb_tcpip.root.RootChecker
import dev.imdeo.adb_tcpip.root.RootShellExecutor
import dev.imdeo.adb_tcpip.root.RootStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 화면 상태 (§6). 루트 확인 전에는 포트 입력 UI를 전혀 표시하지 않는다. */
sealed interface MainUiState {

    /** 확인 중: 앱 실행 직후 루트 확인 중. */
    data object Checking : MainUiState

    /** 루트 권한 요청: 루트 없음/거절/사용 불가/타임아웃. */
    data class RootRequired(
        val status: RootStatus,
        val checking: Boolean = false,
        val detail: String? = null,
    ) : MainUiState

    /** 포트 입력(루트 확인 완료) + 실행 중/결과 필드. */
    data class Ready(
        val portText: String = PortValidator.DEFAULT_PORT.toString(),
        val validation: PortValidation = PortValidator.validate(PortValidator.DEFAULT_PORT.toString()),
        val keepOnReboot: Boolean,
        val servicePortRaw: String? = null,
        val persistPortRaw: String? = null,
        val adbdState: String? = null,
        val addresses: List<NetworkAddressInfo> = emptyList(),
        val runningAction: OperationAction? = null,
        val runningStep: OperationStep? = null,
        val result: OperationResult? = null,
        val rootCheckInProgress: Boolean = false,
    ) : MainUiState {
        val isBusy: Boolean get() = runningAction != null
        val validPort: Int? get() = (validation as? PortValidation.Valid)?.port

        /** 현재 포트가 열려 있는 것으로 확인될 때만 닫기 버튼을 켠다 (§3.2). */
        val isPortOpen: Boolean
            get() {
                val propPort = servicePortRaw?.toIntOrNull()
                if (propPort != null && propPort in PortValidator.MIN_PORT..PortValidator.MAX_PORT) return true
                return result?.success == true && result.action == OperationAction.OPEN
            }

        val canOpen: Boolean get() = !isBusy && validPort != null
        val canClose: Boolean get() = !isBusy && isPortOpen
    }
}

/**
 * 단일 Activity의 상태머신 (§6).
 *
 * 자동 루트 확인은 10초, 명시적 요청은 60초 타임아웃을 쓴다.
 * 확인이 진행 중일 때는 재확인을 막아 루트 관리자 다이얼로그가 반복 표시되는 루프를 방지한다.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = PreferencesStore(application)
    private val rootChecker = RootChecker(RootShellExecutor())
    private val controller = AdbTcpController(RootShellExecutor())

    private val _state = MutableStateFlow<MainUiState>(MainUiState.Checking)
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private var rootCheckJob: Job? = null
    private var operationJob: Job? = null

    init {
        checkRoot(timeoutMs = RootChecker.AUTO_TIMEOUT_MS, preserveReady = false)
    }

    /** `루트 권한 요청` 버튼: 관리자 다이얼로그 응답 시간을 고려해 60초로 확인한다. */
    fun requestRoot() {
        checkRoot(timeoutMs = RootChecker.EXPLICIT_TIMEOUT_MS, preserveReady = false)
    }

    /** `상태 다시 확인` 버튼(자동 확인): 이미 승인돼 있으면 다이얼로그 없이 확인된다. */
    fun recheckRoot() {
        checkRoot(timeoutMs = RootChecker.AUTO_TIMEOUT_MS, preserveReady = _state.value is MainUiState.Ready)
    }

    /** 화면 재활성화 시 재확인. 실행 중이거나 확인 중이면 중복 실행하지 않는다. */
    fun onResumeRecheck() {
        if (operationJob?.isActive == true) return
        checkRoot(timeoutMs = RootChecker.AUTO_TIMEOUT_MS, preserveReady = _state.value is MainUiState.Ready)
    }

    fun onPortTextChange(text: String) {
        _state.update { current ->
            if (current !is MainUiState.Ready || current.isBusy) return@update current
            current.copy(portText = text, validation = PortValidator.validate(text), result = null)
        }
    }

    fun onKeepOnRebootChange(checked: Boolean) {
        _state.update { current ->
            if (current !is MainUiState.Ready || current.isBusy) return@update current
            current.copy(keepOnReboot = checked)
        }
        preferences.keepOnReboot = checked
    }

    fun openPort() {
        val current = _state.value as? MainUiState.Ready ?: return
        val port = current.validPort ?: return
        if (current.isBusy) return

        operationJob = viewModelScope.launch {
            _state.update { s ->
                if (s is MainUiState.Ready) {
                    s.copy(runningAction = OperationAction.OPEN, runningStep = OperationStep.STOP, result = null)
                } else s
            }
            val result = controller.open(port, current.keepOnReboot) { step -> updateRunningStep(step) }
            finishOperation(result)
        }
    }

    fun closePort() {
        val current = _state.value as? MainUiState.Ready ?: return
        if (current.isBusy) return
        val currentPort = current.servicePortRaw?.toIntOrNull()
            ?.takeIf { it in PortValidator.MIN_PORT..PortValidator.MAX_PORT }
            ?: current.validPort

        operationJob = viewModelScope.launch {
            _state.update { s ->
                if (s is MainUiState.Ready) {
                    s.copy(runningAction = OperationAction.CLOSE, runningStep = OperationStep.STOP, result = null)
                } else s
            }
            val result = controller.close(currentPort) { step -> updateRunningStep(step) }
            finishOperation(result)
        }
    }

    private fun updateRunningStep(step: OperationStep) {
        _state.update { s ->
            if (s is MainUiState.Ready) s.copy(runningStep = step) else s
        }
    }

    private suspend fun finishOperation(result: OperationResult) {
        if (result.success) {
            preferences.keepOnReboot = result.keepOnRebootAfter
        }
        val status = controller.currentStatus()
        val keep = syncedKeepOnReboot(status.persistPortRaw, status.isPersistEnabled)
        _state.update { s ->
            if (s is MainUiState.Ready) {
                s.copy(
                    keepOnReboot = keep,
                    servicePortRaw = status.servicePortRaw,
                    persistPortRaw = status.persistPortRaw,
                    adbdState = status.adbdState,
                    addresses = InterfaceCatalog.catalog(),
                    runningAction = null,
                    runningStep = null,
                    result = result,
                )
            } else s
        }
    }

    private fun syncedKeepOnReboot(persistRaw: String?, deviceEnabled: Boolean): Boolean {
        // 기기 속성이 있으면 기기 속성을 우선하고 로컬 저장값도 맞춘다 (§4).
        return if (persistRaw != null) {
            preferences.keepOnReboot = deviceEnabled
            deviceEnabled
        } else {
            preferences.keepOnReboot
        }
    }

    private fun checkRoot(timeoutMs: Long, preserveReady: Boolean) {
        if (rootCheckJob?.isActive == true) return

        rootCheckJob = viewModelScope.launch {
            val before = _state.value
            if (!preserveReady) {
                _state.value = if (before is MainUiState.RootRequired) {
                    before.copy(checking = true)
                } else {
                    MainUiState.Checking
                }
            } else if (before is MainUiState.Ready) {
                _state.value = before.copy(rootCheckInProgress = true)
            }

            val result = rootChecker.check(timeoutMs)
            if (result.status == RootStatus.GRANTED) {
                val status = controller.currentStatus()
                val addresses = InterfaceCatalog.catalog()
                val previous = _state.value as? MainUiState.Ready
                val keep = syncedKeepOnReboot(status.persistPortRaw, status.isPersistEnabled)
                val initialPortText = status.servicePortRaw?.toIntOrNull()
                    ?.takeIf { it in PortValidator.MIN_PORT..PortValidator.MAX_PORT }
                    ?.toString()
                val portText = previous?.portText ?: initialPortText ?: PortValidator.DEFAULT_PORT.toString()
                _state.value = MainUiState.Ready(
                    portText = portText,
                    validation = PortValidator.validate(portText),
                    keepOnReboot = keep,
                    servicePortRaw = status.servicePortRaw,
                    persistPortRaw = status.persistPortRaw,
                    adbdState = status.adbdState,
                    addresses = addresses,
                    result = if (preserveReady) previous?.result else null,
                )
            } else {
                _state.value = MainUiState.RootRequired(
                    status = result.status,
                    checking = false,
                    detail = result.detail,
                )
            }
        }
    }
}
