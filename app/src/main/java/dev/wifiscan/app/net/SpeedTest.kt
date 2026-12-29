package dev.wifiscan.app.net

import android.net.Network
import android.os.SystemClock
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Throughput against Cloudflare's public speed test endpoints. */
class SpeedTest(private val network: Network?) {
    enum class Direction { Download, Upload }

    val bytesUsed = AtomicLong()

    /** Returns the sustained rate in Mbps, reporting a running figure through [onRate]. */
    suspend fun measure(direction: Direction, onRate: (Double) -> Unit): Double = withContext(Dispatchers.IO) {
        val moved = AtomicLong()
        val start = SystemClock.elapsedRealtime()
        val deadline = start + DURATION_MS
        var rate = 0.0
        coroutineScope {
            val workers = List(STREAMS) {
                launch {
                    while (isActive && SystemClock.elapsedRealtime() < deadline && moved.get() < MAX_BYTES) {
                        transfer(direction, deadline, moved)
                    }
                }
            }
            launch {
                var warm: Pair<Long, Long>? = null
                while (workers.any { it.isActive }) {
                    delay(200)
                    val now = SystemClock.elapsedRealtime()
                    if (now > deadline) break
                    val total = moved.get()
                    // Skip TCP slow start so short tests do not underreport.
                    if (warm == null && now - start >= WARMUP_MS) warm = now to total
                    val (t0, b0) = warm ?: (start to 0L)
                    if (now > t0) {
                        rate = (total - b0) * 8 / 1000.0 / (now - t0)
                        onRate(rate)
                    }
                }
            }
        }
        rate
    }

    private suspend fun transfer(direction: Direction, deadline: Long, moved: AtomicLong) {
        val context = currentCoroutineContext()
        val path = if (direction == Direction.Download) "__down?bytes=$CHUNK_BYTES" else "__up"
        val url = URL("https://speed.cloudflare.com/$path")
        val connection = (network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
        fun running() = context.isActive && SystemClock.elapsedRealtime() < deadline
        fun count(n: Int) {
            moved.addAndGet(n.toLong())
            bytesUsed.addAndGet(n.toLong())
        }
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.setRequestProperty("Accept-Encoding", "identity")
            val buffer = ByteArray(32 * 1024)
            if (direction == Direction.Download) {
                requireOk(connection)
                connection.inputStream.use { input ->
                    while (running()) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        count(n)
                    }
                }
            } else {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/octet-stream")
                connection.setFixedLengthStreamingMode(CHUNK_BYTES)
                val output = connection.outputStream
                var left = CHUNK_BYTES
                while (left > 0) {
                    if (!running()) return
                    val n = minOf(left, buffer.size)
                    output.write(buffer, 0, n)
                    left -= n
                    count(n)
                }
                output.close()
                requireOk(connection)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun requireOk(connection: HttpURLConnection) {
        val code = connection.responseCode
        if (code == 429) throw IOException("The test server is limiting requests. Try again in a few minutes.")
        if (code != 200) throw IOException("The test server answered with error $code.")
    }

    private companion object {
        const val DURATION_MS = 8000L
        const val WARMUP_MS = 1500L
        const val STREAMS = 4
        const val CHUNK_BYTES = 10_000_000
        const val MAX_BYTES = 400_000_000L
    }
}
