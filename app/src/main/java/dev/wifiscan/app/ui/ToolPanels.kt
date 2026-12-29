package dev.wifiscan.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.wifiscan.app.AppModel
import dev.wifiscan.app.net.COMMON_PORTS
import dev.wifiscan.app.net.Device
import dev.wifiscan.app.net.Hop
import dev.wifiscan.app.net.PortResult
import dev.wifiscan.app.net.PortState
import dev.wifiscan.app.net.SERVICE_NAMES
import dev.wifiscan.app.net.SpeedTest
import dev.wifiscan.app.net.checkPorts
import dev.wifiscan.app.net.findDevices
import dev.wifiscan.app.net.parsePorts
import dev.wifiscan.app.net.ping
import dev.wifiscan.app.net.pingStats
import dev.wifiscan.app.net.resolve
import dev.wifiscan.app.net.subnetHosts
import dev.wifiscan.app.net.traceRoute
import java.net.InetAddress
import kotlinx.coroutines.delay

private const val INTERNET_PROBE = "1.1.1.1"
private const val PING_HISTORY = 60

private fun formatMbps(rate: Double) = if (rate < 10) "%.1f".format(rate) else "%.0f".format(rate)

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun SpeedPanel(model: AppModel) {
    val run = rememberToolRun()
    var down by remember { mutableStateOf<Double?>(null) }
    var up by remember { mutableStateOf<Double?>(null) }
    var delayMs by remember { mutableStateOf<Double?>(null) }
    var used by remember { mutableStateOf(0L) }
    val net = model.local?.network

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(32.dp)) {
        listOf("Download" to down, "Upload" to up).forEach { (label, rate) ->
            Column {
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(rate?.let(::formatMbps) ?: "0", style = MaterialTheme.typography.displayMedium)
                Text("Mbps")
            }
        }
    }
    if (delayMs != null) ResultRow("Internet delay", formatMs(delayMs!!))
    if (used > 0) ResultRow("Data used", "${used / 1_000_000} MB")
    RunButton(run, "Start speed test", enabled = net != null) {
        down = null
        up = null
        delayMs = null
        used = 0
        run.start {
            val test = SpeedTest(net)
            val target = InetAddress.getByName(INTERNET_PROBE)
            delayMs = pingStats(List(5) { ping(target, net) }).avg
            down = test.measure(SpeedTest.Direction.Download) { down = it; used = test.bytesUsed.get() }
            up = test.measure(SpeedTest.Direction.Upload) { up = it; used = test.bytesUsed.get() }
            used = test.bytesUsed.get()
        }
    }
    if (net == null) Note("Connect to Wi-Fi to run a speed test.")
    Note("Runs over Wi-Fi for about 20 seconds using Cloudflare's test servers, which see your public IP address. Fast connections can use up to 800 MB.")
}

@Composable
fun PingPanel(model: AppModel) {
    val run = rememberToolRun()
    val router = model.local?.gateway?.hostAddress
    var host by rememberSaveable { mutableStateOf(router ?: INTERNET_PROBE) }
    val replies = remember { mutableStateListOf<Double?>() }
    fun start() {
        replies.clear()
        val net = model.local?.network
        run.start {
            val address = resolve(host, net).first()
            while (true) {
                replies += ping(address, net)
                delay(500)
            }
        }
    }

    InputField(host, { host = it }, "Host or IP address", ::start)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (router != null) AssistChip({ host = router; start() }, { Text("Router") })
        AssistChip({ host = INTERNET_PROBE; start() }, { Text("Internet") })
    }
    RunButton(run, "Start ping", host.isNotBlank(), ::start)
    if (replies.isNotEmpty()) {
        val stats = pingStats(replies)
        PingChart(replies.takeLast(PING_HISTORY))
        ResultRow("Average", stats.avg?.let(::formatMs) ?: "No replies")
        ResultRow("Fastest and slowest", if (stats.min != null) "${formatMs(stats.min)}, ${formatMs(stats.max!!)}" else "No replies")
        ResultRow("Jitter", stats.jitter?.let(::formatMs) ?: "Not enough replies")
        ResultRow("Lost", "${stats.lost} of ${stats.sent} (${stats.lossPercent}%)")
    }
    Note("If the router is fast but the internet is slow, the problem is your provider and not your Wi-Fi.")
}

