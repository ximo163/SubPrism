package app.subprism.data

import app.subprism.core.RuleConfig
import app.subprism.core.Traffic
import kotlinx.serialization.Serializable

@Serializable
data class Subscription(
    val id: String,
    /** 配置地址里的随机口令，知道它才能读到这份配置。 */
    val token: String,
    val name: String,
    /** 机场的订阅地址；自建订阅没有地址，为空。 */
    val url: String,
    val userAgent: String = Fetcher.DEFAULT_USER_AGENT,
    val ignoreCertificate: Boolean = false,
    val nodeCount: Int = 0,
    val traffic: Traffic? = null,
    /** 节点最近一次更新的时间：机场是拉取成功，自建是编辑。 */
    val fetchedAt: Long = 0,
    /** 最近一次拉取失败的原因；成功后清空。 */
    val error: String? = null,
    /** Clash 最近一次来取配置的时间。 */
    val servedAt: Long = 0,
) {
    /** 自建订阅：节点由用户填写，只存在本机，不联网更新。 */
    val own: Boolean get() = url.isEmpty()
}

/** 界面风格。 */
enum class Style { IOS, TELEGRAM }

/** 深浅色。 */
enum class Appearance { SYSTEM, LIGHT, DARK }

@Serializable
data class AppState(
    val subscriptions: List<Subscription> = emptyList(),
    /** 所有订阅共用一套分流规则。 */
    val rules: RuleConfig = RuleConfig(),
    val rulesChangedAt: Long = 0,
    /** 导入 Clash 时设置的自动更新间隔（小时），0 为不自动更新。 */
    val updateHours: Int = 24,
    val style: Style = Style.IOS,
    val appearance: Appearance = Appearance.SYSTEM,
    /** 本机链接服务：端口固定，链接才不会变。 */
    val port: Int = LinkServer.DEFAULT_PORT,
    val listen: Boolean = true,
    /** 允许局域网里的其它设备访问本机链接。 */
    val lan: Boolean = false,
    /** 用户对各网卡是否监听的选择（网卡名 → 是否监听）；没选过的见 [listensOn]。 */
    val lanNetworks: Map<String, Boolean> = emptyMap(),
    /** 复制链接时用哪块网卡的地址；为空表示用本机地址。 */
    val linkNetwork: String? = null,
    /** Clash 来取配置时先拉取机场；关闭则直接用上次保存的节点。 */
    val fetchOnServe: Boolean = true,
) {
    /** 默认全部监听，VPN 除外：Clash 开着时就有一个，其它设备从那里连不进来。 */
    fun listensOn(address: LanAddress): Boolean = lan && lanNetworks[address.network] ?: !address.vpn

    /** 复制链接时用的地址。选定的网络断开或不再监听时，退回本机地址。 */
    fun linkHost(addresses: List<LanAddress>): String =
        addresses.firstOrNull { it.network == linkNetwork && listensOn(it) }?.ip ?: LinkServer.LOCAL
}
