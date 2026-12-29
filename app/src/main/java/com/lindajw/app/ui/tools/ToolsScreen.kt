package com.lindajw.app.ui.tools

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.lindajw.app.ui.common.PanelDivider
import com.lindajw.app.ui.common.PanelRow
import com.lindajw.app.ui.common.PanelSurface
import com.lindajw.app.ui.common.SectionTitle
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.GrabberSettings
import com.lindajw.app.data.UserScriptStore
import com.lindajw.app.data.WebLoader
import com.lindajw.app.model.StudentProfile
import com.lindajw.app.ui.settings.SettingsScreen
import org.json.JSONObject

/** 抢课入口图标。 */
internal val GrabberIcon: ImageVector = ImageVector.Builder(
    name = "CourseGrabber",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(11f, 21f)
        lineTo(10f, 21f)
        lineTo(11f, 14f)
        lineTo(7.5f, 14f)
        curveTo(6.92f, 14f, 6.93f, 13.68f, 7.12f, 13.34f)
        curveTo(7.31f, 13f, 7.17f, 13.26f, 7.19f, 13.22f)
        curveTo(8.48f, 10.94f, 10.42f, 7.54f, 13f, 3f)
        lineTo(14f, 3f)
        lineTo(13f, 10f)
        lineTo(16.5f, 10f)
        curveTo(16.99f, 10f, 17.06f, 10.33f, 16.97f, 10.51f)
        lineTo(16.9f, 10.66f)
        curveTo(12.96f, 17.55f, 11f, 21f, 11f, 21f)
        close()
    }
}.build()

/** 工具条目：教务系统功能页面路径；requiresLogin 为 false 时允许离线进入缓存页。 */
data class Tool(
    val title: String,
    val desc: String,
    val path: String,
    val icon: ImageVector,
    val requiresLogin: Boolean = true
)

private const val FULL_WEB_HOME_PATH = "/jsxsd/framework/xsMainV.htmlx"
private const val TRAINING_PLAN_PATH = "/jsxsd/pyfa/pyfa_query"
private const val SELECT_CENTER_PATH = "/jsxsd/xsxk/xklc_list"
private const val CLASSROOM_USAGE_PATH = "/jsxsd/kbxx/jsjy_query"
private const val COURSE_OFFERING_PATH = "/jsxsd/xkgl/kkkcxxQuery"

/** 教务功能入口。 */
private val ACADEMIC_TOOLS = listOf(
    Tool("网页版教务系统", "完整教务网页", FULL_WEB_HOME_PATH, Icons.Filled.Home),
    Tool("教学执行计划", "专业教学执行计划", TRAINING_PLAN_PATH, Icons.AutoMirrored.Filled.List, requiresLogin = false),
    Tool("开课课程信息查询", "按学期、院系、课程筛选", COURSE_OFFERING_PATH, Icons.Filled.Search),
    Tool("学生选课中心", "选课轮次与选课入口", SELECT_CENTER_PATH, Icons.Filled.Create),
    Tool("教室使用情况", "按周次或日期查询教室占用", CLASSROOM_USAGE_PATH, Icons.Filled.Place)
)

/** 应用管理入口。 */
private val SETTINGS_TOOL = Tool("应用设置", "账号、线路与主题", "", Icons.Filled.Settings)

@Composable
fun ToolsScreen(
    vm: AppViewModel,
    currentTool: Tool?,
    onToolChange: (Tool?) -> Unit,
    settingsOpen: Boolean,
    onSettingsChange: (Boolean) -> Unit,
    onLoginRequest: () -> Unit = {},
    onLogoutRequest: () -> Unit = {}
) {
    val tool = currentTool
    when {
        settingsOpen -> SettingsScreen(
            vm = vm,
            onBack = { onSettingsChange(false) },
            onLoginRequest = onLoginRequest,
            onLogoutRequest = onLogoutRequest
        )
        tool?.path == TRAINING_PLAN_PATH -> TrainingPlanScreen(
            vm = vm,
            onClose = { onToolChange(null) }
        )
        tool?.path == CLASSROOM_USAGE_PATH -> ClassroomUsageScreen(
            vm = vm,
            onClose = { onToolChange(null) }
        )
        tool?.path == COURSE_OFFERING_PATH -> CourseOfferingScreen(
            vm = vm,
            onClose = { onToolChange(null) }
        )
        tool != null -> ToolWebView(
            tool,
            vm = vm,
            onClose = { onToolChange(null) }
        )
        else -> ProfileList(
            vm = vm,
            onLoginRequest = onLoginRequest,
            onOpen = { item ->
                if (item.path.isBlank()) {
                    onSettingsChange(true)
                } else {
                    // 原生缓存页允许离线进入，网页功能需先确认登录态并在登录后重放打开动作
                    if (item.requiresLogin) vm.requireLoginThen { onToolChange(item) }
                    else onToolChange(item)
                }
            }
        )
    }
}

