package dev.wifiscan.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.wifiscan.app.ui.LiveScreen
import dev.wifiscan.app.ui.NetworksScreen
import dev.wifiscan.app.ui.SpotsScreen
import dev.wifiscan.app.ui.ToolsScreen
import dev.wifiscan.app.ui.WifiScanTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { model.observe() }
        }
        setContent { WifiScanTheme { App(model) } }
    }
}

private enum class Tab(val label: String, val icon: Int) {
    Live("Live", R.drawable.ic_live),
    Spots("Spots", R.drawable.ic_spots),
    Networks("Networks", R.drawable.ic_networks),
    Tools("Tools", R.drawable.ic_tools),
}

@Composable
private fun App(model: AppModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.Live) }
    val snackbar = remember { SnackbarHostState() }
    val view = LocalView.current

    DisposableEffect(tab) {
        view.keepScreenOn = tab == Tab.Live
        model.liveVisible = tab == Tab.Live
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(model.message) {
        model.message?.let {
            snackbar.showSnackbar(it)
            model.message = null
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(painterResource(it.icon), contentDescription = null) },
                        label = { Text(it.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when (tab) {
                Tab.Live -> LiveScreen(model)
                Tab.Spots -> SpotsScreen(model, onGoLive = { tab = Tab.Live })
                Tab.Networks -> NetworksScreen(model)
                Tab.Tools -> ToolsScreen(model)
            }
        }
    }
}
