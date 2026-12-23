package com.lindajw.app.ui.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lindajw.app.AppViewModel
import com.lindajw.app.model.TrainingPlanData
import com.lindajw.app.model.TrainingPlanFilters
import com.lindajw.app.ui.common.CourseEntryCard
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.FilterChipsRow
import com.lindajw.app.ui.common.FilterSearchBar
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip
import com.lindajw.app.ui.common.QueryStateNotices
import com.lindajw.app.ui.common.StatCard
import com.lindajw.app.ui.common.SubPageTopBar

/** 培养方案原生页：筛选 + 汇总 + 课程卡片列表。 */
@Composable
fun TrainingPlanScreen(vm: AppViewModel, onClose: () -> Unit) {
    val data = vm.trainingPlan
    val loading = vm.trainingPlanLoading
    val error = vm.trainingPlanError
    val filters = vm.trainingPlanFilters

    var kkxq by remember(filters) { mutableStateOf(filters.kkxq) }
    var kcxx by remember(filters) { mutableStateOf(filters.kcxx) }

    BackHandler(enabled = true) { onClose() }

    LaunchedEffect(Unit) {
        vm.autoRefreshTrainingPlanOnce()
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(
            title = "培养方案",
            onBack = onClose,
            onRefresh = { vm.requireLoginThen { vm.loadTrainingPlan(force = true) } },
            loading = loading,
            hasData = data != null
        )

        if (data == null) {
            when {
                loading -> LoadingView("正在加载培养方案…")
                error != null -> ErrorView(error) { vm.requireLoginThen { vm.loadTrainingPlan(force = true) } }
                else -> EmptyView("暂无培养方案数据")
            }
        } else {
            TrainingPlanContent(
                vm = vm,
                data = data,
                loading = loading,
                error = error,
                kkxq = kkxq, kcxx = kcxx,
                onKkxq = { kkxq = it }, onKcxx = { kcxx = it },
                onQuery = { vm.requireLoginThen { vm.applyTrainingPlanFilters(TrainingPlanFilters(kkxq, kcxx)) } }
            )
        }
    }
}

/** 培养方案主体：筛选区 + 汇总卡 + 课程卡片列表。 */
@Composable
private fun TrainingPlanContent(
    vm: AppViewModel,
    data: TrainingPlanData,
    loading: Boolean,
    error: String?,
    kkxq: String, kcxx: String,
    onKkxq: (String) -> Unit, onKcxx: (String) -> Unit,
    onQuery: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        FilterChipsRow {
            OptionChip("开课学期", data.terms, kkxq, onKkxq)
        }
        FilterSearchBar(kcxx, onKcxx, "课程信息", !loading, onQuery)

        QueryStateNotices(
            error = error,
            fromCache = vm.trainingPlanFromCache,
            loading = loading,
            cachedHint = "当前显示本地缓存，点右上角刷新获取最新培养方案",
            loginExpired = vm.trainingPlanLoginExpired,
            onRelogin = { vm.requireLoginThen { vm.loadTrainingPlan(force = true) } }
        )

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { PlanSummaryBar(data) }
            items(data.rows.size) { i ->
                PlanCourseCard(data.headers, data.rows[i])
            }
        }
    }
}

/** 四项汇总卡：课程数、总学分、总学时、必修门数，两列网格避免窄屏裁切。 */
@Composable
private fun PlanSummaryBar(data: TrainingPlanData) {
    val attrIdx = data.headers.indexOf("课程属性")
    val required = data.rows.count { row ->
        attrIdx >= 0 && row.getOrNull(attrIdx).orEmpty().contains("必修")
    }
    val items = listOf(
        "课程数" to "${data.rows.size}",
        "总学分" to formatNumber(data.totalCredits),
        "总学时" to "${data.totalHours}",
        "必修课程" to "$required"
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEachIndexed { rowIdx, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEachIndexed { colIdx, (label, value) ->
                    StatCard(
                        label = label,
                        value = value,
                        index = rowIdx * 2 + colIdx,
                        modifier = Modifier.weight(1f).height(84.dp)
                    )
                }
            }
        }
    }
}

private fun formatNumber(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

/** 单门培养方案课程卡片：突出课程名与学分，其余字段以标签形式展示。 */
@Composable
private fun PlanCourseCard(headers: List<String>, row: List<String>) {
    CourseEntryCard(
        headers = headers,
        row = row,
        nameHeader = "课程名称",
        highlightHeader = "学分",
        highlightFormat = { "$it 学分" },
        highlightStyle = MaterialTheme.typography.titleSmall,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    )
}
