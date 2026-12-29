package dev.wifiscan.app.wifi

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Parcel
import androidx.core.location.LocationManagerCompat
import java.net.Inet4Address
import java.net.InetAddress

data class Reading(
    val rssi: Int,
    val ssid: String?,
    val bssid: String?,
    val mhz: Int,
    val txMbps: Int?,
    val rxMbps: Int?,
    val standard: String?,
    /** Changes whenever Android refreshes the radio statistics, even if [rssi] stays the same. */
    val fingerprint: Int,
) {
    val band get() = Band.of(mhz)
    val channel get() = channelOf(mhz)
}

data class LocalNet(
    val network: Network,
    val interfaceName: String?,
    val address: Inet4Address?,
    val prefix: Int,
    val gateway: InetAddress?,
    val dns: List<InetAddress>,
)

class WifiMonitor(private val context: Context) {
    val wifi: WifiManager = context.getSystemService(WifiManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    @Volatile
    var local: LocalNet? = null
        private set

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
            local = properties.toLocalNet(network)
        }

        override fun onLost(network: Network) {
            if (local?.network == network) local = null
        }
    }

    fun start() {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        connectivity.registerNetworkCallback(request, callback)
    }

    fun stop() {
        connectivity.unregisterNetworkCallback(callback)
        local = null
    }

    fun hasLocationPermission() =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun isLocationOn() =
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    fun internetUsesWifi(): Boolean =
        connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

    // The NetworkCallback replacement only reports changes, so it cannot be polled for a live trace.
    @Suppress("DEPRECATION")
    fun read(): Reading? {
        val info = wifi.connectionInfo ?: return null
        if (info.networkId == -1 && local == null) return null
        if (info.rssi <= -127 || info.rssi >= 0) return null
        return Reading(
            rssi = info.rssi,
            ssid = info.ssid?.takeIf { it != WifiManager.UNKNOWN_SSID }?.removeSurrounding("\""),
            bssid = info.bssid?.takeIf { it != "02:00:00:00:00:00" },
            mhz = info.frequency,
            txMbps = (if (Build.VERSION.SDK_INT >= 29) info.txLinkSpeedMbps else info.linkSpeed)
                .takeIf { it > 0 },
            rxMbps = if (Build.VERSION.SDK_INT >= 29) info.rxLinkSpeedMbps.takeIf { it > 0 } else null,
            standard = info.standardName(),
            fingerprint = info.fingerprint(),
        )
    }

    @Suppress("DEPRECATION")
    fun scanResults(): List<ScannedNetwork> {
        if (!hasLocationPermission()) return emptyList()
        return try {
            wifi.scanResults.map { it.toScannedNetwork() }.sortedByDescending { it.rssi }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /** Returns false when Android refuses the scan, normally because of its rate limit. */
    @Suppress("DEPRECATION")
    fun requestScan(): Boolean = wifi.startScan()
}

private fun LinkProperties.toLocalNet(network: Network): LocalNet {
    val v4 = linkAddresses.firstOrNull { it.address is Inet4Address }
    val gateways = routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway }
        .filterNot { it.isAnyLocalAddress }
    return LocalNet(
        network = network,
        interfaceName = interfaceName,
        address = v4?.address as Inet4Address?,
        prefix = v4?.prefixLength ?: 24,
        gateway = gateways.firstOrNull { it is Inet4Address } ?: gateways.firstOrNull(),
        dns = dnsServers,
    )
}

// There is no public timestamp for a signal reading. The parcelled form includes packet rates that
// are recalculated on every refresh, so its content works as one.
private fun WifiInfo.fingerprint(): Int {
    val parcel = Parcel.obtain()
    return try {
        writeToParcel(parcel, 0)
        parcel.marshall().contentHashCode()
    } catch (_: RuntimeException) {
        31 * rssi + linkSpeed
    } finally {
        parcel.recycle()
    }
}

private fun WifiInfo.standardName(): String? {
    if (Build.VERSION.SDK_INT < 30) return null
    return when (wifiStandard) {
        ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4"
        ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5"
        ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6"
        ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7"
        ScanResult.WIFI_STANDARD_LEGACY -> "Wi-Fi a/b/g"
        else -> null
    }
}

@Suppress("DEPRECATION")
private fun ScanResult.toScannedNetwork(): ScannedNetwork {
    val width = when (channelWidth) {
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        ScanResult.CHANNEL_WIDTH_80MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ -> 160
        ScanResult.CHANNEL_WIDTH_320MHZ -> 320
        else -> 20
    }
    return ScannedNetwork(
        ssid = SSID.orEmpty(),
        bssid = BSSID.orEmpty(),
        rssi = level,
        primaryMhz = frequency,
        centerMhz = if (width == 20 || centerFreq0 == 0) frequency else centerFreq0,
        widthMhz = width,
        security = securityOf(capabilities.orEmpty()),
    )
}
