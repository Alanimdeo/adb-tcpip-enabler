package dev.imdeo.adb_tcpip.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.imdeo.adb_tcpip.domain.OperationAction
import dev.imdeo.adb_tcpip.domain.OperationResult
import dev.imdeo.adb_tcpip.domain.OperationStep
import dev.imdeo.adb_tcpip.domain.PortValidation
import dev.imdeo.adb_tcpip.domain.PortValidator
import dev.imdeo.adb_tcpip.domain.StepLog
import dev.imdeo.adb_tcpip.network.InterfaceType
import dev.imdeo.adb_tcpip.root.RootStatus

@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // 화면이 다시 활성화되면 루트 상태를 다시 확인한다 (중복 실행 가드는 ViewModel이 담당).
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onResumeRecheck()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MaterialTheme(colorScheme = lightColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            when (val current = state) {
                MainUiState.Checking -> CheckingScreen()
                is MainUiState.RootRequired -> RootRequiredScreen(
                    state = current,
                    onRequestRoot = viewModel::requestRoot,
                    onRecheck = viewModel::recheckRoot,
                )
                is MainUiState.Ready -> ReadyScreen(
                    state = current,
                    onPortTextChange = viewModel::onPortTextChange,
                    onKeepOnRebootChange = viewModel::onKeepOnRebootChange,
                    onOpen = viewModel::openPort,
                    onClose = viewModel::closePort,
                )
            }
        }
    }
}

@Composable
private fun CheckingScreen() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text(
                text = "루트 권한을 확인하는 중...",
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun RootRequiredScreen(
    state: MainUiState.RootRequired,
    onRequestRoot: () -> Unit,
    onRecheck: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "루트 권한이 필요합니다",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(text = rootReasonText(state.status))
        Text(
            text = "USB/Wi-Fi 디버깅 설정 없이 service.adb.tcp.port 속성을 설정하고 adbd를 재시작하기 위해 루트 권한이 필요합니다. " +
                "이 앱은 기기 내부에서 adbd 포트 설정에만 루트 권한을 사용하며, 루트 셸을 외부로 전송하지 않습니다.",
        )
        state.detail?.takeIf { it.isNotBlank() }?.let { detail ->
            Text(
                text = "상세: $detail",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.checking) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                Text(text = "루트 권한을 확인하는 중...")
            }
        }
        Button(
            onClick = onRequestRoot,
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "루트 권한 요청")
        }
        OutlinedButton(
            onClick = onRecheck,
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "상태 다시 확인")
        }
    }
}

private fun rootReasonText(status: RootStatus): String = when (status) {
    RootStatus.DENIED ->
        "루트 권한이 거절되었습니다. 루트 관리자 앱에서 이 앱을 허용한 뒤 다시 요청해 보세요."
    RootStatus.UNAVAILABLE ->
        "su를 찾을 수 없어 루트 권한을 사용할 수 없습니다. 루팅된 기기에서만 사용할 수 있습니다."
    RootStatus.TIMEOUT ->
        "루트 권한 확인 응답 시간이 초과되었습니다. 루트 관리자 다이얼로그가 표시되면 승인한 뒤 다시 요청해 보세요."
    RootStatus.GRANTED -> "루트 권한이 확인되었습니다."
}