@Composable
private fun PingChart(replies: List<Double?>) {
    val colors = MaterialTheme.colorScheme
    val top = maxOf(20.0, replies.filterNotNull().maxOrNull() ?: 0.0)
    Column {
        Note("Last $PING_HISTORY pings, top of chart is ${formatMs(top)}. Full-height red bars are lost.")
        Canvas(
            Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "Ping times, summarized below" },
        ) {
            val slot = size.width / PING_HISTORY
            val gap = 2.dp.toPx()
            replies.forEachIndexed { i, ms ->
                val h = if (ms == null) size.height else (size.height * (ms / top).toFloat()).coerceAtLeast(2.dp.toPx())
                drawRoundRect(
                    if (ms == null) colors.error else colors.primary,
                    Offset(i * slot, size.height - h), Size(slot - gap, h), CornerRadius(1.dp.toPx()),
                )
            }
            drawLine(colors.outline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
    }
}

@Composable
fun DevicesPanel(model: AppModel) {
    val run = rememberToolRun()
    val local = model.local
    val found = remember { mutableStateListOf<Device>() }
    var progress by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(false) }

    RunButton(run, "Find devices", local?.address != null) {
        found.clear()
        progress = 0f
        finished = false
        val net = local!!
        val total = subnetHosts(net.address!!.address, net.prefix).size.coerceAtLeast(1)
        run.start {
            findDevices(net) { progress = it / total.toFloat() }.collect { found += it }
            finished = true
        }
    }
    if (local?.address == null) Note("Connect to Wi-Fi to look for devices.")
    if (run.running) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
    if (finished) Text("${found.size} found", style = MaterialTheme.typography.titleMedium)
    found.sortedBy { it.address.address.last().toInt() and 0xff }.forEach {
        val role = when (it.address) {
            local?.gateway -> "Router"
            local?.address -> "This phone"
            else -> null
        }
        ResultRow(
            listOfNotNull(role, it.name).joinToString(", ").ifEmpty { "Unnamed device" },
            it.address.hostAddress.orEmpty(),
            it.pingMs?.let { ms -> "Replied in ${formatMs(ms)}" },
        )
    }
    if (finished) Note("Sleeping devices and ones that ignore probes will not appear. Names come from your router, if it shares them.")
    if (finished && local != null && local.prefix < 24) Note("This is a large network. Only the 254 addresses nearest yours were checked.")
}

@Composable
fun TracePanel(model: AppModel) {
    val run = rememberToolRun()
    var host by rememberSaveable { mutableStateOf(INTERNET_PROBE) }
    val hops = remember { mutableStateListOf<Hop>() }
    var finished by remember { mutableStateOf(false) }
    fun start() {
        hops.clear()
        finished = false
        val net = model.local?.network
        run.start {
            traceRoute(resolve(host, net).first(), net).collect { hops += it }
            finished = true
        }
    }

    InputField(host, { host = it }, "Host or IP address", ::start)
    RunButton(run, "Trace", host.isNotBlank(), ::start)
    if (!model.internetUsesWifi) Note("Your phone is not using Wi-Fi for internet right now, so this trace follows its other connection.")
    hops.forEach { hop ->
        ResultRow("${hop.ttl}", hop.address ?: "No reply", hop.pingMs?.let { "Replied in ${formatMs(it)}" })
    }
    if (finished) Text(if (hops.lastOrNull()?.reached == true) "Reached $host" else "Gave up after ${hops.size} hops")
}

