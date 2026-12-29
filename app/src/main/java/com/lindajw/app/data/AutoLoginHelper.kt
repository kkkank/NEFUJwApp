package com.lindajw.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** 隐藏 WebView 按页面类型推进登录流程，不切换前台页面。 */
object AutoLoginHelper {

    private const val POLL_INTERVAL_MS = 500L
    /** WebVPN 两步登录的超时上限。 */
    private const val OVERALL_TIMEOUT_MS = 110000L
    private const val STAGE_TIMEOUT_MS = 30000L
    private const val PORTAL_STUCK_MS = 8000L
    private const val SESSION_CHECK_TIMEOUT_MS = 6000L
    /** 探测回调卡住的恢复阈值。 */
    private const val PROBE_STALL_MS = 6000L
    /** 认证表单就绪后等待页面完整加载的上限。 */
    private const val CAS_FORM_READY_MAX_WAIT_MS = 3000L
    /** 网络错误页重建隐藏 WebView 的重试上限。 */
    private const val NET_ERROR_RETRY_MAX = 2

    /** 当前后台登录的清理动作。 */
    private var activeCleanup: (() -> Unit)? = null

    private fun destroyView(v: WebView?) {
        if (v == null) return
        try { v.stopLoading() } catch (_: Exception) {}
        try { v.removeAllViews() } catch (_: Exception) {}
        try { v.destroy() } catch (_: Exception) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun login(
        context: Context,
        account: SavedAccount,
        onSuccess: () -> Unit,
        onFailure: (String, Boolean) -> Unit
    ) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        val startedAt = SystemClock.uptimeMillis()
        var view: WebView? = null
        var cleanupRef: (() -> Unit)? = null
        var casSubmitted = false
        var casSubmitAt = 0L
        var jwSubmitted = false
        var jwSubmitAt = 0L
        var portalReenterCount = 0
        var lastUrlKey = ""
        var lastTitle = ""
        var postCasReloadCount = 0
        var casFormSeenAt = 0L
        var casRetrySubmitCount = 0
        var netErrorRetryCount = 0
        var generation = 0
        var lastProbeOkAt = SystemClock.uptimeMillis()
        var stallRecoverCount = 0

        // 隐藏 WebView 不挂载到窗口，view.post 不会执行，销毁统一走主线程 Handler
        fun cleanup() {
            if (cleanupRef != null && activeCleanup === cleanupRef) activeCleanup = null
            val v = view
            view = null
            destroyView(v)
        }

        @SuppressLint("SetJavaScriptEnabled")
        fun createView(): WebView {
            val w = WebView(app)
            view = w
            val cancelAction = {
                if (finished.compareAndSet(false, true)) {
                    main.removeCallbacksAndMessages(null)
                    cleanup()
                }
            }
            cleanupRef = cancelAction
            activeCleanup = cancelAction
            w.settings.userAgentString = WebLoader.DESKTOP_UA
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.settings.cacheMode = WebSettings.LOAD_NO_CACHE
            CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
            w.webViewClient = CleanWebViewClient()
            return w
        }

        // 与 poll 互相调用，先声明占位，在 poll 之后赋值
        var restartForNetError: (String) -> Unit = {}

        fun done(ok: Boolean, msg: String, retryable: Boolean) {
            if (!finished.compareAndSet(false, true)) return
            main.removeCallbacksAndMessages(null)
            cleanup()
            if (ok) {
                AppLog.event(message = "后台自动登录成功，线路=${if (WebLoader.webVpnRoute) "webvpn" else "direct"}")
                onSuccess()
            } else {
                AppLog.event(message = "后台自动登录失败：$msg，可重试=$retryable，线路=${if (WebLoader.webVpnRoute) "webvpn" else "direct"}")
                onFailure(msg, retryable)
            }
        }

        fun fail(msg: String, retryable: Boolean) = done(false, msg, retryable)

        fun poll(v: WebView, gen: Int) {
            if (finished.get() || gen != generation || view !== v) return
            val now = SystemClock.uptimeMillis()
            if (now - startedAt > OVERALL_TIMEOUT_MS) {
                fail("自动登录超时", true)
                return
            }
            // 探测回调卡住：重载入口一次，仍无响应则判失败
            if (now - lastProbeOkAt > PROBE_STALL_MS) {
                if (stallRecoverCount < 1) {
                    stallRecoverCount++
                    lastProbeOkAt = now
                    AppLog.event(message = "登录页探测回调卡住，重新加载当前线路入口")
                    v.loadUrl(WebLoader.LOGIN_URL)
                } else {
                    fail("登录页无响应，自动重试", true)
                    return
                }
            }
            v.evaluateJavascript(LoginScripts.PROBE_JS) { raw ->
                if (finished.get() || gen != generation || view !== v) return@evaluateJavascript
                lastProbeOkAt = SystemClock.uptimeMillis()
                val now = SystemClock.uptimeMillis()
                val st = LoginScripts.parseProbe(raw)
                if (st != null) {
                    val uri = runCatching { Uri.parse(st.url) }.getOrNull()
                    val host = uri?.host.orEmpty()
                    val urlKey = host + (uri?.path.orEmpty())
                    val titleKey = st.title.take(40)
                    if (urlKey.isNotEmpty() && (urlKey != lastUrlKey || titleKey != lastTitle)) {
                        lastUrlKey = urlKey
                        lastTitle = titleKey
                        AppLog.event(message = "自动登录当前页面 url=$urlKey title=$titleKey")
                    }
                    val lowerUrl = st.url.lowercase()
                    val isNetError = lowerUrl.startsWith("chromewebdata") ||
                        lowerUrl.startsWith("chrome-error:") ||
                        st.title.contains("网页无法打开") ||
                        st.title.startsWith("err_")
                    if (isNetError) {
                        if (netErrorRetryCount < NET_ERROR_RETRY_MAX) {
                            restartForNetError(if (casSubmitted) "认证提交后连接被重置" else "页面加载失败")
                        } else {
                            fail("登录页网络连接异常，请重试", true)
                        }
                        return@evaluateJavascript
                    }
                    when {
                        st.loggedIn -> {
                            AppSettings.setLastAccount(account.account)
                            done(true, "", false)
                            return@evaluateJavascript
                        }
                        st.portalFormReady -> {
                            if (casFormSeenAt == 0L) casFormSeenAt = now
                            val allowRetryAfterReenter = casSubmitted && postCasReloadCount > 0 &&
                                casRetrySubmitCount < 1 && now - casSubmitAt > 2000
                            val readyToSubmit = st.pageReady && st.title.isNotBlank()
                            if (!casSubmitted || allowRetryAfterReenter) {
                                if (readyToSubmit || now - casFormSeenAt >= CAS_FORM_READY_MAX_WAIT_MS) {
                                    if (allowRetryAfterReenter) {
                                        casRetrySubmitCount++
                                        AppLog.event(message = "回跳后重新出现认证页，再次提交认证")
                                    }
                                    casSubmitted = true
                                    casSubmitAt = now
                                    AppLog.event(message = "统一身份认证页就绪，提交认证${if (readyToSubmit) "" else "（等待加载超时）"}")
                                    v.evaluateJavascript(
                                        LoginScripts.buildPortalSubmitJs(account.account, account.password)
                                    ) { sr ->
                                        if (finished.get() || gen != generation || view !== v) return@evaluateJavascript
                                        val obj = runCatching { JSONObject(sr ?: "{}") }.getOrNull()
                                        if (obj?.optBoolean("ok") != true) {
                                            val msg = obj?.optString("msg").orEmpty()
                                                .ifBlank { "统一身份认证提交失败" }
                                            fail(msg, true)
                                        }
                                    }
                                }
                            } else if (st.portalError.isNotBlank() && now - casSubmitAt > 1200) {
                                val msg = st.portalError
                                AppLog.event(message = "统一身份认证页提示：$msg")
                                fail("统一身份认证失败：$msg", isRetryableError(msg))
                            } else if (now - casSubmitAt > 8000 && postCasReloadCount < 1) {
                                // 提交后仍停在认证页，重进教务入口
                                postCasReloadCount++
                                AppLog.event(message = "认证提交后仍停在认证页，重新进入教务入口")
                                v.loadUrl(WebLoader.HOME_URL)
                            } else if (now - casSubmitAt > STAGE_TIMEOUT_MS) {
                                fail("统一身份认证超时", true)
                            }
                        }
                        st.jwxtFormReady -> {
                            if (!jwSubmitted) {
                                jwSubmitted = true
                                jwSubmitAt = now
                                AppLog.event(message = "教务登录页就绪，提交登录")
                                v.evaluateJavascript(
                                    LoginScripts.buildJwxtSubmitJs(account.account, account.password)
                                    ) { sr ->
                                        if (finished.get() || gen != generation || view !== v) return@evaluateJavascript
                                        val obj = runCatching { JSONObject(sr ?: "{}") }.getOrNull()
                                        if (obj?.optBoolean("ok") != true) {
                                            val msg = obj?.optString("msg").orEmpty()
                                                .ifBlank { "登录提交失败" }
                                            fail(msg, true)
                                        }
                                    }
                            } else if (st.jwxtError.isNotBlank() && now - jwSubmitAt > 1200) {
                                val msg = st.jwxtError
                                fail(msg, isRetryableError(msg))
                            } else if (now - jwSubmitAt > STAGE_TIMEOUT_MS) {
                                fail("登录未完成，请检查账号密码或网络", true)
                            }
                        }
                        else -> {
                            val uri = runCatching { Uri.parse(st.url) }.getOrNull()
                            val host = uri?.host.orEmpty()
                            val path = uri?.path.orEmpty()
                            // 停留在门户页时重进教务入口
                            val onPortal = host.equals("webvpn.nefu.edu.cn", ignoreCase = true) &&
                                !path.startsWith("/users/")
                            if (casSubmitted && !jwSubmitted && portalReenterCount < 2 &&
                                onPortal && now - casSubmitAt > PORTAL_STUCK_MS
                            ) {
                                portalReenterCount++
                                casSubmitted = false
                                casSubmitAt = now
                                AppLog.event(message = "认证后停留在门户页，重新进入教务入口（第 $portalReenterCount 次）")
                                v.loadUrl(WebLoader.HOME_URL)
                            } else if (casSubmitted && !jwSubmitted && postCasReloadCount < 1 &&
                                now - casSubmitAt > 8000
                            ) {
                                postCasReloadCount++
                                AppLog.event(message = "认证后未自动跳转，重新进入教务入口")
                                v.loadUrl(WebLoader.HOME_URL)
                            } else if (casSubmitted && !jwSubmitted && now - casSubmitAt > STAGE_TIMEOUT_MS) {
                                AppLog.event(message = "认证后超时停留页 url=$urlKey title=${st.title.take(40)} err=${st.portalError.take(40)}")
                                fail("统一身份认证后未进入教务登录页", true)
                            } else if (jwSubmitted && now - jwSubmitAt > STAGE_TIMEOUT_MS) {
                                fail("登录未完成，请检查账号密码或网络", true)
                            }
                        }
                    }
                } else if (casSubmitted && !jwSubmitted && now - casSubmitAt > STAGE_TIMEOUT_MS) {
                    fail("统一身份认证超时", true)
                } else if (jwSubmitted && now - jwSubmitAt > STAGE_TIMEOUT_MS) {
                    fail("登录未完成，请检查账号密码或网络", true)
                }
            }
            // 轮询独立自调度
            main.postDelayed({ poll(v, gen) }, POLL_INTERVAL_MS)
        }

        restartForNetError = { reason ->
            netErrorRetryCount++
            generation++
            casSubmitted = false
            casSubmitAt = 0L
            jwSubmitted = false
            jwSubmitAt = 0L
            casFormSeenAt = 0L
            casRetrySubmitCount = 0
            postCasReloadCount = 0
            portalReenterCount = 0
            lastUrlKey = ""
            lastTitle = ""
            lastProbeOkAt = SystemClock.uptimeMillis()
            stallRecoverCount = 0
            AppLog.event(message = "登录页网络异常（$reason），重建隐藏 WebView 重试（第 $netErrorRetryCount 次）")
            cleanup()
            val w = createView()
            w.loadUrl(WebLoader.LOGIN_URL)
            main.postDelayed({ poll(w, generation) }, 300)
        }

        main.post {
            // 取消上一次后台登录
            activeCleanup?.invoke()
            try {
                CookieManager.getInstance().setAcceptCookie(true)
                val w = createView()
                AppLog.event(message = "后台自动登录开始，线路=${if (WebLoader.webVpnRoute) "webvpn" else "direct"}")
                main.postDelayed({ if (!finished.get()) fail("自动登录超时", true) }, OVERALL_TIMEOUT_MS)
                w.loadUrl(WebLoader.LOGIN_URL)
                main.postDelayed({ poll(w, generation) }, 300)
            } catch (e: Exception) {
                done(false, "自动登录启动失败：${e.message}", true)
            }
        }
    }

