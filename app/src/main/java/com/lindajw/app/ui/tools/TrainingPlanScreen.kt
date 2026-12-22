package com.lindajw.app.ui.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lindajw.app.AppViewModel
import com.lindajw.app.model.TrainingPlanData
import com.lindajw.app.model.TrainingPlanFilters
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip

/** 培养方案原生页：筛选 + 汇总 + 课程卡片列表。 */
@OptIn(ExperimentalMaterial3Api::class)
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
        TopAppBar(
            modifier = Modifier.zIndex(1f),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            title = { Text("培养方案", maxLines = 1) },
            navigationIcon = {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                IconButton(onClick = { vm.requireLoginThen { vm.loadTrainingPlan(force = true) } }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
            }
        )
        if (loading && data != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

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
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                OptionChip("开课学期", data.terms, kkxq, onKkxq)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = kcxx,
                    onValueChange = onKcxx,
                    label = { Text("课程信息") },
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
            item { PlanSummaryBar(data) }
            items(data.rows.size) { i ->
                PlanCourseCard(data.headers, data.rows[i])
            }
            if (vm.trainingPlanFromCache) {
                item {
                    CaptionText(
                        if (loading) "后台正在更新，当前显示本地缓存"
                        else "当前显示本地缓存，点右上角刷新获取最新培养方案"
                    )
                }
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
                    Card(
                        modifier = Modifier.weight(1f).height(84.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = planStatContainer(rowIdx * 2 + colIdx)
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(label, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                value,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun planStatContainer(index: Int): Color = when (index) {
    0 -> MaterialTheme.colorScheme.primaryContainer
    1 -> MaterialTheme.colorScheme.secondaryContainer
    2 -> MaterialTheme.colorScheme.tertiaryContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
}

private fun formatNumber(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

/** 单门培养方案课程卡片：突出课程名与学分，其余字段以标签形式展示。 */
@Composable
private fun PlanCourseCard(headers: List<String>, row: List<String>) {
    val nameIdx = headers.indexOf("课程名称")
    val creditIdx = headers.indexOf("学分")
    val name = row.getOrNull(nameIdx).orEmpty()
    val credit = row.getOrNull(creditIdx).orEmpty()
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (credit.isNotBlank()) {
                    Text("$credit 学分", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(6.dp))
            for (i in headers.indices) {
                if (i == nameIdx || i == creditIdx) continue
                val v = row.getOrNull(i).orEmpty()
                if (v.isBlank()) continue
                Row {
                    CaptionText("${headers[i]}：")
                    Text(v, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
