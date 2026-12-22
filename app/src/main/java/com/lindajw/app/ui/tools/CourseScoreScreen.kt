package com.lindajw.app.ui.tools

import androidx.activity.compose.BackHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.WebLoader
import com.lindajw.app.model.CourseScoreData
import com.lindajw.app.model.CourseScoreFilters
import com.lindajw.app.model.CourseScoreRef
import com.lindajw.app.model.CourseScoreStat
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip

/** 课程成绩查询原生页：筛选 + 四项统计 + 成绩卡片列表 + 详情弹窗。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseScoreScreen(vm: AppViewModel, onClose: () -> Unit) {
    val data = vm.courseScore
    val loading = vm.courseScoreLoading
    val error = vm.courseScoreError
    val filters = vm.courseScoreFilters

    var zytype by remember(filters) { mutableStateOf(filters.zytype) }
    var kksj by remember(filters) { mutableStateOf(filters.kksj) }
    var kcxz by remember(filters) { mutableStateOf(filters.kcxz) }
    var kcsx by remember(filters) { mutableStateOf(filters.kcsx) }
    var xsfs by remember(filters) { mutableStateOf(filters.xsfs) }
    var kcmc by remember(filters) { mutableStateOf(filters.kcmc) }
    var detailIndex by remember { mutableStateOf(-1) }

    // 详情弹窗打开时交由 Dialog 处理返回，否则拦截系统返回键回到工具列表
    BackHandler(enabled = detailIndex < 0) { onClose() }

    LaunchedEffect(Unit) {
        vm.autoRefreshCourseScoreOnce()
    }

    fun currentFilters() = CourseScoreFilters(zytype, kksj, kcxz, kcsx, kcmc, xsfs)

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            modifier = Modifier.zIndex(1f),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            title = { Text("课程成绩查询", maxLines = 1) },
            navigationIcon = {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                IconButton(onClick = { vm.requireLoginThen { vm.loadCourseScores(force = true) } }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
            }
        )
        if (loading && data != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        if (data == null) {
            when {
                loading -> LoadingView("正在加载成绩…")
                error != null -> ErrorView(error) { vm.requireLoginThen { vm.loadCourseScores(force = true) } }
                else -> EmptyView("暂无成绩数据")
            }
        } else {
            CourseScoreContent(
                vm = vm,
                data = data,
                loading = loading,
                error = error,
                zytype = zytype, kksj = kksj, kcxz = kcxz, kcsx = kcsx, xsfs = xsfs, kcmc = kcmc,
                onZytype = { zytype = it }, onKksj = { kksj = it }, onKcxz = { kcxz = it },
                onKcsx = { kcsx = it }, onXsfs = { xsfs = it }, onKcmc = { kcmc = it },
                onQuery = { vm.requireLoginThen { vm.applyCourseScoreFilters(currentFilters()) } },
                onDetail = { detailIndex = it }
            )
        }
    }

    if (data != null && detailIndex in data.rows.indices) {
        val ref = data.refs.getOrNull(detailIndex) ?: CourseScoreRef()
        if (ref.xs0101id.isNotBlank() || ref.jx0404id.isNotBlank()) {
            ScoreDetailDialog(ref = ref, onDismiss = { detailIndex = -1 })
        }
    }
}

/** 成绩主体：筛选区 + 统计 + 列表。 */
@Composable
private fun CourseScoreContent(
    vm: AppViewModel,
    data: CourseScoreData,
    loading: Boolean,
    error: String?,
    zytype: String, kksj: String, kcxz: String, kcsx: String, xsfs: String, kcmc: String,
    onZytype: (String) -> Unit, onKksj: (String) -> Unit, onKcxz: (String) -> Unit,
    onKcsx: (String) -> Unit, onXsfs: (String) -> Unit, onKcmc: (String) -> Unit,
    onQuery: () -> Unit,
    onDetail: (Int) -> Unit
) {
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                OptionChip("专业类型", data.zytypes, zytype, onZytype)
                Spacer(Modifier.width(8.dp))
                OptionChip("开课时间", data.terms, kksj, onKksj)
                Spacer(Modifier.width(8.dp))
                OptionChip("课程性质", data.kcxzs, kcxz, onKcxz)
                Spacer(Modifier.width(8.dp))
                OptionChip("课程属性", data.kcsxs, kcsx, onKcsx)
                Spacer(Modifier.width(8.dp))
                OptionChip("显示方式", data.xsfs, xsfs, onXsfs)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = kcmc,
                    onValueChange = onKcmc,
                    label = { Text("课程名称") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        onQuery()
                    })
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    focusManager.clearFocus()
                    onQuery()
                }, enabled = !loading) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("查询")
                }
            }
        }

        if (error != null) {
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { StatsBar(data) }
            items(data.rows.size) { i ->
                val ref = data.refs.getOrNull(i) ?: CourseScoreRef()
                ScoreCard(data.headers, data.rows[i], ref) { onDetail(i) }
            }
            if (vm.courseScoreFromCache) {
                item {
                    CaptionText(
                        if (loading) "后台正在更新，当前显示本地缓存"
                        else "当前显示本地缓存，点右上角刷新获取最新成绩"
                    )
                }
            }
        }
    }
}

