package com.lindajw.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lindajw.app.data.AppSettings
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.theme.AppPalettes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    BackHandler(enabled = true) { onBack() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("应用设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "账号与登录",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("自动登录", style = MaterialTheme.typography.bodyLarge)
                            CaptionText("检测到未登录时自动使用已保存账号登录，默认开启")
                        }
                        Switch(
                            checked = AppSettings.autoLogin.value,
                            onCheckedChange = { AppSettings.setAutoLogin(it) }
                        )
                    }
                    HorizontalDivider()
                    Text("已保存账号", style = MaterialTheme.typography.bodyMedium)
                    val accounts = AppSettings.accounts.value
                    if (accounts.isEmpty()) {
                        CaptionText("未保存账号，登录成功后会自动保存")
                    } else {
                        accounts.forEach { item ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.account, style = MaterialTheme.typography.bodyMedium)
                                    CaptionText(
                                        if (item.account == AppSettings.lastAccount.value)
                                            "自动登录默认账号"
                                        else "密码已加密保存"
                                    )
                                }
                                TextButton(onClick = { AppSettings.setLastAccount(item.account) }) {
                                    Text("设为默认")
                                }
                                TextButton(onClick = { AppSettings.removeAccount(item.account) }) {
                                    Text("删除")
                                }
                            }
                        }
                    }
                    CaptionText("密码使用系统密钥加密保存在本机，不会上传。")
                    TextButton(
                        onClick = { AppSettings.clearCredentials() },
                        enabled = accounts.isNotEmpty()
                    ) {
                        Text("清除全部账号密码")
                    }
                }
            }

            Text(
                "主题色",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    AppPalettes.items.forEach { palette ->
                        val selected = AppSettings.themeKey.value == palette.key
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { AppSettings.setThemeKey(palette.key) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = { AppSettings.setThemeKey(palette.key) })
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(palette.name, style = MaterialTheme.typography.bodyLarge)
                                CaptionText("明暗配色自动跟随系统")
                            }
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .background(palette.light.primary, CircleShape)
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .background(palette.dark.primary, CircleShape)
                            )
                        }
                    }
                }
            }
        }
    }
}
