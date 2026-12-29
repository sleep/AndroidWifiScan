package dev.wifiscan.app.net

import android.net.Network
import dev.wifiscan.app.wifi.LocalNet
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class PortState(val label: String) { Open("Open"), Closed("Closed"), Silent("No response") }

data class PortResult(val port: Int, val state: PortState)
data class Device(val address: InetAddress, val name: String?, val pingMs: Double?)
data class Hop(val ttl: Int, val address: String?, val pingMs: Double?, val reached: Boolean)

val COMMON_PORTS = listOf(21, 22, 23, 53, 80, 139, 443, 445, 554, 631, 1883, 3389, 5000, 5900, 8080, 8123, 8443, 9100, 32400)

val SERVICE_NAMES = mapOf(
    21 to "FTP", 22 to "SSH", 23 to "Telnet", 53 to "DNS", 80 to "HTTP", 139 to "NetBIOS",
    443 to "HTTPS", 445 to "File sharing", 554 to "Camera stream", 631 to "Printer", 1883 to "MQTT",
    3389 to "Remote desktop", 5000 to "UPnP or NAS", 5900 to "Screen sharing", 8080 to "HTTP alternate",
    8123 to "Home Assistant", 8443 to "HTTPS alternate", 9100 to "Printer", 32400 to "Plex",
)

private val PRESENCE_PORTS = listOf(80, 443, 445, 22, 62078)

suspend fun resolve(host: String, network: Network?): List<InetAddress> = withContext(Dispatchers.IO) {
    val name = host.trim()
    (network?.getAllByName(name) ?: InetAddress.getAllByName(name)).sortedBy { it !is Inet4Address }
}

suspend fun ping(address: InetAddress, network: Network?, timeoutMs: Int = 1000): Double? =
    withContext(Dispatchers.IO) { Icmp.ping(address, network, timeoutMs) }

private fun probe(address: InetAddress, port: Int, network: Network?, timeoutMs: Int): PortState = try {
    Socket().use {
        try {
            network?.bindSocket(it)
        } catch (_: IOException) {
            // Same VPN restriction as in Icmp.ping.
        }
        it.connect(InetSocketAddress(address, port), timeoutMs)
    }
    PortState.Open
} catch (_: SocketTimeoutException) {
    PortState.Silent
} catch (e: ConnectException) {
    if ("ECONNREFUSED" in e.message.orEmpty()) PortState.Closed else PortState.Silent
} catch (_: IOException) {
    PortState.Silent
}

fun checkPorts(address: InetAddress, ports: List<Int>, network: Network?): Flow<PortResult> = channelFlow {
    val gate = Semaphore(32)
    for (port in ports) launch {
        gate.withPermit { send(PortResult(port, probe(address, port, network, 1500))) }
    }
}.flowOn(Dispatchers.IO)

/** Emits each device as it answers. [onProgress] gets the number of addresses checked so far. */
fun findDevices(local: LocalNet, onProgress: (Int) -> Unit): Flow<Device> = channelFlow {
    val own = local.address ?: return@channelFlow
    val gate = Semaphore(40)
    val checked = java.util.concurrent.atomic.AtomicInteger()
    for (bytes in subnetHosts(own.address, local.prefix)) launch {
        gate.withPermit {
            val address = InetAddress.getByAddress(bytes)
            val rtt = Icmp.ping(address, local.network, 700)
            if (rtt != null || address == own || answersTcp(address, local.network)) {
                val name = address.canonicalHostName.takeIf { it != address.hostAddress }
                send(Device(address, name, rtt))
            }
            onProgress(checked.incrementAndGet())
        }
    }
}.flowOn(Dispatchers.IO)

// Many phones and PCs drop pings but still accept or refuse a TCP connection.
private suspend fun answersTcp(address: InetAddress, network: Network): Boolean = coroutineScope {
    PRESENCE_PORTS
        .map { port -> async { probe(address, port, network, 500) != PortState.Silent } }
        .awaitAll()
        .any { it }
}

fun traceRoute(target: InetAddress, network: Network?, maxHops: Int = 30): Flow<Hop> = flow {
    for (ttl in 1..maxHops) {
        val binary = if (target is Inet4Address) "/system/bin/ping" else "/system/bin/ping6"
        val output = runInterruptible {
            val process = ProcessBuilder(binary, "-n", "-c", "1", "-W", "2", "-t", "$ttl", target.hostAddress)
                .redirectErrorStream(true).start()
            try {
                process.inputStream.bufferedReader().readText().also { process.waitFor(1, TimeUnit.SECONDS) }
            } finally {
                process.destroy()
            }
        }
        val reply = parseHop(output)
        val rtt = reply?.let { Icmp.ping(InetAddress.getByName(it.address), network, 1000) }
        val reached = reply?.reached == true
        emit(Hop(ttl, reply?.address, rtt, reached))
        if (reached) return@flow
    }
}.flowOn(Dispatchers.IO)
