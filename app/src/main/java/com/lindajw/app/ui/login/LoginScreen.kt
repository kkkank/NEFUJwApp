package com.lindajw.app.ui.login

import android.annotation.SuppressLint
import android.widget.Toast
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.CleanWebViewClient
import com.lindajw.app.data.SavedAccount
import com.lindajw.app.data.ParseScripts
import com.lindajw.app.data.WebLoader
import org.json.JSONObject

/** 登录页：账号密码由隐藏 WebView 填入教务登录表单并提交。 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit = {},
    autoAccount: SavedAccount? = null
) {
    val context = LocalContext.current
    var username by remember { mutableStateOf(autoAccount?.account ?: AppSettings.savedAccount.value) }
    var password by remember { mutableStateOf(autoAccount?.password ?: AppSettings.savedPassword.value) }
    var hint by remember { mutableStateOf(if (autoAccount != null) "" else "请先登录系统") }
    var submitting by remember { mutableStateOf(false) }
    var loginHandled by remember { mutableStateOf(false) }
    var checkStarted by remember { mutableStateOf(false) }
    var autoSubmitDone by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val submitTimeout = remember { arrayOfNulls<Runnable>(1) }
    val checkTimeout = remember { arrayOfNulls<Runnable>(1) }

    fun toast(msg: String) {
        Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    /** 表单就绪探测：三项输入框渲染完成后才允许提交。 */
    val formReadyJs = """
(function(){
  var acc = document.getElementById('userAccount');
  var pwd = document.getElementById('userPassword');
  var submitOk = (typeof window.submitForm1 === 'function') || !!document.getElementById('dl');
  return {ready: !!(acc && pwd && submitOk)};
})()
""".trimIndent()

    fun scheduleLoginCheck(view: WebView) {
        if (checkStarted) return
        checkStarted = true
        val startedAt = System.currentTimeMillis()
        fun tick() {
            if (!view.isAttachedToWindow || loginHandled) return
            // 登录状态确认最多轮询 3 分钟，避免密码错误等场景无限请求
            if (System.currentTimeMillis() - startedAt > 180_000L) {
                submitting = false
                val msg = "登录确认超时，请重试"
                if (autoAccount != null) toast(msg) else hint = msg
                return
            }
            view.evaluateJavascript(ParseScripts.LOGIN_CHECK_JS) { result ->
                if (loginHandled || !view.isAttachedToWindow) return@evaluateJavascript
                if (result != null && result.contains("\"ok\":true")) {
                    loginHandled = true
                    AppSettings.saveCredentials(username, password)
                    if (autoAccount != null) toast("自动登录成功，正在进入主页…")
                    else hint = "登录成功，正在进入主页…"
                    onLoginSuccess()
                } else {
                    view.evaluateJavascript(
                        "(function(){var e=document.getElementById('showMsg');return e?(e.innerText||e.textContent||''):'';})()"
                    ) { msg ->
                        val text = msg?.trim('"').orEmpty()
                        if (!loginHandled && text.isNotBlank() && text != "请先登录系统") {
                            if (autoAccount != null) toast(text) else hint = text
                        }
                    }
                    val next = Runnable { tick() }
                    checkTimeout[0]?.let(view::removeCallbacks)
                    checkTimeout[0] = next
                    view.postDelayed(next, 1000)
                }
            }
        }
        tick()
    }

    /** 提交入口：等待表单就绪，250ms 轮询，最多 15 秒；8 秒内未完成判定本次失败。 */
    fun submitLogin(view: WebView) {
        if (submitting || loginHandled) return
        if (username.isBlank() || password.isBlank()) {
            hint = "请输入账号和密码"
            return
        }

        val myAttempt = attempt + 1
        attempt = myAttempt
        submitting = true
        submitTimeout[0]?.let(view::removeCallbacks)
        if (autoAccount != null) toast("正在加载登录页，请稍候…")
        else hint = "正在加载登录页，请稍候…"

        fun checkReady(waitedMs: Int) {
            if (!view.isAttachedToWindow || myAttempt != attempt) return
            view.evaluateJavascript(formReadyJs) { result ->
                if (myAttempt != attempt || !view.isAttachedToWindow) return@evaluateJavascript
                val ready = result != null && result.contains("\"ready\":true")
                if (ready) {
                    if (autoAccount != null) toast("正在使用 ${autoAccount.account} 自动登录…")
                    else hint = "正在登录…"
                    view.evaluateJavascript(buildSubmitJs(username, password)) { submitResult ->
                        if (myAttempt != attempt || loginHandled) return@evaluateJavascript
                        val json = runCatching { JSONObject(submitResult ?: "{}") }.getOrNull()
                        val ok = json?.optBoolean("ok") == true
                        if (!ok) {
                            submitting = false
                            submitTimeout[0]?.let(view::removeCallbacks)
                            val msg = json?.optString("msg").orEmpty().ifBlank { "登录提交失败，请重试" }
                            if (autoAccount != null) toast("自动登录失败：$msg") else hint = msg
                            return@evaluateJavascript
                        }
                        scheduleLoginCheck(view)
                    }
                    val timeoutTask = Runnable {
                        if (myAttempt == attempt && !loginHandled) {
                            submitting = false
                            if (autoAccount != null) toast("自动登录未完成，请检查账号密码")
                            else hint = "登录未完成，请检查账号密码后重试"
                        }
                    }
                    submitTimeout[0] = timeoutTask
                    view.postDelayed(timeoutTask, 8000)
                } else if (waitedMs >= 15000) {
                    submitting = false
                    val msg = "登录页加载超时，请检查网络后重试"
                    if (autoAccount != null) toast(msg) else hint = msg
                } else {
                    view.postDelayed({ checkReady(waitedMs + 250) }, 250)
                }
            }
        }
        checkReady(0)
    }

    val webView = remember {
        WebView(context.applicationContext).apply {
            settings.userAgentString = WebLoader.DESKTOP_UA
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            settings.textZoom = 100
            setInitialScale(100)
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : CleanWebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    scheduleLoginCheck(view)
                    if (autoAccount != null && !autoSubmitDone) {
                        autoSubmitDone = true
                        submitLogin(view)
                    }
                }
            }
            loadUrl(WebLoader.LOGIN_URL)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            submitTimeout[0]?.let(webView::removeCallbacks)
            checkTimeout[0]?.let(webView::removeCallbacks)
            webView.stopLoading()
            webView.destroy()
        }
    }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.size(1.dp).alpha(0f)
        )

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "欢迎登录教务系统",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("请输入账号") },
                    singleLine = true,
                    enabled = !submitting,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("请输入密码") },
                    singleLine = true,
                    enabled = !submitting,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submitLogin(webView) }),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clickable { AppSettings.setAutoLogin(!AppSettings.autoLogin.value) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = AppSettings.autoLogin.value, onCheckedChange = null)
                    Text("自动登录", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    hint,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { submitLogin(webView) },
                    enabled = !submitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text(if (submitting) "正在登录…" else "立即登录")
                }
                TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                    Text("暂不登录")
                }
            }
        }
    }
}

/** 填入登录表单并调用页面 submitForm1() 完成提交。 */
private fun buildSubmitJs(username: String, password: String): String {
    val u = JSONObject.quote(username)
    val p = JSONObject.quote(password)
    return """
(function(u,p){
  var acc = document.getElementById('userAccount');
  var pwd = document.getElementById('userPassword');
  if (!acc || !pwd) return {ok:false,msg:'登录页尚未准备好'};

  function setVal(el, v) {
    el.value = v;
    try {
      el.dispatchEvent(new Event('input', {bubbles:true}));
      el.dispatchEvent(new Event('change', {bubbles:true}));
    } catch (e) {}
  }
  setVal(acc, u);
  setVal(pwd, p);

  if (typeof window.submitForm1 === 'function') {
    window.submitForm1();
    return {ok:true};
  }
  var dl = document.getElementById('dl');
  if (dl) { dl.click(); return {ok:true}; }
  return {ok:false,msg:'未找到登录按钮'};
})($u,$p)
""".trimIndent()
}
