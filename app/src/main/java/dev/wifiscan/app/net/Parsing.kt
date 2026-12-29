package dev.wifiscan.app.net

/** Accepts "80, 443 8000-8010". Returns null if anything is malformed or out of range. */
fun parsePorts(text: String, limit: Int = 1024): List<Int>? {
    val ports = sortedSetOf<Int>()
    for (part in text.split(',', ' ').filter { it.isNotBlank() }) {
        val bounds = part.split('-').map { it.toIntOrNull() ?: return null }
        if (bounds.size > 2 || bounds.any { it !in 1..65535 } || bounds.first() > bounds.last()) return null
        if (bounds.last() - bounds.first() >= limit) return null
        ports += bounds.first()..bounds.last()
    }
    return ports.toList().takeIf { it.isNotEmpty() && it.size <= limit }
}

/** Host addresses in the subnet of [address], narrowed to its surrounding /24 on larger networks. */
fun subnetHosts(address: ByteArray, prefix: Int): List<ByteArray> {
    val bits = maxOf(prefix, 24)
    if (bits > 30) return emptyList()
    val ip = address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xff) }
    val size = 1 shl (32 - bits)
    val base = ip and (size - 1).inv()
    return (1 until size - 1).map { host ->
        val v = base + host
        byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    }
}

private val HOP = Regex("""[Ff]rom ([0-9a-fA-F.:]+?):? icmp_seq""")
private val REPLY = Regex("""bytes from ([0-9a-fA-F.:]+?):? icmp_seq""")

data class HopReply(val address: String, val reached: Boolean)

fun parseHop(pingOutput: String): HopReply? =
    REPLY.find(pingOutput)?.let { HopReply(it.groupValues[1], true) }
        ?: HOP.find(pingOutput)?.let { HopReply(it.groupValues[1], false) }

data class PingStats(val sent: Int, val lost: Int, val min: Double?, val avg: Double?, val max: Double?, val jitter: Double?) {
    val lossPercent get() = if (sent == 0) 0 else lost * 100 / sent
}

fun pingStats(replies: List<Double?>): PingStats {
    val ok = replies.filterNotNull()
    return PingStats(
        sent = replies.size,
        lost = replies.size - ok.size,
        min = ok.minOrNull(),
        avg = ok.average().takeUnless { it.isNaN() },
        max = ok.maxOrNull(),
        jitter = ok.zipWithNext { a, b -> kotlin.math.abs(a - b) }.average().takeUnless { it.isNaN() },
    )
}
