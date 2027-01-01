package app.subprism.data

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanTest {
    private fun ip(s: String) = InetAddress.getByName(s)
    private fun pick(vararg all: Pair<String, String>) = Lan.pick(all.map { it.first to ip(it.second) })

    @Test fun `lists every local address, wifi first and vpn last`() {
        val all = pick(
            "lo" to "127.0.0.1", "tun0" to "172.19.0.1", "rmnet_data0" to "10.20.30.40", "ccmni1" to "10.1.1.1",
            "swlan0" to "192.168.43.1", "wlan0" to "fe80::1", "wlan0" to "192.168.1.5", "eth0" to "1.2.3.4", "tun1" to "100.101.1.2",
        )
        assertEquals(listOf("192.168.1.5", "192.168.43.1", "172.19.0.1", "100.101.1.2"), all.map { it.ip })
        assertEquals(listOf("Wi-Fi", "热点", "VPN", "VPN"), all.map { it.title })
    }

    @Test fun `listens everywhere but vpn by default, choices follow the network`() {
        val wifi = LanAddress("wlan0", "192.168.1.5")
        val hotspot = LanAddress("ap0", "192.168.43.1")
        val vpn = LanAddress("tun0", "172.19.0.1")
        fun AppState.chosen() = listOf(wifi, hotspot, vpn).filter(::listensOn)
        assertEquals(emptyList<LanAddress>(), AppState(lanNetworks = mapOf("wlan0" to true)).chosen())
        assertEquals(listOf(wifi, hotspot), AppState(lan = true).chosen())
        val picked = AppState(lan = true, lanNetworks = mapOf("ap0" to false, "tun0" to true))
        assertEquals(listOf(wifi, vpn), picked.chosen())
        assertTrue("地址变了仍有效", !picked.listensOn(hotspot.copy(ip = "192.168.50.1")))
    }

    @Test fun `copied link falls back to this phone when the chosen network is unavailable`() {
        val wifi = LanAddress("wlan0", "192.168.1.5")
        val state = AppState(lan = true, linkNetwork = "wlan0")
        assertEquals("192.168.1.5", state.linkHost(listOf(wifi)))
        assertEquals(LinkServer.LOCAL, state.linkHost(emptyList()))
        assertEquals(LinkServer.LOCAL, state.copy(lan = false).linkHost(listOf(wifi)))
        assertEquals(LinkServer.LOCAL, state.copy(lanNetworks = mapOf("wlan0" to false)).linkHost(listOf(wifi)))
        assertEquals(LinkServer.LOCAL, AppState(lan = true).linkHost(listOf(wifi)))
    }

    @Test fun `only answers this phone and the local network`() {
        listOf("127.0.0.1", "::1", "192.168.1.9", "100.64.0.1", "10.0.0.2", "172.16.3.4", "fe80::2").forEach { assertTrue(it, Lan.allows(ip(it))) }
        listOf("8.8.8.8", "2409:8a00::1", "172.32.0.1", "100.128.0.1").forEach { assertFalse(it, Lan.allows(ip(it))) }
    }
}
