package dev.wifiscan.app.data

import android.content.Context
import androidx.core.content.edit
import dev.wifiscan.app.net.pingStats
import org.json.JSONArray
import org.json.JSONObject

data class Spot(
    val id: Long,
    val name: String,
    val ssid: String?,
    val band: String?,
    val avgRssi: Float,
    val minRssi: Int,
    val maxRssi: Int,
    val linkMbps: Int?,
    val pingMs: Double?,
    /** Null when the router never answered, since many routers ignore pings entirely. */
    val lossPercent: Int?,
    val roamed: Boolean,
)

fun summarize(
    id: Long, name: String, ssid: String?, band: String?,
    rssi: List<Int>, linkMbps: List<Int>, pings: List<Double?>, bssids: Set<String>,
): Spot {
    val ping = pingStats(pings)
    return Spot(
        id = id, name = name, ssid = ssid, band = band,
        avgRssi = rssi.average().toFloat(),
        minRssi = rssi.min(),
        maxRssi = rssi.max(),
        linkMbps = linkMbps.takeIf { it.isNotEmpty() }?.average()?.toInt(),
        pingMs = ping.avg,
        lossPercent = if (ping.avg == null) null else ping.lossPercent,
        roamed = bssids.size > 1,
    )
}

class SpotStore(context: Context) {
    private val prefs = context.getSharedPreferences("spots", Context.MODE_PRIVATE)

    fun load(): List<Spot> {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        return List(array.length()) { array.getJSONObject(it).toSpot() }
    }

    fun save(spots: List<Spot>) {
        prefs.edit { putString(KEY, JSONArray(spots.map { it.toJson() }).toString()) }
    }

    private companion object {
        const val KEY = "spots"
    }
}

private fun Spot.toJson() = JSONObject()
    .put("id", id).put("name", name).putOpt("ssid", ssid).putOpt("band", band)
    .put("avg", avgRssi.toDouble()).put("min", minRssi).put("max", maxRssi)
    .putOpt("link", linkMbps).putOpt("ping", pingMs).putOpt("loss", lossPercent).put("roamed", roamed)

private fun JSONObject.toSpot() = Spot(
    id = getLong("id"),
    name = getString("name"),
    ssid = if (has("ssid")) getString("ssid") else null,
    band = if (has("band")) getString("band") else null,
    avgRssi = getDouble("avg").toFloat(),
    minRssi = getInt("min"),
    maxRssi = getInt("max"),
    linkMbps = if (has("link")) getInt("link") else null,
    pingMs = if (has("ping")) getDouble("ping") else null,
    lossPercent = if (has("loss")) getInt("loss") else null,
    roamed = getBoolean("roamed"),
)