    /** 启动时探测当前线路登录态，不提交账号密码。 */
    @SuppressLint("SetJavaScriptEnabled")
    fun checkSession(context: Context, onResult: (Boolean) -> Unit) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        val startedAt = SystemClock.uptimeMillis()
        var view: WebView? = null
        var cancelRef: (() -> Unit)? = null
        var lastProbeOkAt = SystemClock.uptimeMillis()

        fun cleanup() {
            if (cancelRef != null && activeCleanup === cancelRef) activeCleanup = null
            val v = view
            view = null
            destroyView(v)
        }

        fun done(loggedIn: Boolean, reason: String) {
            if (!finished.compareAndSet(false, true)) return
            main.removeCallbacksAndMessages(null)
            cleanup()
            AppLog.event(message = "启动登录态检查：${if (loggedIn) "已登录，跳过后台登录" else "未登录（$reason）"}，线路=${if (WebLoader.webVpnRoute) "webvpn" else "direct"}")
            onResult(loggedIn)
        }

        fun poll(v: WebView) {
            if (finished.get()) return
            if (SystemClock.uptimeMillis() - startedAt > SESSION_CHECK_TIMEOUT_MS) {
                done(false, "检查超时")
                return
            }
            v.evaluateJavascript(LoginScripts.PROBE_JS) { raw ->
                if (finished.get()) return@evaluateJavascript
                lastProbeOkAt = SystemClock.uptimeMillis()
                val st = LoginScripts.parseProbe(raw)
                if (st != null) {
                    when {
                        st.loggedIn -> { done(true, ""); return@evaluateJavascript }
                        st.portalFormReady -> { done(false, "统一身份认证页"); return@evaluateJavascript }
                        st.jwxtFormReady -> { done(false, "教务登录页"); return@evaluateJavascript }
                    }
                }
            }
            main.postDelayed({ poll(v) }, POLL_INTERVAL_MS)
        }

