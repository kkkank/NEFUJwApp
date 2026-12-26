package com.lindajw.app.ui.settings

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.GrabberSettings
import com.lindajw.app.data.UpdateChecker
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.theme.AppPalettes
import com.lindajw.app.widget.TodayWidgetProvider

/** 分组标题：标题样式加主题色。 */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit, onLoginRequest: () -> Unit = {}) {
    BackHandler(enabled = true) { onBack() }
    val context = LocalContext.current
    var pendingReset by remember { mutableStateOf(false) }
    var pendingGrabberAgree by remember { mutableStateOf(false) }
    fun selectTheme(key: String) {
        AppSettings.setThemeKey(key)
        TodayWidgetProvider.refresh(context)
    }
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
            SectionTitle("账号与登录")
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
                                if (item.account != AppSettings.lastAccount.value) {
                                    TextButton(onClick = { AppSettings.setLastAccount(item.account) }) {
                                        Text("设为默认")
                                    }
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
                    TextButton(onClick = onLoginRequest, modifier = Modifier.fillMaxWidth()) {
                        Text("重新登录")
                    }
                }
            }

            SectionTitle("课表显示")
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("考试加入课表", style = MaterialTheme.typography.bodyLarge)
                            CaptionText("开启后考试安排会按时间与节次叠加到课表，关闭即隐藏")
                        }
                        Switch(
                            checked = AppSettings.examsInTimetable.value,
                            onCheckedChange = { vm.setExamsInTimetable(it) }
                        )
                    }
                    HorizontalDivider()
                    TextButton(onClick = { pendingReset = true }) {
                        Text("恢复教务原始课表")
                    }
                    CaptionText("清除本地新增与编辑的课程，重新显示教务系统解析结果")
                }
            }

            SectionTitle("选课辅助")
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("抢课助手", style = MaterialTheme.typography.bodyLarge)
                            CaptionText("默认关闭，开启需同意免责声明")
                        }
                        Switch(
                            checked = GrabberSettings.enabled.value,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    pendingGrabberAgree = true
                                } else {
                                    GrabberSettings.setEnabled(false)
                                }
                            }
                        )
                    }
                }
            }

            SectionTitle("主题色")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    AppPalettes.items.forEach { palette ->
                        val selected = AppSettings.themeKey.value == palette.key
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { selectTheme(palette.key) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null)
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

            SectionTitle("开发者选项")
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("开发者模式", style = MaterialTheme.typography.bodyLarge)
                            CaptionText("开启后功能页显示源码/DOM 查看与导出入口，仅供调试")
                        }
                        Switch(
                            checked = AppSettings.developerMode.value,
                            onCheckedChange = { AppSettings.setDeveloperMode(it) }
                        )
                    }
                }
            }

            SectionTitle("项目信息")
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("林大教务 · NEFUJwApp", style = MaterialTheme.typography.bodyLarge)
                    CaptionText("当前版本：${UpdateChecker.currentVersion(context)}")
                    CaptionText("技术路径：通过 WebView 加载教务系统页面并解析 DOM，数据来自页面本身呈现")
                    CaptionText("本项目为第三方个人开发，与学校及教务系统官方无关，仅供学习交流")
                    Text(
                        "官网地址：${UpdateChecker.SITE_URL}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.SITE_URL))
                                )
                            }
                        }
                    )
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.REPO_URL))
                                )
                            }
                        }
                    ) {
                        Text("查看开源仓库")
                    }
                }
            }
        }
    }
    if (pendingGrabberAgree) {
        AlertDialog(
            onDismissRequest = { pendingGrabberAgree = false },
            title = { Text("抢课助手免责声明") },
            text = {
                Text(
                    "此部分涉及教务接口调用，仅用于技术学习与交流，请勿用于正式选课环节；" +
                        "由此造成的一切后果由使用者本人自行承担，与开发者及本应用无关，并请遵守所在学校教务系统的使用规定。\n\n" +
                        "同意后才会开启功能入口，可随时在设置中关闭。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        GrabberSettings.setEnabled(true)
                        pendingGrabberAgree = false
                    }
                ) { Text("同意并开启") }
            },
            dismissButton = {
                TextButton(onClick = { pendingGrabberAgree = false }) { Text("不同意") }
            }
        )
    }
    if (pendingReset) {
        AlertDialog(
            onDismissRequest = { pendingReset = false },
            title = { Text("恢复原始课表") },
            text = { Text("确定清除本机新增与编辑的课程吗？此操作只影响本机课表，不会修改教务系统数据。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetLocalCourses()
                    pendingReset = false
                }) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = { pendingReset = false }) { Text("取消") }
            }
        )
    }
}