@Composable
private fun ReadyScreen(
    state: MainUiState.Ready,
    onPortTextChange: (String) -> Unit,
    onKeepOnRebootChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = "ADB TCPIP", style = MaterialTheme.typography.headlineSmall)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "✓ 루트 권한 확인됨")
                Text(
                    text = when {
                        state.isPortOpen ->
                            "TCP 포트 상태: 열림 (service.adb.tcp.port=${state.servicePortRaw ?: "-"})"
                        state.isPortConfigured ->
                            "TCP 포트 설정만 됨 (아직 열리지 않음, service.adb.tcp.port=${state.servicePortRaw ?: "-"})"
                        else -> "TCP 포트 상태: 닫힘"
                    },
                )
                state.adbdState?.let { Text(text = "adbd 상태: $it") }
                state.persistPortRaw?.let { Text(text = "재부팅 유지 속성(persist.adb.tcp.port): $it") }
                if (state.rootCheckInProgress) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        Text(text = "루트 상태를 다시 확인하는 중...")
                    }
                }
            }
        }

        AddressCard(state)

        val error = (state.validation as? PortValidation.Invalid)?.let {
            PortValidator.errorMessage(it.error)
        }
        OutlinedTextField(
            value = state.portText,
            onValueChange = onPortTextChange,
            enabled = !state.isBusy,
            isError = error != null,
            supportingText = {
                if (error != null) {
                    Text(text = error, color = MaterialTheme.colorScheme.error)
                }
            },
            label = { Text(text = "포트 번호") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "재부팅 후에도 포트 유지")
                Text(
                    text = "persist.adb.tcp.port 속성을 함께 설정합니다.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = state.keepOnReboot,
                onCheckedChange = onKeepOnRebootChange,
                enabled = !state.isBusy,
            )
        }

        if (state.isBusy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                Column {
                    Text(
                        text = if (state.runningAction == OperationAction.OPEN) {
                            "TCP 포트를 여는 중..."
                        } else {
                            "TCP 포트를 닫는 중..."
                        },
                    )
                    state.runningStep?.let { step ->
                        Text(
                            text = "${step.label} 단계 진행 중...",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onOpen,
                enabled = state.canOpen,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "TCP 포트 열기")
            }
            OutlinedButton(
                onClick = onClose,
                enabled = state.canClose,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "TCP 포트 닫기")
            }
        }

        state.result?.let { result -> ResultCard(state, result) }

        Text(
            text = "보안 안내: TCP ADB가 열려 있는 동안에는 신뢰할 수 있는 네트워크에서만 사용하세요.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun AddressCard(state: MainUiState.Ready) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "기기 주소 (호스트 접속 대상)",
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.addresses.isEmpty()) {
                Text(text = "네트워크 주소를 찾을 수 없습니다.")
            } else {
                state.addresses.forEach { info ->
                    Text(text = "${info.typeLabel} · ${info.interfaceName}: ${info.address}")
                }
                if (state.addresses.any { it.type == InterfaceType.MOBILE }) {
                    Text(
                        text = "모바일 네트워크 주소는 통신사 NAT 뒤에 있어 같은 LAN의 호스트에서 닿지 않을 수 있습니다. " +
                            "Wi-Fi 또는 이더넷 주소를 사용하세요.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultCard(state: MainUiState.Ready, result: OperationResult) {
    val context = LocalContext.current
    var logsExpanded by remember(result) { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (result.success) {
                when (result.action) {
                    OperationAction.OPEN -> {
                        Text(
                            text = "✓ 포트 열기 성공: ${result.port ?: state.validPort ?: "-"}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (result.listeningCheckSkipped) {
                            Text(text = "리스닝 확인 명령이 없어 호스트에서 실제 접속으로 최종 확인하세요.")
                        }
                        val port = result.port ?: state.validPort
                        if (port != null && state.addresses.isNotEmpty()) {
                            state.addresses.forEach { info ->
                                val connectCommand = "adb connect ${info.address}:$port"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = "${info.typeLabel} · ${info.interfaceName}")
                                        SelectionContainer {
                                            Text(text = connectCommand, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                    OutlinedButton(onClick = { copyToClipboard(context, connectCommand) }) {
                                        Text(text = "복사")
                                    }
                                }
                            }
                        } else {
                            Text(text = "호스트에서 adb connect <기기IP>:${result.port ?: "-"} 로 접속하세요.")
                        }
                    }
                    OperationAction.CLOSE -> {
                        Text(
                            text = "✓ 포트 닫기 성공",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(text = "TCP 리스닝이 종료되었고 재부팅 유지 설정도 해제되었습니다.")
                    }
                }
            } else {
                Text(
                    text = "✗ 실패했습니다 (단계: ${result.failedStep?.label ?: "-"})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                if (result.adbdStuckStopped) {
                    Text(
                        text = "이 기기에서는 adbd 자동 시작이 USB 디버깅 설정에 묶여 있을 수 있습니다. " +
                            "USB 디버깅을 한 번 켠 뒤 다시 시도해 보세요.",
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                OutlinedButton(
                    onClick = { logsExpanded = !logsExpanded },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(text = if (logsExpanded) "상세 로그 숨기기" else "상세 로그 보기")
                }
                if (logsExpanded) {
                    SelectionContainer {
                        Text(
                            text = formatLogs(result.logs),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = { copyToClipboard(context, formatLogs(result.logs)) },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(text = "로그 복사")
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("ADB TCPIP", text))
}

private fun formatLogs(logs: List<StepLog>): String = logs.joinToString("\n\n") { log ->
    buildString {
        append("[${log.step.label}] su -c ${log.command}\n")
        append(
            "exit=${log.result.exitCode?.toString() ?: "-"} " +
                "timeout=${log.result.timedOut}" +
                (log.result.ioError?.let { " io=${it.message ?: it.javaClass.simpleName}" } ?: ""),
        )
        if (log.result.stdout.isNotBlank()) {
            append("\nstdout:\n${log.result.stdout.trim()}")
        }
        if (log.result.stderr.isNotBlank()) {
            append("\nstderr:\n${log.result.stderr.trim()}")
        }
    }
}
