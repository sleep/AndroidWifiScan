package dev.wifiscan.app

import dev.wifiscan.app.data.summarize
import dev.wifiscan.app.net.HopReply
import dev.wifiscan.app.net.parseHop
import dev.wifiscan.app.net.parsePorts
import dev.wifiscan.app.net.pingStats
import dev.wifiscan.app.net.subnetHosts
import dev.wifiscan.app.wifi.Quality
import dev.wifiscan.app.wifi.ScannedNetwork
import dev.wifiscan.app.wifi.beepHz
import dev.wifiscan.app.wifi.channelOf
import dev.wifiscan.app.wifi.congestion24
import dev.wifiscan.app.wifi.securityOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test
    fun `quality boundaries belong to the better grade`() {
        assertEquals(Quality.Excellent, Quality.of(-50))
        assertEquals(Quality.Good, Quality.of(-51))
        assertEquals(Quality.Fair, Quality.of(-67))
        assertEquals(Quality.Poor, Quality.of(-100))
    }

    @Test
    fun `beeps rise in pitch as signal improves`() {
        assertTrue(beepHz(-40) > beepHz(-43))
        assertEquals(300.0, beepHz(-120), 0.001)
    }

    @Test
    fun `frequencies map to channels in every band`() {
        assertEquals(1, channelOf(2412))
        assertEquals(14, channelOf(2484))
        assertEquals(36, channelOf(5180))
        assertEquals(165, channelOf(5825))
        assertEquals(1, channelOf(5955))
        assertNull(channelOf(900))
    }

    private fun network(ssid: String, mhz: Int, rssi: Int) =
        ScannedNetwork(ssid, "$ssid$mhz", rssi, mhz, mhz, 20, "WPA2")

    @Test
    fun `congestion counts overlapping neighbours but not own network`() {
        val result = congestion24(
            listOf(network("a", 2412, -50), network("b", 2447, -80), network("home", 2437, -30)), "home",
        )
        assertEquals(1, result.maxBy { it.value }.key)
        assertTrue(result.getValue(11) > 0)
        assertTrue(result.getValue(6) < 1e-7)
    }

    @Test
    fun `security is read from capabilities`() {
        assertEquals("WPA2", securityOf("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"))
        assertEquals("WPA2/WPA3", securityOf("[RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals("WPA3", securityOf("[RSN-SAE-CCMP][ESS]"))
        assertEquals("Open", securityOf("[ESS]"))
    }

    @Test
    fun `ports accept lists and ranges and reject nonsense`() {
        assertEquals(listOf(80, 81, 82, 443), parsePorts("443, 80-82"))
        listOf("", "0", "70000", "90-80", "a", "1-2-3", "1-65535").forEach { assertNull(it, parsePorts(it)) }
    }

    @Test
    fun `subnet hosts skip network and broadcast and cap at 254`() {
        val ip = byteArrayOf(192.toByte(), 168.toByte(), 1, 77)
        val hosts = subnetHosts(ip, 16)
        assertEquals(254, hosts.size)
        assertEquals(listOf<Byte>(192.toByte(), 168.toByte(), 1, 1), hosts.first().toList())
        assertEquals(2, subnetHosts(ip, 30).size)
        assertTrue(subnetHosts(ip, 32).isEmpty())
    }

    @Test
    fun `trace output distinguishes intermediate hops from the target`() {
        assertEquals(HopReply("10.0.0.1", false), parseHop("From 10.0.0.1: icmp_seq=1 Time to live exceeded"))
        assertEquals(HopReply("10.0.0.1", false), parseHop("From 10.0.0.1 icmp_seq=1 Time to live exceeded"))
        assertEquals(HopReply("1.1.1.1", true), parseHop("64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=9.1 ms"))
        assertNull(parseHop("1 packets transmitted, 0 received"))
    }

    @Test
    fun `ping stats separate loss from latency`() {
        val stats = pingStats(listOf(10.0, null, 20.0, 12.0))
        assertEquals(25, stats.lossPercent)
        assertEquals(14.0, stats.avg!!, 0.001)
        assertEquals(9.0, stats.jitter!!, 0.001)
        assertNull(pingStats(listOf(null)).avg)
    }

    @Test
    fun `spot does not report loss when the router never answers`() {
        val silent = summarize(1, "Shelf", "home", null, listOf(-60, -64), emptyList(), listOf(null, null), setOf("a"))
        assertNull(silent.lossPercent)
        assertEquals(-62f, silent.avgRssi)
        val lossy = summarize(1, "Shelf", "home", null, listOf(-60), listOf(100), listOf(5.0, null), setOf("a", "b"))
        assertEquals(50, lossy.lossPercent)
        assertTrue(lossy.roamed)
    }
}
