package dev.imdeo.adb_tcpip.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 로컬 저장소 (§4).
 *
 * 재부팅 유지 토글의 진실 원천은 기기 속성(`persist.adb.tcp.port`)이며,
 * 이 저장소는 프로세스 재실행에 대비한 로컬 사본이다.
 * 앱 시작/재확인 시 기기 속성과 다르면 기기 속성을 우선한다.
 */
class PreferencesStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 재부팅 유지 토글의 로컬 저장값. 기본값은 꺼짐. */
    var keepOnReboot: Boolean
        get() = prefs.getBoolean(KEY_KEEP_ON_REBOOT, false)
        set(value) {
            prefs.edit().putBoolean(KEY_KEEP_ON_REBOOT, value).apply()
        }

    private companion object {
        const val PREFS_NAME = "adb_tcpip"
        const val KEY_KEEP_ON_REBOOT = "keep_on_reboot"
    }
}
