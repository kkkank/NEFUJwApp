package com.lindajw.app.data

/** 教务站点地址与会话配置；业务取数由 SameOriginBridge 与 AcademicApi 完成。 */
object WebLoader {

    /** 最近一次登录探测从主页读到的学年学期（形如 2026-2027-1），进程内有效。 */
    @Volatile
    var homeTerm: String = ""

    const val DIRECT_BASE_URL = "https://jwxt.nefu.edu.cn"
    const val WEBVPN_BASE_URL = "https://jwxt-443.webvpn.nefu.edu.cn"

    /** 当前线路是否走 WebVPN，由 AppSettings 持久化并同步；默认直连。 */
    @Volatile
    var webVpnRoute: Boolean = false
        private set

    val BASE_URL: String
        get() = if (webVpnRoute) WEBVPN_BASE_URL else DIRECT_BASE_URL

    val HOME_URL: String
        get() = "$BASE_URL/jsxsd/framework/xsMainV.htmlx"

    /** 登录页地址（与主页同地址；WebVPN 线路下先跳统一身份认证，再进入教务登录页）。 */
    val LOGIN_URL: String
        get() = HOME_URL

    /** 认证链主机白名单，这些页面交给 WebView 原生加载；不含教务代理主机 jwxt-443。 */
    private val VPN_AUTH_HOSTS = setOf(
        "webvpn.nefu.edu.cn",
        "cas-443.webvpn.nefu.edu.cn",
        "cas.webvpn.nefu.edu.cn",
        "authserver-443.webvpn.nefu.edu.cn",
        "cas.nefu.edu.cn",
        "authserver.nefu.edu.cn"
    )

    fun isVpnAuthHost(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase() ?: return false
        return host in VPN_AUTH_HOSTS
    }

    /** 桌面浏览器 UA：移动端 UA 会被服务端拒绝返回 JSON，且桌面 DOM 结构与解析脚本匹配。 */
    const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /** 由 AppSettings 在初始化与切换线路时同步。 */
    internal fun applyRoute(webVpn: Boolean) {
        webVpnRoute = webVpn
    }
}
