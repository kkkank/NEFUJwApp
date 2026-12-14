package com.lindajw.app.data

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * WebView 请求处理：还原桌面浏览器的请求头行为。
 * Chromium 会给所有请求附加 X-Requested-With（值为包名），桌面浏览器只在 AJAX 时携带；
 * 服务端将"携带 XRW 的非数据请求"视为异常，导致页面导航返回 JSON 错误、静态资源被拒。分流：
 * 1. 页面 AJAX（Accept 含 json/javascript）→ 原生直通；
 * 2. POST → 原生直通（取不到原始请求体）；
 * 3. 其余 GET → 剥离 X-Requested-With 后用白名单头重发，逐跳同步 Set-Cookie 维持会话。
 */
open class CleanWebViewClient(
    private val restrictToBase: Boolean = false
) : WebViewClient() {

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 读 cookie：切回主线程获取（shouldInterceptRequest 在后台线程）。 */
    private fun readCookie(url: String): String? {
        return try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                CookieManager.getInstance().getCookie(url)
            } else {
                val latch = CountDownLatch(1)
                var result: String? = null
                mainHandler.post {
                    try {
                        result = CookieManager.getInstance().getCookie(url)
                    } finally {
                        latch.countDown()
                    }
                }
                latch.await(2, TimeUnit.SECONDS)
                result
            }
        } catch (e: Exception) {
            null
        }
    }

    /** 写 cookie：异步投递到主线程。 */
    private fun storeCookies(url: String, cookies: List<String>) {
        if (cookies.isEmpty()) return
        mainHandler.post {
            try {
                val cm = CookieManager.getInstance()
                cookies.forEach { cm.setCookie(url, it) }
                cm.flush()
            } catch (ignored: Exception) {
            }
        }
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (request.method != "GET") return null
        fun header(name: String): String? =
            request.requestHeaders?.entries
                ?.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        val accept = header("Accept") ?: ""
        if (accept.contains("json", ignoreCase = true) ||
            accept.contains("javascript", ignoreCase = true)
        ) {
            return null
        }
        return try {
            fetchClean(request)
        } catch (e: Exception) {
            null // 子资源与主请求失败时交给 WebView 原生重试
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (restrictToBase) {
            return !request.url.toString().startsWith(WebLoader.BASE_URL)
        }
        return false
    }

    private fun fetchClean(request: WebResourceRequest): WebResourceResponse? {
        var current = request.url.toString()
        if (!current.startsWith("http")) return null
        val reqHeaders = request.requestHeaders
        fun header(name: String): String? =
            reqHeaders?.entries?.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        var hop = 0
        while (hop < 6) {
            val url = URL(current)
            if (restrictToBase && !current.startsWith(WebLoader.BASE_URL)) return null
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 15000
                conn.readTimeout = 25000
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", WebLoader.DESKTOP_UA)
                conn.setRequestProperty(
                    "Accept",
                    header("Accept")
                        ?: "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"
                )
                conn.setRequestProperty(
                    "Accept-Language",
                    header("Accept-Language") ?: "zh-CN,zh;q=0.9"
                )
                header("Referer")?.let { conn.setRequestProperty("Referer", it) }
                readCookie(current)?.takeIf { it.isNotBlank() }?.let {
                    conn.setRequestProperty("Cookie", it)
                }

                val code = conn.responseCode
                val setCookies = mutableListOf<String>()
                val headerFields = conn.headerFields
                if (headerFields != null) {
                    for ((key, values) in headerFields) {
                        if (key != null && key.equals("Set-Cookie", ignoreCase = true) && values != null) {
                            values.forEach { setCookies.add(it) }
                        }
                    }
                }
                storeCookies(current, setCookies)

                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: return null
                    conn.disconnect()
                    current = URL(url, location).toString()
                    hop++
                    continue
                }

                val rawMime = conn.contentType
                val mimeType = rawMime?.substringBefore(';')?.trim()
                    .takeUnless { it.isNullOrEmpty() } ?: "text/html"
                val encoding = rawMime?.split(';')
                    ?.map { it.trim() }
                    ?.firstOrNull { it.startsWith("charset=", ignoreCase = true) }
                    ?.substringAfter('=')?.trim()
                    ?.takeUnless { it.isEmpty() }
                val stream = if (code >= 400) {
                    conn.errorStream ?: ByteArrayInputStream(ByteArray(0))
                } else {
                    conn.inputStream
                }
                val responseHeaders = mutableMapOf<String, String>()
                rawMime?.let { responseHeaders["Content-Type"] = it }
                return WebResourceResponse(
                    mimeType,
                    encoding,
                    code,
                    conn.responseMessage ?: "OK",
                    responseHeaders,
                    BufferedInputStream(stream)
                )
            } catch (e: Exception) {
                try { conn.disconnect() } catch (ignored: Exception) {}
                throw e
            }
        }
        return null
    }
}
