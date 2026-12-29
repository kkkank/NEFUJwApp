package com.lindajw.app.ui.tools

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.WebLoader
import com.lindajw.app.model.CourseScoreData
import com.lindajw.app.model.CourseScoreFilters
import com.lindajw.app.model.CourseScoreRef
import com.lindajw.app.model.CourseScoreStat
import com.lindajw.app.ui.common.CourseEntryCard
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.FilterChipsRow
import com.lindajw.app.ui.common.FilterSearchBar
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip
import com.lindajw.app.ui.common.PanelSurface
import com.lindajw.app.ui.common.SectionTitle
import com.lindajw.app.ui.common.StatCard

/** 课程成绩查询分段：筛选 + 四项统计 + 成绩卡片列表 + 详情弹窗，嵌入考试 / 成绩页。 */
@Composable
fun CourseScoreSection(vm: AppViewModel) {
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

    LaunchedEffect(Unit) {
        vm.requireLoginThen { vm.loadCourseScores() }
    }

    fun currentFilters() = CourseScoreFilters(zytype, kksj, kcxz, kcsx, kcmc, xsfs)

    if (data == null) {
        when {
            loading -> LoadingView("正在加载成绩…")
            error != null -> ErrorView(error) { vm.requireLoginThen { vm.loadCourseScores() } }
            else -> EmptyView("暂无成绩数据")
        }
    } else {
        CourseScoreContent(
            data = data,
            loading = loading,
            error = error,
            zytype = zytype, kksj = kksj, kcxz = kcxz, kcsx = kcsx, xsfs = xsfs, kcmc = kcmc,
            onZytype = { zytype = it }, onKksj = { kksj = it }, onKcxz = { kcxz = it },
            onKcsx = { kcsx = it }, onXsfs = { xsfs = it }, onKcmc = { kcmc = it },
            onQuery = {
                detailIndex = -1
                vm.requireLoginThen { vm.applyCourseScoreFilters(currentFilters()) }
            },
            onDetail = { detailIndex = it }
        )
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
    data: CourseScoreData,
    loading: Boolean,
    error: String?,
    zytype: String, kksj: String, kcxz: String, kcsx: String, xsfs: String, kcmc: String,
    onZytype: (String) -> Unit, onKksj: (String) -> Unit, onKcxz: (String) -> Unit,
    onKcsx: (String) -> Unit, onXsfs: (String) -> Unit, onKcmc: (String) -> Unit,
    onQuery: () -> Unit,
    onDetail: (Int) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        FilterChipsRow {
            OptionChip("专业类型", data.zytypes, zytype, onZytype, labelPrefix = "专业类型")
            OptionChip("开课时间", data.terms, kksj, onKksj, labelPrefix = "开课时间")
            OptionChip("课程性质", data.kcxzs, kcxz, onKcxz, labelPrefix = "课程性质")
            OptionChip("课程属性", data.kcsxs, kcsx, onKcsx, labelPrefix = "课程属性")
            OptionChip("显示方式", data.xsfs, xsfs, onXsfs, labelPrefix = "显示方式")
        }
        FilterSearchBar(kcmc, onKcmc, "课程名称", !loading, onQuery)

        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != null) {
            PanelSurface(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionTitle("成绩汇总", modifier = Modifier.padding(vertical = 4.dp))
                Spacer(Modifier.height(8.dp))
                StatsBar(data)
                Spacer(Modifier.height(8.dp))
                SectionTitle("课程成绩", modifier = Modifier.padding(vertical = 4.dp))
            }
            items(data.rows.size) { i ->
                val ref = data.refs.getOrNull(i) ?: CourseScoreRef()
                ScoreCard(data.headers, data.rows[i], ref) { onDetail(i) }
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
            StatCard(
                label = item.label,
                value = item.stat.value.ifBlank { "—" },
                rank = item.stat.rank.takeIf { it.isNotBlank() }?.let { "专业排名：$it" }.orEmpty(),
                index = i,
                modifier = Modifier.width(150.dp).height(88.dp)
            )
            if (i < items.lastIndex) Spacer(Modifier.width(8.dp))
        }
    }
}

private data class StatItem(val label: String, val stat: CourseScoreStat)

/** 单条成绩卡片：突出课程名与成绩，其余字段以标签形式展示。 */
@Composable
private fun ScoreCard(
    headers: List<String>,
    row: List<String>,
    ref: CourseScoreRef,
    onClick: () -> Unit
) {
    CourseEntryCard(
        headers = headers,
        row = row,
        nameHeader = "课程名称",
        highlightHeader = "成绩",
        onClick = onClick,
        trailing = {
            if (ref.xs0101id.isNotBlank() || ref.jx0404id.isNotBlank()) {
                Text(
                    "查看成绩详情 ›",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    )
}

/** 成绩详情弹窗：内嵌只读 WebView 抓取 pscj_list.do 分项成绩。 */
@Composable
private fun ScoreDetailDialog(ref: CourseScoreRef, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 560.dp),
            RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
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
    val route = AppSettings.webVpnRoute.value
    val webView = remember(route) {
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = WebLoader.DESKTOP_UA
        }
    }
    var text by remember { mutableStateOf("正在加载…") }
    var failed by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }
    LaunchedEffect(ref, retryKey, route) {
        text = "正在加载…"
        failed = false
        val url = WebLoader.BASE_URL +
            "/jsxsd/kscj/pscj_list.do?xs0101id=${ref.xs0101id}&jx0404id=${ref.jx0404id}&cj0708id=${ref.cj0708id}&zcj=${ref.zcj}"
        val timeoutTask = Runnable {
            if (text == "正在加载…") {
                text = "加载超时，请检查网络后重试"
                failed = true
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: android.webkit.WebResourceRequest?
            ): Boolean = request?.url?.toString().orEmpty() != url

            override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                if (loadedUrl != url) return
                view?.evaluateJavascript(
                    "(function(){var t=(document.body&&document.body.innerText||'').replace(/\\n{2,}/g,'\\n').trim();return t;})()"
                ) { result ->
                    val value = result?.trim('"')?.replace("\\n", "\n").orEmpty()
                    text = value.ifBlank { "暂无分项成绩信息" }
                    view.removeCallbacks(timeoutTask)
                }
            }
        }
        webView.postDelayed(timeoutTask, 10_000)
        webView.stopLoading()
        webView.loadUrl(url)
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 440.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.surface)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (failed) {
                TextButton(onClick = { retryKey++ }) { Text("重试") }
            }
        }
    }
}
