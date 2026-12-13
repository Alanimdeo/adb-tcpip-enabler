package dev.imdeo.adb_tcpip

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.imdeo.adb_tcpip.ui.MainScreen
import dev.imdeo.adb_tcpip.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // edge-to-edge로 그리고 상단/하단 시스템 바 영역은 Compose 인셋 패딩으로 비운다.
        // 앱은 항상 밝은 테마(lightColorScheme)라 시스템 바 아이콘도 어둡게 고정한다.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            val viewModel: MainViewModel = viewModel()
            MainScreen(viewModel)
        }
    }
}
