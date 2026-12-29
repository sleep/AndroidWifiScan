package dev.wifiscan.app.wifi

enum class Quality(val label: String, val hint: String, val floor: Int) {
    Excellent("Excellent", "Full speed for anything", -50),
    Good("Good", "Solid for 4K and gaming", -60),
    Fair("Fair", "Fine for video calls", -67),
    Weak("Weak", "Browsing works, calls may stutter", -75),
    Poor("Poor", "Expect dropouts", Int.MIN_VALUE);

    companion object {
        fun of(rssi: Int): Quality = entries.first { rssi >= it.floor }
    }
}

const val RSSI_MIN = -90
const val RSSI_MAX = -30

fun signalFraction(rssi: Float): Float =
    ((rssi - RSSI_MIN) / (RSSI_MAX - RSSI_MIN)).coerceIn(0f, 1f)

/** Pitch of the guide beep, rising two and a half octaves from weakest to strongest. */
fun beepHz(rssi: Int): Double = 300 * Math.pow(2.0, 2.5 * signalFraction(rssi.toFloat()))

enum class Band(val label: String, val range: IntRange) {
    Ghz2("2.4 GHz", 2400..2500),
    Ghz5("5 GHz", 5150..5895),
    Ghz6("6 GHz", 5925..7125);

    companion object {
        fun of(mhz: Int): Band? = entries.firstOrNull { mhz in it.range }
    }
}

fun channelOf(mhz: Int): Int? = when (mhz) {
    2484 -> 14
    in 2412..2472 -> (mhz - 2407) / 5
    in 5160..5885 -> (mhz - 5000) / 5
    5935 -> 2
    in 5955..7115 -> (mhz - 5950) / 5
    else -> null
}

data class ScannedNetwork(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val primaryMhz: Int,
    val centerMhz: Int,
    val widthMhz: Int,
    val security: String,
) {
    val band get() = Band.of(primaryMhz)
    val channel get() = channelOf(primaryMhz)
}

fun securityOf(capabilities: String): String = when {
    "SAE" in capabilities && "PSK" in capabilities -> "WPA2/WPA3"
    "SAE" in capabilities -> "WPA3"
    "EAP" in capabilities -> "Enterprise"
    "WPA2" in capabilities || "RSN" in capabilities && "PSK" in capabilities -> "WPA2"
    "WPA" in capabilities -> "WPA"
    "WEP" in capabilities -> "WEP (insecure)"
    "OWE" in capabilities -> "Enhanced open"
    else -> "Open"
}

/**
 * Total received power in milliwatts from networks overlapping each non-overlapping 2.4 GHz
 * channel (1, 6, 11). Networks named [ownSsid] are excluded, since they move with the router.
 */
fun congestion24(networks: List<ScannedNetwork>, ownSsid: String?): Map<Int, Double> =
    listOf(1, 6, 11).associateWith { ch ->
        val center = 2407 + ch * 5
        networks
            .filter { it.band == Band.Ghz2 && (ownSsid == null || it.ssid != ownSsid) }
            .filter { kotlin.math.abs(it.centerMhz - center) < 10 + it.widthMhz / 2 }
            .sumOf { Math.pow(10.0, it.rssi / 10.0) }
    }