        main.post {
            activeCleanup?.invoke()
            try {
                val w = WebView(app)
                view = w
                val cancelAction = {
                    if (finished.compareAndSet(false, true)) {
                        main.removeCallbacksAndMessages(null)
                        cleanup()
                    }
                }
                cancelRef = cancelAction
                activeCleanup = cancelAction
                w.settings.userAgentString = WebLoader.DESKTOP_UA
                w.settings.javaScriptEnabled = true
                w.settings.domStorageEnabled = true
                w.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
                w.webViewClient = CleanWebViewClient()
                AppLog.event(message = "启动登录态检查开始，线路=${if (WebLoader.webVpnRoute) "webvpn" else "direct"}")
                main.postDelayed({ if (!finished.get()) done(false, "检查超时") }, SESSION_CHECK_TIMEOUT_MS)
                w.loadUrl(WebLoader.LOGIN_URL)
                main.postDelayed({ poll(w) }, 300)
            } catch (e: Exception) {
                done(false, "检查启动失败：${e.message}")
            }
        }
    }

    /** 账号密码明确错误不换线，验证码与网络异常可换线。 */
    private fun isRetryableError(msg: String): Boolean {
        if (msg.contains("验证码")) return true
        return !(msg.contains("密码") || msg.contains("账号") || msg.contains("用户名") ||
            msg.contains("不存在") || msg.contains("锁定") || msg.contains("禁用"))
    }
}
