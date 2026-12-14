package com.lindajw.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 隐藏 WebView 数据加载器。
 *
 * 页面加载与数据提取全部由 WebView 完成，结束后注入脚本从 DOM 读取数据。
 * Cookie 由全局 CookieManager 维护，WebView 取数后加载 about:blank 归还复用池。
 */
object WebLoader {

    /** 最近一次登录探测从主页读到的学年学期（形如 2026-2027-1），进程内有效。 */
    @Volatile
    var homeTerm: String = ""

    const val BASE_URL = "https://jwxt.nefu.edu.cn"
    const val HOME_URL = "$BASE_URL/jsxsd/framework/xsMainV.htmlx"

    /** 登录页地址（与主页同地址，登录前显示登录表单）。 */
    const val LOGIN_URL = HOME_URL

    /** 桌面浏览器 UA：移动端 UA 会被服务端拒绝返回 JSON，且桌面 DOM 结构与解析脚本匹配。 */
    const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /** 复用池上限，超出的闲置 WebView 直接销毁。 */
    private const val POOL_MAX = 2

    private val main = Handler(Looper.getMainLooper())
    private val idle = ArrayDeque<WebView>()

    /** 从池中取 WebView（仅主线程调用）；池空则新建并统一配置。 */
    @SuppressLint("SetJavaScriptEnabled")
    private fun acquire(app: Context): WebView {
        val reused = idle.removeFirstOrNull()
        if (reused != null) return reused
        return WebView(app).apply {
            settings.userAgentString = DESKTOP_UA
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.blockNetworkImage = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        }
    }

    /** 取数结束后归还 WebView（仅主线程调用）：加载 about:blank 重置页面状态，超限则销毁。 */
    private fun park(view: WebView) {
        if (idle.size >= POOL_MAX) {
            view.destroy()
            return
        }
        idle.addLast(view)
        view.stopLoading()
        view.loadUrl("about:blank")
    }

    /**
     * 加载页面并执行解析脚本，回调结果 JSON；null 表示超时或未取到数据。
     * js 为第一段脚本；postJs 非空时为两段式：延时（或就绪后）再执行第二段解析 DOM。
     * readyJs 返回 "true" 表示就绪，提供后按 150ms 轮询，postDelayMs 为等待上限。
     */
    fun fetchJson(
        context: Context,
        url: String,
        js: String,
        postJs: String? = null,
        postDelayMs: Long = 2600,
        timeoutMs: Long = 30000,
        readyJs: String? = null,
        onResult: (String?) -> Unit
    ) {
        val app = context.applicationContext
        val finished = AtomicBoolean(false)

        fun complete(result: String?, view: WebView?) {
            if (finished.getAndSet(true)) return
            onResult(result)
            view?.post {
                view.stopLoading()
                park(view)
            }
        }

        main.post {
            val view = acquire(app)

            val timeout = Runnable { complete(null, view) }

            view.webViewClient = object : CleanWebViewClient(restrictToBase = true) {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: android.webkit.WebResourceRequest
                ): Boolean {
                    if (request.url.toString() == "about:blank") return false
                    return super.shouldOverrideUrlLoading(view, request)
                }

                override fun onPageFinished(v: WebView, finishedUrl: String) {
                    if (finishedUrl == "about:blank") return
                    v.evaluateJavascript(js) { result ->
                        if (postJs == null) {
                            main.removeCallbacks(timeout)
                            complete(if (result == "null") null else result, v)
                        } else if (readyJs == null) {
                            // 无就绪探针：按固定延时执行第二段
                            main.postDelayed({
                                main.removeCallbacks(timeout)
                                v.evaluateJavascript(postJs) { r2 ->
                                    complete(if (r2 == "null") null else r2, v)
                                }
                            }, postDelayMs)
                        } else {
                            // 有就绪探针：轮询至就绪即解析，postDelayMs 为等待上限
                            fun collect() {
                                main.removeCallbacks(timeout)
                                v.evaluateJavascript(postJs) { r2 ->
                                    complete(if (r2 == "null") null else r2, v)
                                }
                            }
                            fun waitReady( waited: Long) {
                                if (finished.get()) return
                                if (waited >= postDelayMs) { collect(); return }
                                v.evaluateJavascript(readyJs) { ready ->
                                    if (finished.get()) return@evaluateJavascript
                                    if (ready?.trim() == "true") {
                                        collect()
                                    } else {
                                        main.postDelayed({ waitReady(waited + 150) }, 150)
                                    }
                                }
                            }
                            waitReady(0)
                        }
                    }
                }
            }

            main.postDelayed(timeout, timeoutMs)
            view.loadUrl(url)
        }
    }

    /**
     * 登录态三态检测：true=已登录，false=登录页，null=无法判定。
     * null 不可当作未登录，否则会误触发重登、清除仍有效的会话。
     */
    fun checkLoggedIn(context: Context, onResult: (Boolean?) -> Unit) {
        fetchJson(context, HOME_URL, ParseScripts.LOGIN_CHECK_JS) { json ->
            if (json != null && json.contains("\"ok\":true")) {
                val term = runCatching { org.json.JSONObject(json).optString("term") }.getOrDefault("")
                if (term.isNotBlank()) homeTerm = term
            }
            onResult(json?.let { it.contains("\"ok\":true") })
        }
    }
}
