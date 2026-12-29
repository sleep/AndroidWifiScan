package dev.wifiscan.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.wifiscan.app.AppModel
import dev.wifiscan.app.Probe
import dev.wifiscan.app.R
import dev.wifiscan.app.Sample
import dev.wifiscan.app.net.pingStats
import dev.wifiscan.app.wifi.Quality
import dev.wifiscan.app.wifi.Reading
import dev.wifiscan.app.wifi.signalFraction

private const val SLOW_REPLY_MS = 150.0

fun Reading.radioSummary(): String =
    listOfNotNull(band?.label, channel?.let { "channel $it" }, standard).joinToString(", ")

@Composable
fun LiveScreen(model: AppModel) {
    val reading = model.reading
    val access = rememberLocationAccess(model.monitor)
    var naming by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    reading?.ssid ?: if (reading != null) "Connected Wi-Fi" else "Not connected",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                )
                Text(
                    reading?.radioSummary() ?: "Join the Wi-Fi network you want to test",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (reading != null && access.need != null) {
                    Text(
                        "Show network name",
                        Modifier.clickable(onClick = access.resolve).padding(vertical = 14.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconToggleButton(model.soundOn, { model.soundOn = it }) {
                Icon(
                    painterResource(if (model.soundOn) R.drawable.ic_sound_on else R.drawable.ic_sound_off),
                    contentDescription = "Beep on each new reading, higher when stronger",
                )
            }
        }

        val ink = MaterialTheme.colorScheme.onBackground
        val flash = MaterialTheme.colorScheme.tertiary
        val pulse = remember { Animatable(0f) }
        LaunchedEffect(model.readingId) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(900))
        }
        val quality = reading?.let { Quality.of(it.rssi) }
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                reading?.rssi?.toString()?.replace('-', '\u2212') ?: "?",
                style = MaterialTheme.typography.displayLarge,
                color = lerp(ink, flash, pulse.value),
            )
            Column(Modifier.padding(start = 16.dp)) {
                Text("dBm", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(quality?.label ?: "No signal", style = MaterialTheme.typography.headlineMedium)
                Text(quality?.hint.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }

        TideChart(model.history, model.best, Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp))

        RouterStrip(model.probes, model.routerAnswers, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))

        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.SpaceBetween) {
            Fact("Link speed", reading?.txMbps?.let { "$it Mbps" } ?: "Unknown")
            Column(Modifier.clickable(onClickLabel = "Reset best") { model.resetBest() }) {
                Fact("Best (tap to reset)", model.best?.let { "$it dBm" } ?: "None")
            }
        }

        val measuring = model.measurement
        if (measuring != null) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Measuring ${measuring.name}. Keep the phone still.", Modifier.weight(1f))
                    TextButton(model::cancelMeasurement) { Text("Cancel") }
                }
                LinearProgressIndicator({ measuring.progress }, Modifier.fillMaxWidth())
            }
        } else {
            Button(
                onClick = { naming = true },
                enabled = reading != null,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp).heightIn(min = 52.dp),
            ) { Text("Measure this spot") }
        }
    }

    if (naming) {
        NameSpotDialog(
            suggestion = "Spot ${model.spots.size + 1}",
            onDismiss = { naming = false },
            onStart = { naming = false; model.measureSpot(it) },
        )
    }
}

/** The last ten seconds of router pings, newest at the right edge. */
@Composable
private fun RouterStrip(probes: List<Probe>, answers: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val done = probes.filterNot { it.pending }
    val stats = pingStats(done.map { it.ms })
    val text = when {
        done.isEmpty() -> "Waiting for replies"
        !answers && done.size >= 15 -> "No replies. Your router may ignore pings."
        else -> listOfNotNull(stats.avg?.let(::formatMs), "${stats.lossPercent}% lost").joinToString(", ")
    }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Router replies", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
        Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(32.dp)) {
            val slot = size.width / AppModel.PROBE_WINDOW
            val gap = 2.dp.toPx()
            val offset = AppModel.PROBE_WINDOW - probes.size
            probes.forEachIndexed { i, probe ->
                if (probe.pending || (probe.ms == null && !answers)) return@forEachIndexed
                val fraction = probe.ms?.let { (it / SLOW_REPLY_MS).toFloat().coerceIn(0.08f, 0.8f) } ?: 1f
                val h = size.height * fraction
                drawRoundRect(
                    if (probe.ms == null) colors.error else colors.primary,
                    Offset((offset + i) * slot, size.height - h), Size(slot - gap, h), CornerRadius(1.dp.toPx()),
                )
            }
            drawLine(colors.outline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        Text(
            "Last 10 seconds. Taller is slower, full-height red is lost.",
            Modifier.padding(top = 3.dp),
            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
        )
    }
}

