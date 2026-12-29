package dev.wifiscan.app.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.wifiscan.app.AppModel
import dev.wifiscan.app.wifi.Band
import dev.wifiscan.app.wifi.ScannedNetwork
import dev.wifiscan.app.wifi.channelOf
import dev.wifiscan.app.wifi.congestion24
import dev.wifiscan.app.wifi.signalFraction
import kotlinx.coroutines.delay

// Android allows a foreground app four scans every two minutes.
private const val SCAN_INTERVAL_MS = 31_000L

@Composable
fun NetworksScreen(model: AppModel) {
    val access = rememberLocationAccess(model.monitor)
    if (access.need != null) {
        Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Text("Nearby networks", style = MaterialTheme.typography.headlineMedium)
            Text(access.need.explanation)
            Button(access.resolve) { Text(access.need.action) }
        }
        return
    }

    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var networks by remember { mutableStateOf(model.monitor.scanResults()) }
    var throttled by remember { mutableStateOf(false) }
    var band by rememberSaveable { mutableStateOf(model.reading?.band ?: Band.Ghz2) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                networks = model.monitor.scanResults()
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                throttled = !model.monitor.requestScan()
                delay(SCAN_INTERVAL_MS)
            }
        }
    }

    val shown = networks.filter { it.band == band }
    val ownBssid = model.reading?.bssid
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 16.dp)) {
        item {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Nearby networks", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                TextButton({ throttled = !model.monitor.requestScan() }) { Text("Scan now") }
            }
            Text(
                if (throttled) "Android limits apps to 4 scans every 2 minutes. Showing earlier results."
                else "Rescans every 30 seconds",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                Band.entries.forEach { b ->
                    FilterChip(b == band, { band = b }, { Text("${b.label} (${networks.count { it.band == b }})") })
                }
            }
        }
        if (shown.isEmpty()) {
            item { Text("No ${band.label} networks in range.", Modifier.padding(20.dp)) }
        } else {
            item {
                SpectrumChart(shown, band, ownBssid)
                if (band == Band.Ghz2) ChannelAdvice(shown, model.reading?.ssid)
            }
            items(shown, key = { it.bssid }) { NetworkRow(it, it.bssid == ownBssid) }
        }
    }
}

@Composable
private fun ChannelAdvice(networks: List<ScannedNetwork>, ownSsid: String?) {
    val congestion = congestion24(networks, ownSsid)
    val quietest = congestion.minBy { it.value }.key
    val text = if (congestion.values.all { it == 0.0 }) "Channels 1, 6 and 11 are all clear of other networks."
    else "Channel $quietest is the quietest of 1, 6 and 11 here. Set it in your router if yours is on a busier one."
    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
}

@Composable
private fun SpectrumChart(networks: List<ScannedNetwork>, band: Band, ownBssid: String?) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val axis = when (band) {
        Band.Ghz2 -> listOf(1, 6, 11).associateBy { 2407 + it * 5 }
        Band.Ghz5 -> listOf(36, 64, 100, 128, 149, 165).associateBy { 5000 + it * 5 }
        Band.Ghz6 -> listOf(1, 49, 97, 145, 193, 233).associateBy { 5950 + it * 5 }
    }
    val low = if (band == Band.Ghz2) 2395f else band.range.first.toFloat()
    val high = band.range.last.toFloat()

    Column(Modifier.padding(horizontal = 20.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).semantics {
                contentDescription = "Channel use on ${band.label}. Details are in the list below."
            },
        ) {
            val base = size.height - 20.dp.toPx()
            fun x(mhz: Float) = (mhz - low) / (high - low) * size.width
            fun y(rssi: Int) = base * (1f - 0.92f * signalFraction(rssi.toFloat()).coerceAtLeast(0.04f))

            for (rssi in listOf(-50, -70)) {
                drawLine(colors.outlineVariant, Offset(0f, y(rssi)), Offset(size.width, y(rssi)), 1.dp.toPx())
                drawText(measurer, "$rssi", Offset(0f, y(rssi)), labelStyle.copy(color = colors.onSurfaceVariant))
            }
            clipRect(bottom = base) {
                networks.sortedBy { it.bssid == ownBssid }.forEach { n ->
                    val own = n.bssid == ownBssid
                    val left = x(n.centerMhz - n.widthMhz / 2f)
                    val right = x(n.centerMhz + n.widthMhz / 2f)
                    val shoulder = (right - left) * 0.12f
                    val shape = Path().apply {
                        moveTo(left, base)
                        lineTo(left + shoulder, y(n.rssi))
                        lineTo(right - shoulder, y(n.rssi))
                        lineTo(right, base)
                    }
                    val color = if (own) colors.tertiary else colors.primary
                    drawPath(shape, color.copy(alpha = if (own) 0.3f else 0.12f))
                    drawPath(shape, color, style = Stroke(if (own) 3.dp.toPx() else 1.5.dp.toPx()))
                }
            }
            drawLine(colors.outline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            axis.forEach { (mhz, channel) ->
                val text = measurer.measure("$channel", labelStyle)
                val tx = (x(mhz.toFloat()) - text.size.width / 2).coerceIn(0f, size.width - text.size.width)
                drawText(text, colors.onSurfaceVariant, Offset(tx, base + 2.dp.toPx()))
            }
        }
        Text(
            if (networks.any { it.bssid == ownBssid }) "Channel along the bottom, signal upward. Your network has the thick outline."
            else "Channel along the bottom, signal upward.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun NetworkRow(network: ScannedNetwork, own: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                network.ssid.ifEmpty { "Hidden network" } + if (own) " (connected)" else "",
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Channel ${channelOf(network.primaryMhz) ?: "?"}, ${network.widthMhz} MHz wide, ${network.security}",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
            Text(network.bssid, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Text("${network.rssi} dBm", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
    }
}
