package app.subprism.data

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanTest {
    private fun ip(s: String) = InetAddress.getByName(s)
    private fun pick(vararg all: Pair<String, String>) = Lan.pick(all.map { it.first to ip(it.second) })

    @Test fun `skips vpn, mobile data, loopback and ipv6`() {
        assertEquals(
            "192.168.1.5",
            pick("lo" to "127.0.0.1", "tun0" to "172.19.0.1", "rmnet_data0" to "10.20.30.40", "wlan0" to "fe80::1", "wlan0" to "192.168.1.5"),
        )
        assertNull(pick("tun0" to "172.19.0.1", "rmnet_data0" to "10.20.30.40", "ccmni1" to "10.1.1.1"))
    }

    @Test fun `hotspot works, wifi wins when both are on`() {
        assertEquals("192.168.43.1", pick("swlan0" to "192.168.43.1"))
        assertEquals("10.0.0.8", pick("ap0" to "192.168.43.1", "wlan0" to "10.0.0.8"))
    }

    @Test fun `only answers this phone and the local network`() {
        listOf("127.0.0.1", "::1", "192.168.1.9", "10.0.0.2", "172.16.3.4", "fe80::2").forEach { assertTrue(it, Lan.allows(ip(it))) }
        listOf("8.8.8.8", "2409:8a00::1", "172.32.0.1").forEach { assertFalse(it, Lan.allows(ip(it))) }
    }
}
