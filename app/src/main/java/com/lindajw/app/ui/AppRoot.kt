package com.lindajw.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.AppLog
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.AutoLoginHelper
import com.lindajw.app.data.SameOriginBridge
import com.lindajw.app.data.UpdateChecker
import com.lindajw.app.data.UpdateInfo
import com.lindajw.app.data.AcademicApi
import com.lindajw.app.data.WebLoader
import com.lindajw.app.ui.exam.ExamScreen
import com.lindajw.app.ui.home.HomeScreen
import com.lindajw.app.ui.login.LoginScreen
import com.lindajw.app.ui.notice.NoticeScreen
import com.lindajw.app.ui.tools.Tool
import com.lindajw.app.ui.tools.ToolsScreen

@Composable
fun AppRoot() {
    val context = LocalContext.current
    var showManualLogin by rememberSaveable { mutableStateOf(false) }
    var currentTool by remember { mutableStateOf<Tool?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var noticeOpen by remember { mutableStateOf(false) }
    var loginKey by remember { mutableIntStateOf(0) }
    var startupGate by remember { mutableIntStateOf(0) }
    // 每次进入应用都回到主页，不恢复上次停留的 Tab
    var mainTab by remember { mutableIntStateOf(0) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    val vm: AppViewModel = viewModel()

    // 启动时静默检测更新：失败或无新版本均不提示
    LaunchedEffect(Unit) {
        if (vm.isNetworkAvailable()) {
            UpdateChecker.check(context) { info -> updateInfo = info }
        }
    }

    /** 进入手动登录页（仅无法自动登录时）。 */
    fun showLogin() {
        showManualLogin = true
        loginKey++
    }

    fun toast(msg: String) {
        Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    /**
     * 后台自动登录：成功后刷新数据并执行被搁置的操作。
     * 当前线路超时或异常时切换到另一条线路重试一次，切换后所有请求都按新线路地址发起。
     * @param startup 启动场景：缓存为当前学年则只从缓存恢复；会话失效重登传 false，始终联网刷新。
     * @param allowRouteSwitch 是否允许失败后切换线路重试
     */
    fun backgroundAutoLogin(startup: Boolean = false, allowRouteSwitch: Boolean = true) {
        val accounts = AppSettings.accounts.value
        if (accounts.isEmpty()) {
            showLogin()
            return
        }
        val account = accounts.firstOrNull { it.account == AppSettings.lastAccount.value }
            ?: accounts.first()
        AutoLoginHelper.login(
            context,
            account,
            onSuccess = {
                val pending = vm.consumePendingLoginAction()
                vm.resetForRelogin()
                val refresh = !startup || !vm.isCachedTimetableCurrentYear()
                if (refresh) vm.loadTimetable() else vm.initTimetable()
                showManualLogin = false
                pending?.invoke()
            },
            onFailure = { msg, retryable ->
                vm.clearSessionExpired()
                if (retryable && allowRouteSwitch) {
                    val switched = !WebLoader.webVpnRoute
                    AppLog.event(message = "自动登录失败触发换线：${if (switched) "直连->WebVPN" else "WebVPN->直连"}")
                    AppSettings.setWebVpnRoute(switched)
                    SameOriginBridge.clearSession()
                    toast("自动登录失败：$msg，已切换至${if (switched) "WebVPN" else "直连"}线路重试")
                    backgroundAutoLogin(startup = startup, allowRouteSwitch = false)
                } else if (vm.hasCachedTimetable()) {
                    // 本地有缓存时保留缓存课表，教务故障不打断离线查看
                    toast("自动登录未成功：$msg，当前显示缓存课表，可在设置中重新登录")
                } else {
                    toast("自动登录未成功：$msg，请手动登录")
                    showLogin()
                }
            }
        )
    }

    LaunchedEffect(startupGate) {
        if (!AppSettings.disclaimerAgreed.value) return@LaunchedEffect
        if (AppSettings.accounts.value.isEmpty()) {
            showLogin()
            return@LaunchedEffect
        }
        if (!vm.isNetworkAvailable()) return@LaunchedEffect
        // 已有登录态时直接复用会话
        AutoLoginHelper.checkSession(context) { loggedIn ->
            if (loggedIn) {
                showManualLogin = false
                vm.resetForRelogin()
                if (vm.isCachedTimetableCurrentYear()) vm.initTimetable() else vm.loadTimetable()
            } else if (AppSettings.canAutoLogin()) {
                backgroundAutoLogin(startup = true)
            } else {
                showLogin()
            }
        }
    }

    LaunchedEffect(vm.sessionExpired) {
        if (!vm.sessionExpired) return@LaunchedEffect
        if (AppSettings.canAutoLogin()) {
            backgroundAutoLogin()
        } else {
            showLogin()
        }
    }

    if (!AppSettings.disclaimerAgreed.value) {
        DisclaimerDialog(onAgree = {
            AppSettings.agreeDisclaimer()
            startupGate++
        })
    }

    when {
        showManualLogin -> key(loginKey) {
            LoginScreen(
                onLoginSuccess = {
                    val pending = vm.consumePendingLoginAction()
                    vm.resetForRelogin()
                    vm.loadTimetable()
                    showManualLogin = false
                    pending?.invoke()
                },
                onBack = {
                    // 放弃登录时丢弃搁置的动作
                    vm.consumePendingLoginAction()
                    vm.clearSessionExpired()
                    // 返回课表主页并清除可能打开的工具/设置页，恢复底部导航栏
                    mainTab = 0
                    currentTool = null
                    settingsOpen = false
                    noticeOpen = false
                    showManualLogin = false
                }
            )
        }
        else -> MainScaffold(
            vm,
            tab = mainTab,
            onTabChange = { mainTab = it },
            currentTool = currentTool,
            onToolChange = { currentTool = it },
            settingsOpen = settingsOpen,
            onSettingsChange = { settingsOpen = it },
            noticeOpen = noticeOpen,
            onNoticeChange = { noticeOpen = it },
            onLoginRequest = { vm.relogin { showLogin() } },
            onLogoutRequest = { vm.logout { showLogin() } }
        )
    }

    updateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { updateInfo = null },
            title = { Text("发现新版本") },
            text = {
                Column {
                    Text("当前版本：${UpdateChecker.currentVersion(context)}")
                    Text("最新版本：${info.version}")
                    if (info.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(info.notes, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.url)))
                    }
                    updateInfo = null
                }) { Text("前往下载") }
            },
            dismissButton = {
                TextButton(onClick = { updateInfo = null }) { Text("稍后") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    vm: AppViewModel,
    tab: Int,
    onTabChange: (Int) -> Unit,
    currentTool: Tool?,
    onToolChange: (Tool?) -> Unit,
    settingsOpen: Boolean,
    onSettingsChange: (Boolean) -> Unit,
    noticeOpen: Boolean,
    onNoticeChange: (Boolean) -> Unit,
    onLoginRequest: () -> Unit,
    onLogoutRequest: () -> Unit
) {

    LaunchedEffect(Unit) {
        vm.initTimetable()
    }

    // 登录态确认后静默读取首页通知数量，用于主页铃铛角标
    LaunchedEffect(vm.loginVerifiedAt) {
        if (vm.loginVerifiedAt > 0L && !vm.sessionExpired) {
            vm.loadNotices()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            // 进入「我的」子网页、设置页或通知页后隐藏底部导航，返回列表后恢复
            if (currentTool == null && !settingsOpen && !noticeOpen) {
                NavigationBar {
                    val items = listOf(
                        Triple("主页", Icons.Filled.Home, 0),
                        Triple("考试", Icons.Filled.DateRange, 1),
                        Triple("我的", Icons.Filled.Person, 2)
                    )
                    items.forEach { (label, icon, index) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { onTabChange(index) },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                noticeOpen -> NoticeScreen(vm, onClose = { onNoticeChange(false) })
                tab == 0 -> HomeScreen(vm, onNoticeClick = { onNoticeChange(true) })
                tab == 1 -> ExamScreen(vm)
                else -> ToolsScreen(
                    vm = vm,
                    currentTool = currentTool,
                    onToolChange = onToolChange,
                    settingsOpen = settingsOpen,
                    onSettingsChange = onSettingsChange,
                    onLoginRequest = onLoginRequest,
                    onLogoutRequest = onLogoutRequest
                )
            }
        }
    }
}

/** 首次启动免责声明，确认后才能继续使用。 */
@Composable
private fun DisclaimerDialog(onAgree: () -> Unit) {
    AlertDialog(
        onDismissRequest = { /* 不可通过点外部取消，必须显式确认 */ },
        title = { Text("免责声明") },
        text = {
            Column {
                val intro = "欢迎使用本应用。在开始使用前，请阅读并同意以下声明："
                val points = listOf(
                    "• 功能原理：本应用仅通过解析教务系统公开页面的 DOM 结构实现课表、考试、成绩等信息的展示，所有数据均来自教务系统页面本身的呈现。",
                    "• 隐私保护：账号密码仅使用系统密钥加密保存在本机，不上传、不共享给任何第三方服务器；应用不会收集或上传您的个人隐私信息。",
                    "• 使用性质：本应用为第三方个人开发的学习交流作品，与学校及教务系统官方无关，仅供交流学习使用，请勿用于任何商业用途。",
                    "• 风险提示：使用本应用产生的任何后果由使用者自行承担。若您不同意上述内容，请不要使用本应用。"
                )
                Text(intro, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    points.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAgree) { Text("同意并继续") }
        }
    )
}
