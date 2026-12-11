package dev.imdeo.adb_tcpip

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.imdeo.adb_tcpip.ui.MainScreen
import dev.imdeo.adb_tcpip.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val viewModel: MainViewModel = viewModel()
            MainScreen(viewModel)
        }
    }
}
