package app.subprism.data

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** 局域网访问用到的地址判断。 */
object Lan {
    /** 移动数据和 VPN 的网卡，局域网里的设备从这些地址连不进来。开着 Clash 时就有一个 tun。 */
    private val outside = listOf("tun", "ppp", "ipsec", "rmnet", "ccmni", "pdp", "v4-", "dummy")

    /** 这台手机在局域网里的地址；没连 Wi-Fi 也没开热点时为 null。 */
    fun address(): String? = runCatching {
        pick(NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }.flatMap { n -> n.inetAddresses.toList().map { n.name to it } })
    }.getOrNull()

    /** 同时连着 Wi-Fi 又开着热点时，取 Wi-Fi 的。 */
    internal fun pick(all: List<Pair<String, InetAddress>>): String? =
        all.filter { (name, ip) -> ip is Inet4Address && ip.isSiteLocalAddress && outside.none(name::startsWith) }
            .minByOrNull { (name, _) -> if (name == "wlan0") 0 else 1 }?.second?.hostAddress

    /**
     * 只应答本机和局域网来的请求。监听全部地址时系统会连 IPv6 一起监听，
     * 而手机流量下的 IPv6 往往是公网地址，不拦就等于对外网开放。
     */
    fun allows(remote: InetAddress): Boolean = remote.isLoopbackAddress || remote.isSiteLocalAddress || remote.isLinkLocalAddress
}
