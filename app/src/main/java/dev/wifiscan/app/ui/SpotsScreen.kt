package dev.wifiscan.app.ui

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.wifiscan.app.AppModel
import dev.wifiscan.app.R
import dev.wifiscan.app.data.Spot
import dev.wifiscan.app.wifi.Quality
import dev.wifiscan.app.wifi.signalFraction
import kotlin.math.roundToInt

private const val NOTABLE_LOSS_PERCENT = 5

@Composable
fun SpotsScreen(model: AppModel, onGoLive: () -> Unit) {
    if (model.spots.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Text("Find the best spot", style = MaterialTheme.typography.headlineMedium)
            HowTo("Placing a device", "Walk to each place it could go and measure there. The strongest spot wins.")
            HowTo("Moving the router", "Stay where you need Wi-Fi. Move the router, reconnect, and measure again for each position.")
            HowTo("Adding a repeater or mesh unit", "Put it about halfway, where the signal is still around \u221260 to \u221267 dBm. A repeater in a dead zone only repeats a bad signal.")
            Button(onGoLive) { Text("Go to live signal") }
        }
        return
    }
    val groups = model.spots.groupBy { it.ssid }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp)) {
        groups.forEach { (ssid, spots) ->
            val ranked = spots.sortedByDescending { it.avgRssi }
            item(key = "header-$ssid") {
                Column(Modifier.padding(bottom = 12.dp)) {
                    Text("Best so far: ${ranked.first().name}", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${ssid ?: "Unnamed network"}, ranked by average signal",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(ranked, key = { it.id }) { spot ->
                SpotRow(spot, spot === ranked.first(), ranked.first().avgRssi) { model.deleteSpot(spot.id) }
            }
        }
    }
}

@Composable
private fun HowTo(title: String, body: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body)
    }
}

@Composable
private fun SpotRow(spot: Spot, isBest: Boolean, bestRssi: Float, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(spot.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val behind = (bestRssi - spot.avgRssi).roundToInt()
                Text(
                    "${spot.avgRssi.roundToInt()} dBm" + if (behind > 0) " ($behind behind)" else "",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Canvas(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(10.dp)) {
                val radius = CornerRadius(4.dp.toPx())
                drawRoundRect(colors.surfaceContainerHighest, cornerRadius = radius)
                drawRoundRect(
                    if (isBest) colors.tertiary else colors.primary,
                    Offset.Zero,
                    Size(size.width * signalFraction(spot.avgRssi).coerceAtLeast(0.02f), size.height),
                    radius,
                )
            }
            val details = listOfNotNull(
                Quality.of(spot.avgRssi.roundToInt()).label,
                "${spot.minRssi} to ${spot.maxRssi}",
                spot.band,
                spot.linkMbps?.let { "$it Mbps link" },
                spot.pingMs?.let { "router ${formatMs(it)}" },
            )
            Text(details.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if ((spot.lossPercent ?: 0) >= NOTABLE_LOSS_PERCENT) {
                Text(
                    "Unreliable: ${spot.lossPercent}% of pings to the router were lost",
                    style = MaterialTheme.typography.bodyMedium, color = colors.error,
                )
            }
            if (spot.roamed) {
                Text(
                    "Switched access point while measuring. Measure again.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.error,
                )
            }
        }
        IconButton(onDelete) {
            Icon(painterResource(R.drawable.ic_delete), "Delete ${spot.name}", tint = colors.onSurfaceVariant)
        }
    }
}