fun formatMs(ms: Double): String = if (ms < 10) "%.1f ms".format(ms) else "%.0f ms".format(ms)

@Composable
fun Fact(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun NameSpotDialog(suggestion: String, onDismiss: () -> Unit, onStart: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name this spot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, singleLine = true, placeholder = { Text(suggestion) })
                Text("Measuring takes 15 seconds. Hold the phone still, away from your body.")
            }
        },
        confirmButton = { TextButton({ onStart(name.trim().ifEmpty { suggestion }) }) { Text("Start measuring") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** The last minute of signal as a filled level, newest at the right edge, with a flag at the best level. */
@Composable
private fun TideChart(history: List<Sample>, best: Int?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val now = history.lastOrNull()?.time ?: 0L
    val latest = history.lastOrNull()?.rssi
    val summary = "Signal over the last minute. Now ${latest ?: "disconnected"}, best ${best ?: "none"} dBm."

    Canvas(modifier.semantics { contentDescription = summary }) {
        fun x(t: Long) = size.width * (1f - (now - t) / AppModel.HISTORY_MS.toFloat())
        fun y(rssi: Int) = size.height * (1f - 0.94f * signalFraction(rssi.toFloat()))

        val runs = mutableListOf<MutableList<Sample>>()
        var open = false
        history.forEach { s ->
            if (s.rssi == null) open = false
            else {
                if (!open) runs += mutableListOf<Sample>()
                runs.last() += s
                open = true
            }
        }
        val lines = runs.map { run ->
            Path().apply { run.forEachIndexed { i, s -> if (i == 0) moveTo(x(s.time), y(s.rssi!!)) else lineTo(x(s.time), y(s.rssi!!)) } }
        }
        runs.zip(lines).forEach { (run, line) ->
            val fill = Path().apply {
                addPath(line)
                lineTo(x(run.last().time), size.height)
                lineTo(x(run.first().time), size.height)
                close()
            }
            drawPath(fill, colors.secondaryContainer)
        }

        Quality.entries.filter { it != Quality.Poor }.forEach { q ->
            val gy = y(q.floor)
            drawLine(colors.onSurface.copy(alpha = 0.16f), Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
            val text = measurer.measure("${q.label} from ${q.floor}", labelStyle)
            drawText(text, colors.onSurface, Offset(20.dp.toPx(), gy - text.size.height - 2.dp.toPx()))
        }

        lines.forEach { drawPath(it, colors.primary, style = Stroke(3.dp.toPx())) }

        if (best != null) {
            val by = y(best)
            drawLine(
                colors.tertiary, Offset(0f, by), Offset(size.width, by), 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
            val poleX = size.width - 34.dp.toPx()
            val top = by - 26.dp.toPx()
            drawLine(colors.onSurface, Offset(poleX, by), Offset(poleX, top), 2.dp.toPx())
            drawPath(
                Path().apply {
                    moveTo(poleX, top)
                    lineTo(poleX - 18.dp.toPx(), top + 6.dp.toPx())
                    lineTo(poleX, top + 12.dp.toPx())
                    close()
                },
                colors.tertiary,
            )
        }
        if (latest != null) {
            val dot = Offset(size.width - 9.dp.toPx(), y(latest))
            drawCircle(colors.surface, 8.dp.toPx(), dot)
            drawCircle(colors.primary, 6.dp.toPx(), dot)
        }
    }
}
