package dev.wifiscan.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.wifiscan.app.AppModel
import dev.wifiscan.app.R
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class Tool(val title: String, val summary: String) {
    Speed("Speed test", "Download, upload and delay"),
    Ping("Ping", "Watch for delay spikes and lost packets"),
    Devices("Devices on this network", "Find what is connected"),
    Trace("Trace route", "See each hop to a server"),
    Ports("Port check", "See which services a device offers"),
    Dns("DNS lookup", "Turn a name into addresses"),
    Connection("Connection details", "IP address, router, DNS and radio"),
}

@Composable
fun ToolsScreen(model: AppModel) {
    var open by rememberSaveable { mutableStateOf<Tool?>(null) }
    val tool = open
    if (tool == null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            Text("Tools", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.headlineMedium)
            Tool.entries.forEach {
                Column(Modifier.fillMaxWidth().clickable { open = it }.padding(horizontal = 20.dp, vertical = 13.dp)) {
                    Text(it.title, style = MaterialTheme.typography.titleMedium)
                    Text(it.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        return
    }
    BackHandler { open = null }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ open = null }) { Icon(painterResource(R.drawable.ic_back), "Back to tools") }
            Text(tool.title, style = MaterialTheme.typography.headlineSmall)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            when (tool) {
                Tool.Speed -> SpeedPanel(model)
                Tool.Ping -> PingPanel(model)
                Tool.Devices -> DevicesPanel(model)
                Tool.Trace -> TracePanel(model)
                Tool.Ports -> PortsPanel(model)
                Tool.Dns -> DnsPanel(model)
                Tool.Connection -> ConnectionPanel(model)
            }
        }
    }
}

/** One cancellable run of a tool. Leaving the panel cancels it. */
class ToolRun(private val scope: CoroutineScope) {
    private var job by mutableStateOf<Job?>(null)
    var error by mutableStateOf<String?>(null)
    val running get() = job != null

    fun start(block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        error = null
        lateinit var self: Job
        self = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: UnknownHostException) {
                error = "Could not find that host. Check the spelling and your connection."
            } catch (e: IOException) {
                error = e.message ?: "The connection failed."
            } finally {
                if (job === self) job = null
            }
        }
        job = self
        self.start()
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}

@Composable
fun rememberToolRun(): ToolRun {
    val scope = rememberCoroutineScope()
    return remember { ToolRun(scope) }
}

@Composable
fun RunButton(run: ToolRun, label: String, enabled: Boolean = true, onStart: () -> Unit) {
    val focus = LocalFocusManager.current
    Button(
        onClick = {
            focus.clearFocus()
            if (run.running) run.stop() else onStart()
        },
        enabled = enabled || run.running,
    ) { Text(if (run.running) "Stop" else label) }
    run.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
fun InputField(value: String, onChange: (String) -> Unit, label: String, onGo: () -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { focus.clearFocus(); onGo() }),
    )
}

@Composable
fun ResultRow(label: String, value: String, detail: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(label, Modifier.padding(end = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer { Text(value, style = MaterialTheme.typography.titleMedium) }
        }
        detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
