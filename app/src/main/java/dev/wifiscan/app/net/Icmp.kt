package dev.wifiscan.app.net

import android.net.Network
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unprivileged ICMP echo. A socket is used instead of the ping binary because only a socket can be
 * bound to the Wi-Fi network when the phone is routing traffic over mobile data.
 */
object Icmp {
    private val sequence = AtomicInteger()

    /** Round trip in milliseconds, or null if nothing came back in time. Blocks. */
    fun ping(address: InetAddress, network: Network?, timeoutMs: Int = 1000): Double? {
        val v6 = address is Inet6Address
        val seq = sequence.incrementAndGet() and 0xffff
        return try {
            val fd = Os.socket(
                if (v6) OsConstants.AF_INET6 else OsConstants.AF_INET,
                OsConstants.SOCK_DGRAM,
                if (v6) OsConstants.IPPROTO_ICMPV6 else OsConstants.IPPROTO_ICMP,
            )
            try {
                try {
                    network?.bindSocket(fd)
                } catch (_: IOException) {
                    // An always-on VPN can forbid binding; the default route still gives an answer.
                }
                // The kernel fills in the identifier and checksum.
                val packet = ByteArray(40)
                packet[0] = if (v6) 128.toByte() else 8
                packet[6] = (seq shr 8).toByte()
                packet[7] = seq.toByte()

                val start = SystemClock.elapsedRealtimeNanos()
                Os.sendto(fd, packet, 0, packet.size, 0, address, 0)
                awaitReply(fd, if (v6) 129 else 0, seq, start, timeoutMs)
            } finally {
                Os.close(fd)
            }
        } catch (_: ErrnoException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    private fun awaitReply(
        fd: java.io.FileDescriptor, replyType: Int, seq: Int, start: Long, timeoutMs: Int,
    ): Double? {
        val buffer = ByteArray(256)
        while (true) {
            val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - start) / 1_000_000).toInt()
            if (elapsedMs >= timeoutMs) return null
            val poll = StructPollfd().apply {
                this.fd = fd
                events = OsConstants.POLLIN.toShort()
            }
            if (Os.poll(arrayOf(poll), timeoutMs - elapsedMs) == 0) return null
            val n = Os.recvfrom(fd, buffer, 0, buffer.size, 0, InetSocketAddress(0))
            val end = SystemClock.elapsedRealtimeNanos()
            val replySeq = (buffer[6].toInt() and 0xff shl 8) or (buffer[7].toInt() and 0xff)
            if (n >= 8 && (buffer[0].toInt() and 0xff) == replyType && replySeq == seq) {
                return (end - start) / 1e6
            }
        }
    }
}
