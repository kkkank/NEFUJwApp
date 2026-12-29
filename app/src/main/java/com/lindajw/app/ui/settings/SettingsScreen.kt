package com.lindajw.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.GrabberSettings
import com.lindajw.app.data.UpdateChecker
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.common.PanelDivider
import com.lindajw.app.ui.common.PanelSurface
import com.lindajw.app.ui.common.SectionTitle
import com.lindajw.app.ui.theme.AppPalettes
import com.lindajw.app.widget.TodayWidgetProvider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onLoginRequest: () -> Unit = {},
    onLogoutRequest: () -> Unit = {}
) {
    var pendingReset by remember { mutableStateOf(false) }
    var pendingLogout by remember { mutableStateOf(false) }
    var showLogCapture by remember { mutableStateOf(false) }
    BackHandler(enabled = true) {
        if (showLogCapture) showLogCapture = false else onBack()
    }
    val context = LocalContext.current
    var pendingGrabberAgree by remember { mutableStateOf(false) }
    fun selectTheme(key: String) {
        AppSettings.setThemeKey(key)
        TodayWidgetProvider.refresh(context)
    }
    if (showLogCapture) {
        LogCaptureScreen(onBack = { showLogCapture = false })
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "应用设置",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionTitle("账号与登录")
            PanelSurface(Modifier.fillMaxWidth()) {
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
                            CaptionText("未登录时自动使用已保存账号登录")
                        }
                        Switch(
                            checked = AppSettings.autoLogin.value,
                            onCheckedChange = { AppSettings.setAutoLogin(it) }
                        )
                    }
                    PanelDivider(startPadding = 16.dp)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("WebVPN 线路", style = MaterialTheme.typography.bodyLarge)
                            CaptionText("经 WebVPN 访问教务，需先完成统一身份认证；自动登录失败时切换线路")
                        }
                        Switch(
                            checked = AppSettings.webVpnRoute.value,
                            onCheckedChange = { checked ->
                                if (checked != AppSettings.webVpnRoute.value) {
                                    AppSettings.setWebVpnRoute(checked)
                                    vm.onRouteChanged()
                                    Toast.makeText(
                                        context.applicationContext,
                                        if (checked) "已切换至 WebVPN 线路" else "已切换至直连线路",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                    PanelDivider(startPadding = 16.dp)
                    Text("已保存账号", style = MaterialTheme.typography.bodyMedium)
                    val accounts = AppSettings.accounts.value
                    if (accounts.isEmpty()) {
                        CaptionText("暂无保存的账号")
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
                                            "默认账号"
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
                    CaptionText("密码加密保存在本机，不上传")
                    TextButton(
                        onClick = { AppSettings.clearCredentials() },
                        enabled = accounts.isNotEmpty()
                    ) {
                        Text("清除全部账号密码")
                    }
                    TextButton(onClick = onLoginRequest, modifier = Modifier.fillMaxWidth()) {
                        Text("重新登录")
                    }
                    PanelDivider(startPadding = 16.dp)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("注销登录", style = MaterialTheme.typography.bodyLarge)
                            CaptionText("退出教务会话并清除本机登录状态")
                        }
                        TextButton(
                            onClick = { pendingLogout = true },
                            enabled = !vm.logoutBusy
                        ) {
                            Text(if (vm.logoutBusy) "注销中…" else "注销")
                        }
                    }
                }
            }

            SectionTitle("课表显示")
            PanelSurface(Modifier.fillMaxWidth()) {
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
                            CaptionText("考试按时间与节次叠加到课表")
                        }
                        Switch(
                            checked = AppSettings.examsInTimetable.value,
                            onCheckedChange = { vm.setExamsInTimetable(it) }
                        )
                    }
                    PanelDivider(startPadding = 16.dp)
                    TextButton(onClick = { pendingReset = true }) {
                        Text("恢复教务原始课表")
                    }
                    CaptionText("清除本机新增与编辑的课程")
                }
            }

            SectionTitle("选课辅助")
            PanelSurface(Modifier.fillMaxWidth()) {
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
                            CaptionText("开启前需同意免责声明")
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
            PanelSurface(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    CaptionText(
                        "深浅色跟随系统",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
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
                            Text(
                                palette.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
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
            PanelSurface(Modifier.fillMaxWidth()) {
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
                            CaptionText("功能页显示源码查看与日志入口")
                        }
                        Switch(
                            checked = AppSettings.developerMode.value,
                            onCheckedChange = { AppSettings.setDeveloperMode(it) }
                        )
                    }
                    if (AppSettings.developerMode.value) {
                        PanelDivider(startPadding = 16.dp)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("捕获日志", style = MaterialTheme.typography.bodyLarge)
                                CaptionText("记录运行日志与闪退堆栈，仅保存在本机")
                            }
                            TextButton(onClick = { showLogCapture = true }) {
                                Text("查看")
                            }
                            Switch(
                                checked = AppSettings.captureLogEnabled.value,
                                onCheckedChange = { AppSettings.setCaptureLogEnabled(it) }
                            )
                        }
                    }
                }
            }

            SectionTitle("项目信息")
            PanelSurface(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("林大教务 · NEFUJwApp", style = MaterialTheme.typography.bodyLarge)
                    CaptionText("当前版本：${UpdateChecker.currentVersion(context)}")
                    CaptionText("数据来自教务页面自身的只读查询接口")
                    CaptionText("第三方个人开发，与学校官方无关")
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
                    "涉及教务接口调用，仅用于技术学习与交流，请勿用于正式选课。" +
                        "使用者自行承担全部后果，并遵守学校教务系统使用规定。\n\n" +
                        "开启后可随时在设置中关闭。"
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
            text = { Text("清除本机新增与编辑的课程？不会修改教务系统数据。") },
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
    if (pendingLogout) {
        AlertDialog(
            onDismissRequest = { pendingLogout = false },
            title = { Text("注销登录") },
            text = { Text("退出教务会话并清除本机登录状态？") },
            confirmButton = {
                TextButton(onClick = {
                    pendingLogout = false
                    onLogoutRequest()
                }) { Text("注销") }
            },
            dismissButton = {
                TextButton(onClick = { pendingLogout = false }) { Text("取消") }
            }
        )
    }
}
