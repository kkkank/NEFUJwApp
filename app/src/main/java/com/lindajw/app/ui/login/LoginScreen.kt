package com.lindajw.app.ui.login

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.AutoLoginHelper
import com.lindajw.app.data.SavedAccount

/** 登录页：填写账号密码后复用后台登录流程，统一处理直连与 WebVPN 两步登录。 */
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
    var active by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        onDispose { active = false }
    }

    fun toast(msg: String) {
        Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    fun submitLogin() {
        if (submitting || loginHandled) return
        val account = username.trim()
        val pwd = password
        if (account.isBlank() || pwd.isBlank()) {
            hint = "请输入账号和密码"
            return
        }
        submitting = true
        hint = if (autoAccount != null) "正在加载登录页，请稍候…" else "正在登录…"
        AutoLoginHelper.login(
            context = context,
            account = SavedAccount(account, pwd),
            onSuccess = success@{
                if (!active) return@success
                if (loginHandled) return@success
                loginHandled = true
                AppSettings.saveCredentials(username, password)
                if (autoAccount != null) toast("自动登录成功，正在进入主页…")
                else hint = "登录成功，正在进入主页…"
                onLoginSuccess()
            },
            onFailure = fail@{ msg, _ ->
                if (!active) return@fail
                submitting = false
                if (autoAccount != null) toast(msg) else hint = msg
            }
        )
    }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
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
                    keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clickable(enabled = !submitting) { AppSettings.setAutoLogin(!AppSettings.autoLogin.value) },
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
                    onClick = { submitLogin() },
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
