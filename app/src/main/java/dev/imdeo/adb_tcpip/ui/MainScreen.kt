package dev.imdeo.adb_tcpip.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.imdeo.adb_tcpip.R
import dev.imdeo.adb_tcpip.domain.OperationAction
import dev.imdeo.adb_tcpip.domain.OperationResult
import dev.imdeo.adb_tcpip.domain.OperationStep
import dev.imdeo.adb_tcpip.domain.PortValidation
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
            // 상태 바(상단)·내비게이션 바·디스플레이 컷아웃 영역에 컨텐츠가 가려지지 않게
            // 인셋만큼 안쪽에 화면을 배치한다. 스크롤 컬럼 밖에 적용해 스크롤해도 가려지지 않는다.
            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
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
}

@Composable
private fun CheckingScreen() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.checking_root),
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
            text = stringResource(R.string.root_required_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(text = rootReasonText(state.status))
        Text(text = stringResource(R.string.root_required_explanation))
        state.detail?.takeIf { it.isNotBlank() }?.let { detail ->
            Text(
                text = stringResource(R.string.root_detail, detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.checking) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                Text(text = stringResource(R.string.checking_root))
            }
        }
        Button(
            onClick = onRequestRoot,
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.request_root))
        }
        OutlinedButton(
            onClick = onRecheck,
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.recheck_status))
        }
    }
}

@Composable
private fun rootReasonText(status: RootStatus): String = stringResource(
    when (status) {
        RootStatus.DENIED -> R.string.root_reason_denied
        RootStatus.UNAVAILABLE -> R.string.root_reason_unavailable
        RootStatus.TIMEOUT -> R.string.root_reason_timeout
        RootStatus.GRANTED -> R.string.root_reason_granted
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadyScreen(
    state: MainUiState.Ready,
    onPortTextChange: (String) -> Unit,
    onKeepOnRebootChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // 제목을 스크롤 영역 밖에 두어 내용을 내려도 항상 상단에 고정되게 한다.
        // 인셋은 MainScreen의 safeDrawingPadding이 이미 처리하므로 여기서는 0으로 둔다.
        TopAppBar(
            title = { Text(text = stringResource(R.string.app_name)) },
            windowInsets = WindowInsets(0, 0, 0, 0),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = stringResource(R.string.root_confirmed))
                    Text(
                        text = stringResource(
                            when {
                                state.isPortOpen -> R.string.port_status_open
                                state.isPortConfigured -> R.string.port_status_configured
                                else -> R.string.port_status_closed
                            },
                            state.servicePortRaw ?: "-",
                        ),
                    )
                    state.adbdState?.let { Text(text = stringResource(R.string.adbd_status, it)) }
                    state.persistPortRaw?.let {
                        Text(text = stringResource(R.string.persist_port_property, it))
                    }
                    if (state.rootCheckInProgress) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                            Text(text = stringResource(R.string.rechecking_root))
                        }
                    }
                }
            }

            AddressCard(state)

            val error = (state.validation as? PortValidation.Invalid)?.let {
                stringResource(it.error.messageRes())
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
                label = { Text(text = stringResource(R.string.port_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.keep_on_reboot))
                    Text(
                        text = stringResource(R.string.keep_on_reboot_description),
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
                            text = stringResource(
                                if (state.runningAction == OperationAction.OPEN) {
                                    R.string.opening_port
                                } else {
                                    R.string.closing_port
                                },
                            ),
                        )
                        state.runningStep?.let { step ->
                            Text(
                                text = stringResource(R.string.step_progress, stringResource(step.labelRes())),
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
                    Text(text = stringResource(R.string.open_port))
                }
                OutlinedButton(
                    onClick = onClose,
                    enabled = state.canClose,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.close_port))
                }
            }

            state.result?.let { result -> ResultCard(state, result) }

            Text(
                text = stringResource(R.string.security_notice),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun AddressCard(state: MainUiState.Ready) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.device_address_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.addresses.isEmpty()) {
                Text(text = stringResource(R.string.no_network_address))
            } else {
                state.addresses.forEach { info ->
                    Text(
                        text = "${stringResource(info.type.labelRes())} · " +
                            "${info.interfaceName}: ${info.address}",
                    )
                }
                if (state.addresses.any { it.type == InterfaceType.MOBILE }) {
                    Text(
                        text = stringResource(R.string.mobile_address_warning),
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
    val stepLabel: (OperationStep) -> String = { step -> context.getString(step.labelRes()) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (result.success) {
                when (result.action) {
                    OperationAction.OPEN -> {
                        Text(
                            text = stringResource(
                                R.string.port_open_success,
                                (result.port ?: state.validPort)?.toString() ?: "-",
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (result.listeningCheckSkipped) {
                            Text(text = stringResource(R.string.listening_check_skipped))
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
                                        Text(
                                            text = "${stringResource(info.type.labelRes())} · " +
                                                info.interfaceName,
                                        )
                                        SelectionContainer {
                                            Text(text = connectCommand, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                    OutlinedButton(onClick = { copyToClipboard(context, connectCommand) }) {
                                        Text(text = stringResource(R.string.copy))
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.connect_hint,
                                    (result.port ?: state.validPort)?.toString() ?: "-",
                                ),
                            )
                        }
                    }
                    OperationAction.CLOSE -> {
                        Text(
                            text = stringResource(R.string.port_close_success),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(text = stringResource(R.string.close_summary))
                    }
                }
            } else {
                Text(
                    text = stringResource(
                        R.string.operation_failed,
                        result.failedStep?.let(stepLabel) ?: "-",
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                if (result.adbdStuckStopped) {
                    Text(
                        text = stringResource(R.string.adbd_stuck_hint),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                OutlinedButton(
                    onClick = { logsExpanded = !logsExpanded },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (logsExpanded) R.string.hide_logs else R.string.show_logs,
                        ),
                    )
                }
                if (logsExpanded) {
                    SelectionContainer {
                        Text(
                            text = formatLogs(result.logs, stepLabel),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = { copyToClipboard(context, formatLogs(result.logs, stepLabel)) },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(text = stringResource(R.string.copy_logs))
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("ADB TCPIP", text))
}

private fun formatLogs(logs: List<StepLog>, stepLabel: (OperationStep) -> String): String =
    logs.joinToString("\n\n") { log ->
        buildString {
            append("[${stepLabel(log.step)}] su -c ${log.command}\n")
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