/** 四项统计卡片。 */
@Composable
private fun StatsBar(data: CourseScoreData) {
    val items = listOf(
        StatItem("平均学分绩点", data.stats.pjxfjd),
        StatItem("加权平均成绩", data.stats.jqpjf),
        StatItem("必修加权平均", data.stats.bxjqpjf),
        StatItem("算术平均成绩", data.stats.sspjf)
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        items.forEachIndexed { i, item ->
            Card(
                modifier = Modifier.width(150.dp).height(88.dp),
                colors = CardDefaults.cardColors(containerColor = statContainer(i))
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.label, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        item.stat.value.ifBlank { "—" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.stat.rank.isNotBlank()) {
                        Text(item.stat.rank, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (i < items.lastIndex) Spacer(Modifier.width(8.dp))
        }
    }
}

private data class StatItem(val label: String, val stat: CourseScoreStat)

/** 统计卡配色，跟随 MD3 角色色。 */
@Composable
private fun statContainer(index: Int): Color = when (index) {
    0 -> MaterialTheme.colorScheme.primaryContainer
    1 -> MaterialTheme.colorScheme.secondaryContainer
    2 -> MaterialTheme.colorScheme.tertiaryContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
}

/** 单条成绩卡片：突出课程名与成绩，其余字段以标签形式展示。 */
@Composable
private fun ScoreCard(
    headers: List<String>,
    row: List<String>,
    ref: CourseScoreRef,
    onClick: () -> Unit
) {
    val nameIdx = headers.indexOf("课程名称")
    val scoreIdx = headers.indexOf("成绩")
    val name = row.getOrNull(nameIdx).orEmpty()
    val score = row.getOrNull(scoreIdx).orEmpty()
    Card(onClick = onClick, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (score.isNotBlank()) {
                    Text(score, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(6.dp))
            for (i in headers.indices) {
                if (i == nameIdx || i == scoreIdx) continue
                val v = row.getOrNull(i).orEmpty()
                if (v.isBlank()) continue
                Row {
                    CaptionText("${headers[i]}：")
                    Text(v, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (ref.xs0101id.isNotBlank() || ref.jx0404id.isNotBlank()) {
                TextButton(onClick = onClick, modifier = Modifier.padding(top = 4.dp)) {
                    Text("查看成绩详情")
                }
            }
        }
    }
}

/** 成绩详情弹窗：内嵌只读 WebView 抓取 pscj_list.do 分项成绩。 */
@Composable
private fun ScoreDetailDialog(ref: CourseScoreRef, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 560.dp),
            RoundedCornerShape(12.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("成绩详情", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                Spacer(Modifier.height(8.dp))
                ScoreDetailContent(ref = ref)
            }
        }
    }
}

/** 详情内容：隐藏 WebView 抓取分项成绩页并转为可读文本。 */
@Composable
private fun ScoreDetailContent(ref: CourseScoreRef) {
    val context = LocalContext.current
    val webView = remember {
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = WebLoader.DESKTOP_UA
        }
    }
    var text by remember { mutableStateOf("正在加载…") }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    LaunchedEffect(ref) {
        val url = WebLoader.BASE_URL +
            "/jsxsd/kscj/pscj_list.do?xs0101id=${ref.xs0101id}&jx0404id=${ref.jx0404id}&cj0708id=${ref.cj0708id}&zcj=${ref.zcj}"
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(
                    "(function(){var t=(document.body&&document.body.innerText||'').replace(/\\n{2,}/g,'\\n').trim();return t;})()"
                ) { result ->
                    val value = result?.trim('"')?.replace("\\n", "\n").orEmpty()
                    if (value.isNotBlank()) text = value
                }
            }
        }
        webView.loadUrl(url)
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 440.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.surface)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
