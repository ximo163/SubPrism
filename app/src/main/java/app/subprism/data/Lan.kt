package app.subprism.data

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** 这台手机在某块网卡上的地址。[network] 是网卡名，换了 Wi-Fi 后地址会变，它不变，所以用户的选择按它记。 */
data class LanAddress(val network: String, val ip: String) {
    val vpn: Boolean get() = vpnNames.any(network::startsWith)

    /** 给用户看的网络种类。 */
    val title: String get() = when {
        vpn -> "VPN"
        network.startsWith("wlan") -> "Wi-Fi"
        network.startsWith("ap") || network.startsWith("swlan") || network.startsWith("softap") -> "热点"
        network.startsWith("eth") -> "有线网络"
        network.startsWith("rndis") || network.startsWith("usb") || network.startsWith("ncm") -> "USB 共享"
        network.startsWith("bt-pan") -> "蓝牙共享"
        network.startsWith("p2p") -> "Wi-Fi 直连"
        else -> "其它网络"
    }

    private companion object {
        val vpnNames = listOf("tun", "tap", "ppp", "ipsec", "wg", "zt")
    }
}

object Lan {
    /** 移动数据的网卡：运营商内网，不是局域网。 */
    private val mobile = listOf("rmnet", "ccmni", "pdp", "seth", "radio", "v4-", "dummy")

    /** 可以供其它设备访问的地址，Wi-Fi 排最前，VPN 排最后。 */
    fun addresses(): List<LanAddress> = runCatching {
        pick(NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }.flatMap { n -> n.inetAddresses.toList().map { n.name to it } })
    }.getOrDefault(emptyList())

    internal fun pick(all: List<Pair<String, InetAddress>>): List<LanAddress> =
        all.filter { (name, ip) -> ip is Inet4Address && !ip.isLoopbackAddress && isPrivate(ip) && mobile.none(name::startsWith) }
            .map { (name, ip) -> LanAddress(name, ip.hostAddress!!) }
            .sortedWith(compareBy({ it.vpn }, { it.network != "wlan0" }, { it.network }))

    /** 只应答本机和内网来的请求，外网的不理会。 */
    fun allows(remote: InetAddress): Boolean = remote.isLoopbackAddress || isPrivate(remote)

    /** 100.64.0.0/10 是 Tailscale 一类组网工具用的。 */
    private fun isPrivate(ip: InetAddress): Boolean = ip.isSiteLocalAddress || ip.isLinkLocalAddress ||
        ip is Inet4Address && ip.address.let { it[0].toInt() == 100 && it[1].toInt() and 0xC0 == 0x40 }
}