@Composable
fun PortsPanel(model: AppModel) {
    val run = rememberToolRun()
    var host by rememberSaveable { mutableStateOf(model.local?.gateway?.hostAddress.orEmpty()) }
    var portText by rememberSaveable { mutableStateOf("") }
    val results = remember { mutableStateListOf<PortResult>() }
    var finished by remember { mutableStateOf(false) }
    val ports = if (portText.isBlank()) COMMON_PORTS else parsePorts(portText)
    fun start() {
        if (ports == null || host.isBlank()) return
        results.clear()
        finished = false
        val net = model.local?.network
        run.start {
            checkPorts(resolve(host, net).first(), ports, net).collect { results += it }
            finished = true
        }
    }

    InputField(host, { host = it }, "Host or IP address", ::start)
    InputField(portText, { portText = it }, "Ports, such as 80, 8000-8010", ::start)
    Note(
        if (ports == null) "Use numbers from 1 to 65535, at most 1024 at a time."
        else if (portText.isBlank()) "Leave ports empty to check ${COMMON_PORTS.size} common ones." else "${ports.size} to check",
    )
    RunButton(run, "Check ports", ports != null && host.isNotBlank(), ::start)
    if (run.running && ports != null) LinearProgressIndicator({ results.size / ports.size.toFloat() }, Modifier.fillMaxWidth())
    results.filter { it.state == PortState.Open }.sortedBy { it.port }.forEach {
        ResultRow("${it.port}" + (SERVICE_NAMES[it.port]?.let { name -> ", $name" } ?: ""), it.state.label)
    }
    if (finished) {
        val counts = results.groupingBy { it.state }.eachCount()
        Text(PortState.entries.joinToString(", ") { "${counts[it] ?: 0} ${it.label.lowercase()}" })
    }
}

@Composable
fun DnsPanel(model: AppModel) {
    val run = rememberToolRun()
    var host by rememberSaveable { mutableStateOf("") }
    var answer by remember { mutableStateOf<Pair<List<InetAddress>, Double>?>(null) }
    fun start() {
        if (host.isBlank()) return
        answer = null
        run.start {
            val begin = System.nanoTime()
            val addresses = resolve(host, model.local?.network)
            answer = addresses to (System.nanoTime() - begin) / 1e6
        }
    }

    InputField(host, { host = it }, "Name, such as example.com", ::start)
    RunButton(run, "Look up", host.isNotBlank(), ::start)
    answer?.let { (addresses, ms) ->
        ResultRow("Answered in", formatMs(ms))
        addresses.forEach { ResultRow(if (it is java.net.Inet4Address) "IPv4" else "IPv6", it.hostAddress.orEmpty()) }
        Note("Repeat lookups are faster because Android remembers answers.")
    }
}

@Composable
fun ConnectionPanel(model: AppModel) {
    val reading = model.reading
    val local = model.local
    if (reading == null && local == null) {
        Text("Not connected to Wi-Fi.")
        return
    }
    val access = rememberLocationAccess(model.monitor)
    ResultRow("Network", reading?.ssid ?: if (access.need != null) "Needs location access" else "Unknown")
    ResultRow("Access point", reading?.bssid ?: "Unknown")
    ResultRow("Radio", reading?.radioSummary()?.ifEmpty { null } ?: "Unknown")
    ResultRow("Signal", reading?.let { "${it.rssi} dBm" } ?: "Unknown")
    ResultRow("Send speed", reading?.txMbps?.let { "$it Mbps" } ?: "Unknown")
    ResultRow("Receive speed", reading?.rxMbps?.let { "$it Mbps" } ?: "Unknown")
    ResultRow("IP address", local?.address?.let { "${it.hostAddress}/${local.prefix}" } ?: "Unknown")
    ResultRow("Router", local?.gateway?.hostAddress ?: "Unknown")
    ResultRow("DNS", local?.dns?.joinToString("\n") { it.hostAddress.orEmpty() }?.ifEmpty { null } ?: "Unknown")
    ResultRow("Interface", local?.interfaceName ?: "Unknown")
    ResultRow("Internet goes through", if (model.internetUsesWifi) "Wi-Fi" else "Another connection")
}