/** 「我的」页。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileList(
    vm: AppViewModel,
    onLoginRequest: () -> Unit,
    onOpen: (Tool) -> Unit
) {
    val currentAccount = AppSettings.accounts.value
        .firstOrNull { it.account == AppSettings.lastAccount.value }
        ?.account.orEmpty()
    val loggedIn = !vm.sessionExpired && vm.loginVerifiedAt > 0L

    LaunchedEffect(loggedIn) {
        if (loggedIn) vm.requireLoginThen { vm.loadStudentProfile() }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    "我的",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ProfileHeader(
                    account = currentAccount,
                    profile = vm.studentProfile,
                    profileLoading = vm.studentProfileLoading,
                    loggedIn = loggedIn,
                    onLoginRequest = onLoginRequest
                )
            }
            item {
                SectionTitle("教务功能")
                Spacer(Modifier.height(8.dp))
                ProfileGroup(ACADEMIC_TOOLS, onOpen = onOpen)
            }
            item {
                SectionTitle("应用")
                Spacer(Modifier.height(8.dp))
                ProfileGroup(listOf(SETTINGS_TOOL), onOpen = onOpen)
            }
        }
    }
}

/** 个人信息卡片：数据取自教务学籍卡片，仅驻留内存。 */
@Composable
private fun ProfileHeader(
    account: String,
    profile: StudentProfile?,
    profileLoading: Boolean,
    loggedIn: Boolean,
    onLoginRequest: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val displayName = profile?.name.orBlankFallback(account)
    val infoRows = listOf(
        "学号" to profile?.studentId.orEmpty(),
        "学院" to profile?.college.orEmpty(),
        "专业" to profile?.major.orEmpty(),
        "班级" to profile?.className.orEmpty(),
        "学制" to profile?.studyLength.orEmpty()
    ).filter { it.second.isNotBlank() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(scheme.primary, scheme.primary.copy(alpha = 0.86f))))
    ) {
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 24.dp, y = (-28).dp)
                .size(120.dp).clip(CircleShape)
                .background(scheme.onPrimary.copy(alpha = 0.08f))
        )
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = (-30).dp, y = 26.dp)
                .size(90.dp).clip(CircleShape)
                .background(scheme.onPrimary.copy(alpha = 0.06f))
        )
        Column(Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = scheme.onPrimary.copy(alpha = 0.18f)
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.padding(13.dp).size(30.dp)
                    )
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(
                        if (displayName.isBlank()) "未登录" else displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(
                                    if (loggedIn) scheme.onPrimary
                                    else scheme.onPrimary.copy(alpha = 0.5f)
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (loggedIn) "已登录" else "未登录",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onPrimary.copy(alpha = 0.9f)
                        )
                    }
                }
                OutlinedButton(
                    onClick = onLoginRequest,
                    modifier = Modifier.padding(start = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onPrimary),
                    border = BorderStroke(1.dp, scheme.onPrimary.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        "重新登录",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            if (infoRows.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = scheme.onPrimary.copy(alpha = 0.2f), thickness = 1.dp)
                Spacer(Modifier.height(10.dp))
                infoRows.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(
                            "$label：",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onPrimary.copy(alpha = 0.75f)
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (loggedIn) {
                Spacer(Modifier.height(12.dp))
                Text(
                    if (profileLoading) "正在读取个人信息…" else if (account.isNotBlank()) "账号：$account" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun String?.orBlankFallback(fallback: String): String =
    this?.trim().orEmpty().ifBlank { fallback }

/** 分组列表容器。 */
@Composable
private fun ProfileGroup(tools: List<Tool>, onOpen: (Tool) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    PanelSurface {
        tools.forEachIndexed { index, tool ->
            if (index > 0) PanelDivider()
            val isSettings = tool.path.isBlank()
            PanelRow(
                title = tool.title,
                subtitle = tool.desc,
                icon = tool.icon,
                iconContainer = if (isSettings) scheme.secondaryContainer else scheme.primaryContainer,
                iconTint = if (isSettings) scheme.onSecondaryContainer else scheme.onPrimaryContainer,
                showChevron = true,
                onClick = { onOpen(tool) }
            )
        }
    }
}

/** 解除 html/body 与表格父链的高度限制。 */
private val HEIGHT_FIX_JS = """
(function(){
  var css = ''
    + 'html,body{height:auto!important;min-height:100%!important;max-height:none!important;overflow:visible!important;display:block!important;}'
    + '.qz-body{height:auto!important;min-height:100%!important;max-height:none!important;overflow:visible!important;display:block!important;}'
    + '.dayTable,.dayTable.clearfix{height:auto!important;min-height:0!important;overflow:visible!important;display:block!important;}'
    + '.layui-table-content,.layui-table-view,.layui-table-box{height:auto!important;min-height:0!important;max-height:none!important;overflow:visible!important;}'
    + '.layui-table-body,.layui-table-main{height:auto!important;min-height:0!important;max-height:none!important;overflow:visible!important;position:static!important;}'
    + 'table.layui-table{height:auto!important;width:100%!important;max-width:100%!important;table-layout:auto!important;}';
  var st = document.getElementById('__jw_height_fix');
  if(!st){ st = document.createElement('style'); st.id = '__jw_height_fix'; (document.head||document.documentElement).appendChild(st); }
  st.textContent = css;
  function apply(){
    try{
      var sels = ['html','body','.qz-body','.dayTable','.layui-table-content','.layui-table-view','.layui-table-box','.layui-table-body','.layui-table-main'];
      for(var s=0;s<sels.length;s++){
        var els = document.querySelectorAll(sels[s]);
        for(var i=0;i<els.length;i++){
          els[i].style.setProperty('height','auto','important');
          els[i].style.setProperty('min-height','0px','important');
          els[i].style.setProperty('max-height','none','important');
          els[i].style.setProperty('overflow','visible','important');
        }
      }
      var tbls = document.querySelectorAll('table.layui-table');
      for(var j=0;j<tbls.length;j++) tbls[j].style.setProperty('height','auto','important');
    }catch(e){}
  }
  apply();
})()
""".trimIndent()

/** 全宽容器撑至 innerWidth。 */
private val WIDTH_FIX_JS = """
(function(){
  try{
    var vw = window.innerWidth || document.documentElement.clientWidth;
    var roots = [document.documentElement, document.body];
    var rs = document.querySelectorAll('.qz-body,.index-header,.index-main,.search-content,.dayTable,.layui-fluid');
    for (var i = 0; i < rs.length; i++) roots.push(rs[i]);
    for (var j = 0; j < roots.length; j++) {
      var e = roots[j];
      if (!e) continue;
      e.style.setProperty('width', vw + 'px', 'important');
      e.style.setProperty('min-width', vw + 'px', 'important');
      e.style.setProperty('max-width', 'none', 'important');
    }
  }catch(e){}
})()
""".trimIndent()

/** 桌面环境伪装：覆盖 UA-CH 的 mobile/platform 属性。 */
private val DESKTOP_ENV_JS = """
(function(){
  try{ Object.defineProperty(navigator,'platform',{get:function(){return 'Win32';},configurable:true}); }catch(e){}
  try{
    var brands=[{brand:'Not(A:Brand',version:'8'},{brand:'Chromium',version:'124'},{brand:'Google Chrome',version:'124'}];
    var uad={brands:brands,mobile:false,platform:'Windows'};
    uad.getHighEntropyValues=function(){return Promise.resolve({architecture:'x86',bitness:'64',brands:brands,mobile:false,model:'',platform:'Windows',platformVersion:'10.0.0',uaFullVersion:'124.0.0.0',wow64:false});};
    Object.defineProperty(navigator,'userAgentData',{get:function(){return uad;},configurable:true});
  }catch(e){}
})()
""".trimIndent()

/** 存在 #person 框架时把根容器撑至视口高度。 */
private val HOME_FRAME_FIX_JS = """
(function(){
  if (!document.getElementById('person')) return;
  try{
    var vh = window.innerHeight || document.documentElement.clientHeight;
    var roots = [document.documentElement, document.body];
    var qb = document.querySelector('.qz-body');
    if (qb) roots.push(qb);
    for (var i = 0; i < roots.length; i++) {
      var e = roots[i];
      if (!e) continue;
      e.style.setProperty('height', vh + 'px', 'important');
      e.style.setProperty('min-height', vh + 'px', 'important');
    }
    var im = document.querySelector('.index-main');
    if (im) {
      im.style.setProperty('height', Math.max(0, vh - 56) + 'px', 'important');
      im.style.setProperty('min-height', Math.max(0, vh - 56) + 'px', 'important');
    }
    var mr = document.querySelector('.main-right');
    if (mr) mr.style.setProperty('height', '100%', 'important');
    var mrc = document.querySelector('.main-right-content');
    if (mrc) {
      mrc.style.setProperty('height', 'calc(100% - 40px)', 'important');
      mrc.style.setProperty('overflow-y', 'auto', 'important');
    }
    var pf = document.getElementById('person');
    if (pf) {
      pf.style.setProperty('width', '100%', 'important');
      pf.style.setProperty('height', '100%', 'important');
    }
  }catch(e){}
})()
""".trimIndent()

/**
 * 选课页适配：统一 980px 布局视口并保留顶部折叠态，由内向外递归展开底部多层 iframe。
 * 各选课标签共用第三层 iframe，切换时解除百分比高度链与内嵌滚动容器并按内容高度回填。
 */
private val SELECT_CLASS_FIX_JS = """
(function(){
  if (!document.querySelector('.select-class')) return;
  var vm = document.querySelector('meta[name=viewport]');
  if (vm && vm.getAttribute('content') !== 'width=980') vm.setAttribute('content', 'width=980');
  var st = document.getElementById('__jw_xk_fix');
  if (!st) { st = document.createElement('style'); st.id = '__jw_xk_fix'; }
  st.textContent = ''
    + '.select-class{display:flex!important;flex-direction:column!important;height:auto!important;min-height:0!important;overflow:visible!important;}'
    + '.select-bottom{height:auto!important;min-height:0!important;}'
    + '.select-bottom iframe{display:block!important;width:100%!important;border:0!important;}';
  (document.head || document.documentElement).appendChild(st);
  var f = document.getElementById('selectBottom');
  if (!f) return;
  // 解除教务 selectBottom.css 的百分比高度链，使各层文档高度由内容决定
  var frameCss = 'html,body,.qz-body,.selectBottom,.layui-tab,.layui-tab-content,.item-xfyq.bottom1{height:auto!important;min-height:0!important;max-height:none!important;overflow:visible!important;}';
  function fitDoc(doc, depth){
    if (!doc || !doc.body || depth > 3) return 0;
    var ist = doc.getElementById('__jw_xk_frame_fix');
    if (!ist) { ist = doc.createElement('style'); ist.id = '__jw_xk_frame_fix'; (doc.head||doc.documentElement).appendChild(ist); }
    ist.textContent = frameCss;
    var vh = doc.documentElement.clientHeight;
    var els = doc.querySelectorAll('*');
    for (var j = 0; j < els.length; j++) {
      var e = els[j], tag = e.tagName;
      if (tag === 'TABLE' || tag === 'TR' || tag === 'TD' || tag === 'TH' || tag === 'IMG' || tag === 'INPUT' || tag === 'BUTTON' || tag === 'SVG') continue;
      var cs = doc.defaultView.getComputedStyle(e);
      var eh = parseFloat(cs.height) || 0;
      if (cs.overflowY === 'auto' || cs.overflowY === 'scroll' || (vh > 0 && (Math.abs(eh - vh) <= 4 || Math.abs(eh - (vh - 45)) <= 4 || Math.abs(eh - (vh - 40)) <= 4))) {
        e.style.setProperty('height', 'auto', 'important');
        e.style.setProperty('min-height', '0', 'important');
        e.style.setProperty('max-height', 'none', 'important');
        e.style.setProperty('overflow-y', 'visible', 'important');
      }
    }
    var frames = doc.querySelectorAll('iframe');
    for (var i = 0; i < frames.length; i++) {
      var child = frames[i];
      child.style.setProperty('height', '120px', 'important');
      try {
        var inner = fitDoc(child.contentDocument, depth + 1);
        if (inner > 0) child.style.setProperty('height', Math.min(Math.max(inner, 120), 6000) + 'px', 'important');
      } catch (e) {}
      // 标签切换会改写同一 iframe 的 src，load 后重新按内容回填
      if (!child.__jwXkBound) { child.__jwXkBound = true; child.addEventListener('load', fit); }
    }
    return Math.max(doc.body.scrollHeight, doc.documentElement.scrollHeight);
  }
  function fit(){
    try {
      f.style.setProperty('height', '120px', 'important');
      var h = fitDoc(f.contentDocument, 0);
      f.style.setProperty('height', Math.min(Math.max(h, 120), 6000) + 'px', 'important');
    } catch (e) {}
  }
  if (!f.__jwXkBound) { f.__jwXkBound = true; f.addEventListener('load', fit); }
  fit();
})()
""".trimIndent()

/** 登录表单探测：账号密码输入框同时存在即判定为登录页。 */
private val LOGIN_FORM_JS = """
(function(){var a=document.getElementById('userAccount');var p=document.getElementById('userPassword');return !!(a&&p);})()
""".trimIndent()

/** 会话失效探测：页面内容为服务端返回的裸 JSON（如 flag1=2 请先重新登录）而非 HTML。 */
private val SESSION_JSON_JS = """
(function(){var t=(document.body&&document.body.innerText||'').trim();return t.indexOf('"flag1"')>=0&&t.indexOf('"msgContent"')>=0;})()
""".trimIndent()

/** 布局注入轮询句柄，销毁 WebView 时撤销定时任务。 */
private class LayoutPoll {
    var active = false
    var task: Runnable? = null
}

/** 应用内浏览器：WebView 配置、缩放与布局注入。 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ToolWebView(
    tool: Tool,
    vm: AppViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val route = AppSettings.webVpnRoute.value
    var canGoBack by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var loginFormDetected by remember(tool.path, route) { mutableStateOf(false) }
    var sessionJsonHandled by remember(tool.path, route) { mutableStateOf(false) }
    var showScriptManager by remember { mutableStateOf(false) }
    var showPageSource by remember { mutableStateOf(false) }
    var showGrabber by remember { mutableStateOf(false) }
    val grabberEnabled by GrabberSettings.enabled
    val developerMode by AppSettings.developerMode
    val isFullWeb = tool.path == FULL_WEB_HOME_PATH
    val isSelectCenter = tool.path == SELECT_CENTER_PATH
    val layoutPoll = remember(tool.path, route) { LayoutPoll() }

    val webView = remember(tool.path, route) {
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            if (isFullWeb) settings.userAgentString = WebLoader.DESKTOP_UA
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            setInitialScale(100)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progress = newProgress
                }
            }
            webViewClient = object : WebViewClient() {
                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                    canGoBack = view.canGoBack()
                }
                override fun onPageFinished(view: WebView, url: String) {
                    canGoBack = view.canGoBack()
                    if (!loginFormDetected) {
                        view.evaluateJavascript(LOGIN_FORM_JS) { result ->
                            if (!loginFormDetected && result?.trim() == "true") {
                                loginFormDetected = true
                                // 会话失效时清缓存并强制校验
                                vm.requireLoginAfterSessionLoss { view.reload() }
                            }
                        }
                    }
                    // 会话失效裸 JSON 走登录流程，仅处理一次
                    if (!sessionJsonHandled) {
                        view.evaluateJavascript(SESSION_JSON_JS) { result ->
                            if (!sessionJsonHandled && result?.trim() == "true") {
                                sessionJsonHandled = true
                                vm.requireLoginAfterSessionLoss { view.reload() }
                            }
                        }
                    }
                    view.evaluateJavascript(DESKTOP_ENV_JS, null)
                    view.evaluateJavascript(HEIGHT_FIX_JS, null)
                    view.evaluateJavascript(WIDTH_FIX_JS, null)
                    view.evaluateJavascript(HOME_FRAME_FIX_JS, null)
                    view.evaluateJavascript(SELECT_CLASS_FIX_JS, null)
                    if (isSelectCenter && GrabberSettings.enabled.value) {
                        view.evaluateJavascript(COURSE_GRABBER_JS, null)
                        val cfgLiteral = JSONObject.quote(GrabberSettings.config.value.toJson())
                        view.evaluateJavascript(
                            "window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.applyConfig($cfgLiteral)",
                            null
                        )
                    }
                    injectUserScripts(view, url)
                    if (!layoutPoll.active) {
                        layoutPoll.active = true
                        fun poll() {
                            val task = Runnable {
                                if (!layoutPoll.active) return@Runnable
                                view.evaluateJavascript(HEIGHT_FIX_JS, null)
                                view.evaluateJavascript(WIDTH_FIX_JS, null)
                                view.evaluateJavascript(HOME_FRAME_FIX_JS, null)
                                view.evaluateJavascript(SELECT_CLASS_FIX_JS, null)
                                poll()
                            }
                            layoutPoll.task = task
                            view.postDelayed(task, 1200)
                        }
                        poll()
                    }
                }
            }
            loadUrl(WebLoader.BASE_URL + tool.path)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            layoutPoll.active = false
            layoutPoll.task?.let { webView.removeCallbacks(it) }
            webView.destroy()
        }
    }

    // 开关切换时同步注入或停止抢课引擎
    LaunchedEffect(isSelectCenter, grabberEnabled) {
        if (!isSelectCenter) return@LaunchedEffect
        if (grabberEnabled) {
            webView.evaluateJavascript(COURSE_GRABBER_JS, null)
            val cfgLiteral = JSONObject.quote(GrabberSettings.config.value.toJson())
            webView.evaluateJavascript(
                "window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.applyConfig($cfgLiteral)",
                null
            )
        } else {
            webView.evaluateJavascript(
                "window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.stop()",
                null
            )
            showGrabber = false
        }
    }

    BackHandler(enabled = !showGrabber) {
        if (canGoBack) {
            webView.goBack()
        } else {
            onClose()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                // 固定绘制层级
                modifier = Modifier.zIndex(1f),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        tool.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (canGoBack) webView.goBack() else onClose() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (isSelectCenter && grabberEnabled) {
                        IconButton(onClick = { showGrabber = true }) {
                            Icon(GrabberIcon, contentDescription = "抢课助手")
                        }
                    }
                    if (developerMode) {
                        IconButton(onClick = { showPageSource = true }) {
                            Icon(Icons.Filled.Info, contentDescription = "查看页面源码")
                        }
                    }
                    IconButton(onClick = { showScriptManager = true }) {
                        Icon(Icons.Filled.Build, contentDescription = "脚本管理")
                    }
                    IconButton(onClick = { webView.reload() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                }
            )
            if (progress < 100) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AndroidView(
                factory = { webView },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
        if (showScriptManager) {
            ScriptManagerSheet(onDismiss = { showScriptManager = false })
        }
        if (showPageSource) {
            PageSourceSheet(
                webView = webView,
                title = tool.title,
                onDismiss = { showPageSource = false }
            )
        }
        if (showGrabber && isSelectCenter && grabberEnabled) {
            CourseGrabberSheet(
                webView = webView,
                onDismiss = { showGrabber = false }
            )
        }
    }
}

/** 按当前页面 URL 注入启用且命中的用户脚本；不命中或列表为空时跳过。 */
private fun injectUserScripts(view: WebView, url: String) {
    if (url.isBlank()) return
    UserScriptStore.scripts.value
        .filter { it.enabled && UserScriptStore.matches(url, it) }
        .forEach { script ->
            view.evaluateJavascript(UserScriptStore.injectionCode(script), null)
        }
}
