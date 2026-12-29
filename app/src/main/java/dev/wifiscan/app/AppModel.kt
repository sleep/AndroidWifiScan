package dev.wifiscan.app

import android.app.Application
import android.net.Network
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.wifiscan.app.data.Spot
import dev.wifiscan.app.data.SpotStore
import dev.wifiscan.app.data.summarize
import dev.wifiscan.app.net.ping
import dev.wifiscan.app.wifi.LocalNet
import dev.wifiscan.app.wifi.Reading
import dev.wifiscan.app.wifi.WifiMonitor
import dev.wifiscan.app.wifi.beepHz
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Sample(val time: Long, val rssi: Int?)
data class Probe(val id: Long, val pending: Boolean, val ms: Double?)
data class Measurement(val name: String, val progress: Float)

class AppModel(app: Application) : AndroidViewModel(app) {
    val monitor = WifiMonitor(app)
    private val store = SpotStore(app)

    var reading by mutableStateOf<Reading?>(null)
        private set
    var local by mutableStateOf<LocalNet?>(null)
        private set
    var internetUsesWifi by mutableStateOf(true)
        private set
    var best by mutableStateOf<Int?>(null)
        private set

    /** Increments when Android delivers a new signal reading, about every three seconds. */
    var readingId by mutableStateOf(0)
        private set
    val probes = mutableStateListOf<Probe>()

    /** False until the current router replies once, since some routers ignore pings. */
    var routerAnswers by mutableStateOf(false)
        private set
    var liveVisible = true
    var soundOn by mutableStateOf(false)
    val history = mutableStateListOf<Sample>()

    var spots by mutableStateOf(store.load())
        private set
    var measurement by mutableStateOf<Measurement?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    private var measureJob: Job? = null
    private var spotPings: MutableList<Double?>? = null

    /** Runs for as long as the app is on screen. */
    suspend fun observe() {
        monitor.start()
        try {
            coroutineScope {
                launch { pollSignal() }
                launch { probeRouter() }
                launch { beep() }
            }
        } finally {
            cancelMeasurement()
            monitor.stop()
        }
    }

    private suspend fun pollSignal() {
        while (true) {
            val (next, onWifi) = withContext(Dispatchers.Default) {
                monitor.read() to monitor.internetUsesWifi()
            }
            if (next?.ssid != null && reading?.ssid != null && next.ssid != reading?.ssid) resetBest()
            val fresh = next != null && next.fingerprint != reading?.fingerprint
            reading = next
            if (fresh) readingId++
            local = monitor.local
            internetUsesWifi = onWifi
            val now = SystemClock.elapsedRealtime()
            history += Sample(now, next?.rssi)
            while (history.first().time < now - HISTORY_MS - 2000) history.removeAt(0)
            next?.rssi?.let { best = maxOf(best ?: it, it) }
            delay(POLL_MS)
        }
    }

    /** Pings the router on a fixed beat, without waiting for slow replies to come back. */
    private suspend fun probeRouter() = coroutineScope {
        var id = 0L
        var network: Network? = null
        while (true) {
            val net = monitor.local
            if (net?.network != network) {
                network = net?.network
                probes.clear()
                routerAnswers = false
            }
            val gateway = net?.gateway
            if (gateway != null && (liveVisible || measurement != null)) {
                val probe = Probe(id++, pending = true, ms = null)
                probes += probe
                if (probes.size > PROBE_WINDOW) probes.removeAt(0)
                launch {
                    val ms = ping(gateway, net.network)
                    if (net.network != network) return@launch
                    if (ms != null) routerAnswers = true
                    spotPings?.add(ms)
                    val index = probes.indexOfFirst { it.id == probe.id }
                    if (index >= 0) probes[index] = Probe(probe.id, pending = false, ms = ms)
                }
            }
            delay(PROBE_MS)
        }
    }

    private suspend fun beep() {
        val beeper = try {
            Beeper()
        } catch (_: RuntimeException) {
            return
        }
        try {
            snapshotFlow { readingId }.drop(1).collect {
                val rssi = reading?.rssi
                if (soundOn && rssi != null) beeper.play(beepHz(rssi))
            }
        } finally {
            beeper.release()
        }
    }

    fun resetBest() {
        best = reading?.rssi
    }

    fun measureSpot(name: String) {
        if (measurement != null) return
        measurement = Measurement(name, 0f)
        measureJob = viewModelScope.launch {
            try {
                val spot = collectSpot(name)
                if (spot == null) {
                    message = "Wi-Fi dropped while measuring $name, so nothing was saved."
                } else {
                    spots = spots + spot
                    store.save(spots)
                    message = "Saved $name at ${spot.avgRssi.toInt()} dBm."
                }
            } finally {
                spotPings = null
                measurement = null
            }
        }
    }

    private suspend fun collectSpot(name: String): Spot? {
        val rssi = mutableListOf<Int>()
        val link = mutableListOf<Int>()
        val pings = mutableListOf<Double?>()
        val bssids = mutableSetOf<String>()
        spotPings = pings
        val first = reading
        val start = SystemClock.elapsedRealtime()
        var lost = false
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - start
            if (elapsed >= MEASURE_MS) break
            val current = reading
            if (current == null || current.ssid != first?.ssid) {
                lost = true
                break
            }
            rssi += current.rssi
            current.txMbps?.let { link += it }
            current.bssid?.let { bssids += it }
            measurement = Measurement(name, elapsed / MEASURE_MS.toFloat())
            delay(POLL_MS)
        }
        return if (lost) null
        else summarize(System.currentTimeMillis(), name, first?.ssid, first?.band?.label, rssi, link, pings, bssids)
    }

    fun cancelMeasurement() {
        measureJob?.cancel()
    }

    fun deleteSpot(id: Long) {
        spots = spots.filterNot { it.id == id }
        store.save(spots)
    }

    companion object {
        const val HISTORY_MS = 60_000L
        const val POLL_MS = 250L
        const val PROBE_MS = 200L
        const val PROBE_WINDOW = 50
        const val MEASURE_MS = 15_000L
    }
}
