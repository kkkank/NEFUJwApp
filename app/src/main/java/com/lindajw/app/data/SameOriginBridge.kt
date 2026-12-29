package com.lindajw.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import org.json.JSONObject
import java.net.URLEncoder

/** 同源查询统一结果；error 非空表示失败，loginRequired 表示登录会话失效。 */
class ApiResult<T>(
    val data: T? = null,
    val error: String? = null,
    val loginRequired: Boolean = false
)

/**
 * 常驻隐藏 WebView 同源请求通道：在用户已登录的教务页面上下文中发起 fetch，
 * 复用同源 Cookie 与 Referer，状态码与响应文本经 Bridge 回传主线程。
 * 入口页加载完成且自身 XHR/fetch 全部结束后事件驱动任务执行，不使用固定延时等待就绪。
 */
@SuppressLint("StaticFieldLeak")
object SameOriginBridge {

    /** 当前线路基地址；随设置切换，所有入口页与查询路径都取该值。 */
    val BASE_URL: String get() = WebLoader.BASE_URL
    val HOME_ENTRY_URL: String get() = "$BASE_URL/jsxsd/framework/xsMainV.htmlx"
    val CLASSROOM_ENTRY_URL: String get() = "$BASE_URL/jsxsd/kbxx/jsjy_query"
    val EXAM_ENTRY_URL: String get() = "$BASE_URL/jsxsd/xsks/xsksap_query"
    val GRADE_ENTRY_URL: String get() = "$BASE_URL/jsxsd/kscj/xsgccj_query"
    val COURSE_SCORE_ENTRY_URL: String get() = "$BASE_URL/jsxsd/kscj/cjcx_frm"
    val TRAINING_PLAN_ENTRY_URL: String get() = "$BASE_URL/jsxsd/pyfa/pyfa_query"
    val NOTICE_ENTRY_URL: String get() = "$BASE_URL/jsxsd/framework/xsMainV_new_10225.htmlx"
    val COURSE_OFFERING_ENTRY_URL: String get() = "$BASE_URL/jsxsd/xkgl/kkkcxxQuery"
    val PROFILE_ENTRY_URL: String get() = "$BASE_URL/jsxsd/grxx/xsxx"
    private const val REQUEST_TIMEOUT_MS = 25000L

    private val main = Handler(Looper.getMainLooper())

    private class PendingCall(val timeout: Runnable, val onResult: (Int, String?) -> Unit)
    private class Job(val entry: String, val forceReload: Boolean, val run: (Boolean, () -> Unit) -> Unit)

    private class Bridge {
        @JavascriptInterface
        fun done(key: String, status: Int, text: String) {
            main.post { finishCall(key, if (status >= 0) text else null, status) }
        }

        @JavascriptInterface
        fun idle(token: String) {
            main.post {
                if (token == loadToken.toString() && pageReady && !pageIdle) {
                    pageIdle = true
                    drain()
                }
            }
        }
    }

    /** 只读统计入口页自身 XHR/fetch 的在途数量，不改写请求参数与响应。 */
    private val IDLE_WATCHER_JS = """
(function(token){
  if (window.__SameOriginBridgeWatchToken === token) return;
  window.__SameOriginBridgeWatchToken = token;
  var n = 0;
  window.__SameOriginBridgeInFlight = function(){ return n; };
  function dec(){
    n = n > 0 ? n - 1 : 0;
    if (n === 0) { try { window.__SameOriginBridge.idle(token); } catch(e){} }
  }
  var origSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function(){
    n++;
    var x = this, settled = false;
    function finish(){ if (settled) return; settled = true; dec(); }
    try { x.addEventListener('loadend', finish); } catch(e){}
    try { return origSend.apply(x, arguments); } catch(e){ finish(); throw e; }
  };
  var origFetch = window.fetch;
  if (origFetch) {
    window.fetch = function(){
      n++;
      try {
        return origFetch.apply(this, arguments).then(function(r){ dec(); return r; }, function(e){ dec(); throw e; });
      } catch(e) { dec(); throw e; }
    };
  }
})(__TOKEN__)
""".trimIndent()

    private var bridgeView: WebView? = null
    private var appContext: Context? = null
    private var activeEntry = ""
    private var activeBase = ""
    private var pageReady = false
    private var pageIdle = false
    private var loadToken = 0
    private var forceNextLoad = false
    private val jobs = ArrayDeque<Job>()
    private var activeJob: ((Boolean, () -> Unit) -> Unit)? = null
    private var jobEpoch = 0
    private var pageLoadTimeout: Runnable? = null
    private val pending = mutableMapOf<String, PendingCall>()
    private var seqCounter = 0

