package com.lindajw.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** 后台自动登录：隐藏 WebView 填表并提交教务表单，结果经回调通知，不切换前台页面。 */
object AutoLoginHelper {

    private val FORM_READY_JS = """
(function(){
  var acc=document.getElementById('userAccount');
  var pwd=document.getElementById('userPassword');
  var submitOk=(typeof window.submitForm1==='function')||!!document.getElementById('dl');
  return {ready:!!(acc&&pwd&&submitOk)};
})()
""".trimIndent()

    /** 已登录判定只用主页框架强特征，避免表单未渲染时误判为成功。 */
    private val ALREADY_IN_JS = """
(function(){
  var loginForm=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'));
  var person=document.getElementById('person')!=null;
  var mainFrame=document.querySelector('#searchFrom')!=null||document.querySelector('[name=frame_main]')!=null;
  return {ok:!loginForm&&(person||mainFrame)};
})()
""".trimIndent()

    private fun buildSubmitJs(username: String, password: String): String {
        val u = JSONObject.quote(username)
        val p = JSONObject.quote(password)
        return """
(function(u,p){
  var acc=document.getElementById('userAccount');
  var pwd=document.getElementById('userPassword');
  if(!acc||!pwd) return {ok:false,msg:'登录页尚未准备好'};
  function setVal(el,v){ el.value=v; try{el.dispatchEvent(new Event('input',{bubbles:true}));}catch(e){} try{el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){} }
  setVal(acc,u); setVal(pwd,p);
  if(typeof window.submitForm1==='function'){ window.submitForm1(); return {ok:true}; }
  var dl=document.getElementById('dl');
  if(dl){ dl.click(); return {ok:true}; }
  return {ok:false,msg:'未找到登录入口'};
})($u,$p)
""".trimIndent()
    }

    /**
     * @param onSuccess 登录成功（已确认进入教务主页），可在此刷新数据
     * @param onFailure 失败原因回调，由调用方决定提示方式
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun login(
        context: Context,
        account: SavedAccount,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        val submitted = AtomicBoolean(false)
        val waitStarted = AtomicBoolean(false)
        var view: WebView? = null

        fun done(ok: Boolean, msg: String) {
            if (!finished.compareAndSet(false, true)) return
            main.removeCallbacksAndMessages(null)
            val v = view
            v?.post {
                try { v.stopLoading(); v.destroy() } catch (e: Exception) {}
            }
            if (ok) onSuccess() else onFailure(msg)
        }

        fun startLoginCheck(v: WebView) {
            fun tick(waited: Int) {
                if (finished.get()) return
                v.evaluateJavascript(ParseScripts.LOGIN_CHECK_JS) { r ->
                    if (finished.get()) return@evaluateJavascript
                    if (r != null && r.contains("\"ok\":true")) {
                        val term = runCatching { JSONObject(r).optString("term") }.getOrDefault("")
                        if (term.isNotBlank()) WebLoader.homeTerm = term
                        AppSettings.setLastAccount(account.account)
                        done(true, "")
                    } else if (waited >= 20000) {
                        done(false, "登录未完成，请检查账号密码或网络")
                    } else {
                        v.postDelayed({ tick(waited + 1000) }, 1000)
                    }
                }
            }
            tick(0)
        }

        fun submitWhenReady(v: WebView, waited: Int) {
            if (finished.get() || submitted.get()) return
            // 表单就绪与已登录为竞态：表单先就绪则提交，主页框架先出现则直接成功
            v.evaluateJavascript(ALREADY_IN_JS) { already ->
                if (finished.get()) return@evaluateJavascript
                if (already != null && already.contains("\"ok\":true")) {
                    AppSettings.setLastAccount(account.account)
                    done(true, "")
                    return@evaluateJavascript
                }
                v.evaluateJavascript(FORM_READY_JS) { r ->
                    if (finished.get()) return@evaluateJavascript
                    val ready = r != null && r.contains("\"ready\":true")
                    if (ready) {
                        submitted.set(true)
                        v.evaluateJavascript(buildSubmitJs(account.account, account.password)) { sr ->
                            if (finished.get()) return@evaluateJavascript
                            val json = runCatching { JSONObject(sr ?: "{}") }.getOrNull()
                            if (json?.optBoolean("ok") != true) {
                                done(false, json?.optString("msg").orEmpty().ifBlank { "登录提交失败" })
                            } else {
                                startLoginCheck(v)
                            }
                        }
                    } else if (waited >= 15000) {
                        done(false, "登录页加载超时")
                    } else {
                        v.postDelayed({ submitWhenReady(v, waited + 250) }, 250)
                    }
                }
            }
        }

        main.post {
            try {
                CookieManager.getInstance().setAcceptCookie(true)
                val w = WebView(app)
                view = w
                w.settings.userAgentString = WebLoader.DESKTOP_UA
                w.settings.javaScriptEnabled = true
                w.settings.domStorageEnabled = true
                w.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
                w.webViewClient = object : CleanWebViewClient() {
                    override fun onPageFinished(v: WebView, url: String) {
                        if (finished.get()) return
                        if (submitted.get()) {
                            startLoginCheck(v)
                            return
                        }
                        if (waitStarted.compareAndSet(false, true)) submitWhenReady(v, 0)
                    }
                }
                main.postDelayed({ if (!finished.get()) done(false, "自动登录超时") }, 45000)
                w.loadUrl(WebLoader.LOGIN_URL)
            } catch (e: Exception) {
                done(false, "自动登录启动失败：${e.message}")
            }
        }
    }
}
