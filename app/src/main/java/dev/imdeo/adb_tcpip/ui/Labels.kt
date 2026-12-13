package dev.imdeo.adb_tcpip.ui

import androidx.annotation.StringRes
import dev.imdeo.adb_tcpip.R
import dev.imdeo.adb_tcpip.domain.OperationStep
import dev.imdeo.adb_tcpip.domain.PortError
import dev.imdeo.adb_tcpip.network.InterfaceType

/**
 * 도메인 enum의 표시 문자열을 리소스로 매핑한다.
 *
 * 도메인 계층은 표시 언어를 알지 못하게 유지하고, 번역은 `res/values-*`가 담당한다.
 */

@StringRes
fun OperationStep.labelRes(): Int = when (this) {
    OperationStep.STOP -> R.string.step_stop
    OperationStep.SET_PROP -> R.string.step_set_prop
    OperationStep.START -> R.string.step_start
    OperationStep.VERIFY -> R.string.step_verify
}

@StringRes
fun InterfaceType.labelRes(): Int = when (this) {
    InterfaceType.WIFI -> R.string.interface_wifi
    InterfaceType.ETHERNET -> R.string.interface_ethernet
    InterfaceType.MOBILE -> R.string.interface_mobile
    InterfaceType.HOTSPOT -> R.string.interface_hotspot
    InterfaceType.OTHER -> R.string.interface_other
}

@StringRes
fun PortError.messageRes(): Int = when (this) {
    PortError.EMPTY -> R.string.port_error_empty
    PortError.NON_NUMERIC -> R.string.port_error_non_numeric
    PortError.OUT_OF_RANGE -> R.string.port_error_out_of_range
}