    /** 会话变化或线路切换后丢弃当前页面就绪状态，下次任务重新加载入口页。 */
    fun invalidate() {
        AppLog.event(message = "同源通道失效，下次请求重载入口页")
        main.post {
            pageLoadTimeout?.let { main.removeCallbacks(it) }
            activeEntry = ""
            activeBase = ""
            pageReady = false
            pageIdle = false
            forceNextLoad = true
        }
    }

    /** 销毁隐藏 WebView 并清空在途任务。 */
    fun clearSession() {
        main.post {
            pageLoadTimeout?.let { main.removeCallbacks(it) }
            pageLoadTimeout = null
            activeEntry = ""
            activeBase = ""
            pageReady = false
            pageIdle = false
            forceNextLoad = true
            val queued = jobs.size
            jobs.clear()
            jobEpoch++
            activeJob = null
            val calls = pending.values.toList()
            pending.clear()
            calls.forEach {
                main.removeCallbacks(it.timeout)
                it.onResult(-1, null)
            }
            AppLog.event(message = "同源通道清理会话，取消在途请求=${calls.size}，剩余队列=$queued")
            bridgeView?.let { wv ->
                runCatching { wv.stopLoading() }
                runCatching { wv.removeAllViews() }
                runCatching { wv.destroy() }
            }
            bridgeView = null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureView(app: Context): WebView {
        val existing = bridgeView
        if (existing != null) return existing
        return WebView(app.applicationContext).apply {
            settings.userAgentString = WebLoader.DESKTOP_UA
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.blockNetworkImage = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            addJavascriptInterface(Bridge(), "__SameOriginBridge")
            webViewClient = object : CleanWebViewClient(restrictToBase = true) {
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    if (url != BASE_URL && !url.startsWith("$BASE_URL/")) return
                    val script = IDLE_WATCHER_JS.replace("__TOKEN__", JSONObject.quote(loadToken.toString()))
                    view.evaluateJavascript(script, null)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (url != BASE_URL && !url.startsWith("$BASE_URL/")) return
                    pageReady = true
                    val token = JSONObject.quote(loadToken.toString())
                    val checkJs = """
(function(){
  function check(){
    var n = window.__SameOriginBridgeInFlight ? window.__SameOriginBridgeInFlight() : 0;
    if (n <= 0) { try { window.__SameOriginBridge.idle($token); } catch(e){} }
  }
  setTimeout(check, 0);
})()
""".trimIndent()
                    view.evaluateJavascript(checkJs, null)
                }
            }
        }.also { bridgeView = it }
    }

    /** 串行提交入口页任务；入口必须属于当前线路。 */
    fun submit(app: Context, entry: String, forceReload: Boolean = false, action: (Boolean, () -> Unit) -> Unit) {
        main.post {
            appContext = app.applicationContext
            if (entry != BASE_URL && !entry.startsWith("$BASE_URL/")) {
                action(false) {}
                return@post
            }
            jobs.addLast(Job(entry, forceReload, action))
            drain()
        }
    }

    private fun drain() {
        if (activeJob != null) return
        val job = jobs.firstOrNull() ?: return
        val base = BASE_URL
        if (activeEntry != job.entry || activeBase != base || job.forceReload || forceNextLoad) {
            val ctx = appContext ?: return
            activeEntry = job.entry
            activeBase = base
            forceNextLoad = false
            pageReady = false
            pageIdle = false
            val token = ++loadToken
            pageLoadTimeout?.let { main.removeCallbacks(it) }
            val timeout = Runnable {
                if (activeJob != null || loadToken != token) return@Runnable
                pageLoadTimeout = null
                if (pageReady && !pageIdle) {
                    AppLog.event(message = "入口页空闲检测超时，强制继续队列，剩余任务=${jobs.size}")
                    pageIdle = true
                    drain()
                    return@Runnable
                }
                AppLog.event(message = "入口页加载超时，任务失败并跳过，剩余任务=${jobs.size}")
                jobs.removeFirst()
                val epoch = jobEpoch
                activeJob = job.run
                job.run(false) {
                    if (epoch == jobEpoch) {
                        activeJob = null
                        forceNextLoad = true
                        drain()
                    }
                }
            }
            pageLoadTimeout = timeout
            main.postDelayed(timeout, REQUEST_TIMEOUT_MS)
            val wv = ensureView(ctx)
            wv.loadUrl(job.entry)
            return
        }
        if (!pageReady || !pageIdle) return
        pageLoadTimeout?.let { main.removeCallbacks(it) }
        jobs.removeFirst()
        val epoch = jobEpoch
        activeJob = job.run
        job.run(true) {
            if (epoch == jobEpoch) {
                activeJob = null
                drain()
            }
        }
    }

    private fun finishCall(key: String, result: String?, status: Int = 200) {
        val call = pending.remove(key)
        if (call == null) {
            if (status < 0) AppLog.event(message = "同源请求超时无响应")
            return
        }
        main.removeCallbacks(call.timeout)
        call.onResult(status, result)
    }

    /** 在同源页面上下文发起查询；body 为 null 表示网络异常或超时。 */
    fun fetchText(
        app: Context,
        method: String,
        path: String,
        entry: String = CLASSROOM_ENTRY_URL,
        query: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
        xhrHeader: Boolean = true,
        onResult: (Int, String?) -> Unit
    ) {
        submit(app, entry) { ready, done ->
            if (!ready || !path.startsWith("/") || path.startsWith("//")) {
                onResult(-1, null)
                done()
                return@submit
            }
            val urlPath = if (query.isEmpty()) path else path + "?" + formEncode(query)
            val key = (++seqCounter).toString(36) + System.nanoTime().toString(36)
            val keyJs = JSONObject.quote(key)
            val headers = mutableListOf("\"Accept\":\"application/json, text/javascript, */*; q=0.01\"")
            if (method == "POST") headers += "\"Content-Type\":\"application/x-www-form-urlencoded; charset=UTF-8\""
            if (xhrHeader) headers += "\"X-Requested-With\":\"XMLHttpRequest\""
            val headerJs = headers.joinToString(",")
            val bodyJs = form?.let { JSONObject.quote(formEncode(it)) } ?: "null"
            val script = """
(function(){
  var opts={method:${JSONObject.quote(method)},credentials:'include',headers:{$headerJs}};
  var b=$bodyJs;
  if(b!==null){opts.body=b;}
  fetch(${JSONObject.quote(urlPath)},opts).then(function(r){
    return r.text().then(function(t){ window.__SameOriginBridge.done($keyJs,r.status,t); });
  }).catch(function(e){
    window.__SameOriginBridge.done($keyJs,-1,String(e));
  });
  return true;
})()
""".trimIndent()
            // 超时由 finishCall 统一触发 done
            val timeout = Runnable { finishCall(key, null, -1) }
            pending[key] = PendingCall(timeout) { code, body ->
                done()
                onResult(code, body)
            }
            main.postDelayed(timeout, REQUEST_TIMEOUT_MS)
            val wv = bridgeView
            if (wv == null) timeout.run()
            else runCatching { wv.evaluateJavascript(script, null) }.onFailure { timeout.run() }
        }
    }

    /** 页面就绪后在同源上下文执行只读脚本，返回值统一转为字符串回传。 */
    fun evalOnPage(
        app: Context,
        js: String,
        entry: String = CLASSROOM_ENTRY_URL,
        forceReload: Boolean = false,
        onResult: (String?) -> Unit
    ) {
        submit(app, entry, forceReload) { ready, done ->
            if (!ready) {
                onResult(null)
                done()
                return@submit
            }
            val key = (++seqCounter).toString(36) + "e" + System.nanoTime().toString(36)
            val keyJs = JSONObject.quote(key)
            val script = """
(function(){
  try {
    var r = ($js);
    window.__SameOriginBridge.done($keyJs, 200, (typeof r === 'string') ? r : JSON.stringify(r));
  } catch (e) {
    window.__SameOriginBridge.done($keyJs, -1, String(e));
  }
  return true;
})()
""".trimIndent()
            val timeout = Runnable { finishCall(key, null, -1) }
            pending[key] = PendingCall(timeout) { _, body ->
                done()
                onResult(body)
            }
            main.postDelayed(timeout, REQUEST_TIMEOUT_MS)
            val wv = bridgeView
            if (wv == null) timeout.run()
            else runCatching { wv.evaluateJavascript(script, null) }.onFailure { timeout.run() }
        }
    }

    /** 仅教务登录页与统一身份认证页判定为会话失效。 */
    fun isLoginPageHtml(text: String): Boolean {
        val t = text.trim()
        if (!t.startsWith("<")) return false
        return t.contains("id=\"userAccount\"") || t.contains("id='userAccount'") ||
            t.contains("id=\"userPassword\"") || t.contains("id='userPassword'") ||
            t.contains("id=\"pwdFromId\"") || t.contains("id='pwdFromId'") ||
            t.contains("id=\"saltPassword\"") || t.contains("id='saltPassword'")
    }

    /** 从非预期 HTML 响应中提取 <title> 或去标签后的首段短文本作为错误线索。 */
    fun extractHtmlHint(text: String): String? {
        val t = text.trim()
        if (!t.startsWith("<")) return null
        val title = Regex("<title[^>]*>(.*?)</title>", RegexOption.IGNORE_CASE).find(t)
            ?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()
            .orEmpty()
        if (title.isNotBlank()) return "接口返回异常页面：$title"
        val plain = t.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return if (plain.isNotBlank()) "接口返回异常：${plain.take(50)}" else "接口返回了非 JSON 页面"
    }

    fun formEncode(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }
}
