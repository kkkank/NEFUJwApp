package com.lindajw.app.ui.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lindajw.app.AppViewModel
import com.lindajw.app.model.CourseOfferingData
import com.lindajw.app.model.CourseOfferingFilters
import com.lindajw.app.model.TermOption
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.common.CourseEntryCard
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.FilterSearchBar
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip
import com.lindajw.app.ui.common.QueryStateNotices
import com.lindajw.app.ui.common.SectionTitle
import com.lindajw.app.ui.common.SubPageTopBar

/** 开课课程信息查询原生页：只读筛选 + 课程卡片列表，不持久化缓存。 */
@Composable
fun CourseOfferingScreen(vm: AppViewModel, onClose: () -> Unit) {
    val data = vm.courseOffering
    val loading = vm.courseOfferingLoading
    val error = vm.courseOfferingError
    val filters = vm.courseOfferingFilters
    var majors by remember { mutableStateOf<List<TermOption>>(emptyList()) }

    BackHandler(enabled = true) { onClose() }

    LaunchedEffect(Unit) {
        vm.requireLoginThen { vm.loadCourseOfferings() }
    }

    // 授课院系或年级变化时联动刷新可选专业
    LaunchedEffect(filters.skyx, filters.sknj) {
        if (filters.skyx.isBlank() || filters.sknj.isBlank()) {
            majors = emptyList()
            if (filters.skzy.isNotBlank()) {
                vm.loadCourseOfferings(filters.copy(skzy = ""))
            }
        } else {
            vm.loadCourseOfferingMajors(filters.skyx, filters.sknj) { majors = it }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(
            title = "开课课程信息查询",
            onBack = onClose,
            onRefresh = { vm.requireLoginThen { vm.loadCourseOfferings() } },
            loading = loading,
            hasData = data != null
        )
        if (data == null) {
            when {
                loading -> LoadingView("正在加载开课课程…")
                error != null -> ErrorView(error) { vm.requireLoginThen { vm.loadCourseOfferings() } }
                else -> EmptyView("暂无开课课程信息")
            }
        } else {
            CourseOfferingContent(
                vm = vm,
                data = data,
                loading = loading,
                error = error,
                filters = filters,
                majors = majors,
                onFilters = { next ->
                    vm.requireLoginThen { vm.loadCourseOfferings(next) }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseOfferingContent(
    vm: AppViewModel,
    data: CourseOfferingData,
    loading: Boolean,
    error: String?,
    filters: CourseOfferingFilters,
    majors: List<TermOption>,
    onFilters: (CourseOfferingFilters) -> Unit
) {
    var keyword by remember { mutableStateOf(filters.kcmc) }
    Column(Modifier.fillMaxSize()) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OptionChip("学年学期", withAll(data.terms), filters.xnxqid,
                labelPrefix = "学年学期",
                onSelect = { onFilters(filters.copy(xnxqid = it)) }
            )
            OptionChip("开课院系", withAll(data.kkyxes), filters.kkyx,
                labelPrefix = "开课院系",
                onSelect = { onFilters(filters.copy(kkyx = it)) }
            )
            OptionChip("授课院系", withAll(data.skyxes), filters.skyx,
                labelPrefix = "授课院系",
                onSelect = { onFilters(filters.copy(skyx = it, skzy = "")) }
            )
            OptionChip("授课年级", withAll(data.grades), filters.sknj,
                labelPrefix = "授课年级",
                onSelect = { onFilters(filters.copy(sknj = it, skzy = "")) }
            )
            if (filters.skyx.isNotBlank() && filters.sknj.isNotBlank()) {
                OptionChip("授课专业", withAll(majors), filters.skzy,
                    labelPrefix = "授课专业",
                    onSelect = { onFilters(filters.copy(skzy = it)) }
                )
            }
            OptionChip("课程属性", withAll(data.kcsxs), filters.kcsx,
                labelPrefix = "课程属性",
                onSelect = { onFilters(filters.copy(kcsx = it)) }
            )
            OptionChip("课程性质", withAll(data.kcxzs), filters.kcxz,
                labelPrefix = "课程性质",
                onSelect = { onFilters(filters.copy(kcxz = it)) }
            )
        }
        FilterSearchBar(
            keyword = keyword,
            onKeyword = { keyword = it },
            label = "课程名称",
            enabled = !loading,
            onQuery = { onFilters(filters.copy(kcmc = keyword)) }
        )
        SectionTitle("课程列表", modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        CaptionText(
            if (data.rows.size < data.total)
                "共 ${data.total} 门，已加载 ${data.rows.size} 门（建议加筛选缩小范围）"
            else "共 ${data.total} 门课程",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
        QueryStateNotices(
            error = error,
            fromCache = false,
            loading = loading,
            cachedHint = "",
            loginExpired = vm.courseOfferingLoginExpired,
            onRelogin = { vm.requireLoginThen { vm.loadCourseOfferings() } }
        )
        if (data.rows.isEmpty() && !loading) {
            EmptyView("没有符合条件的开课课程")
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(data.rows.size) { i ->
                    CourseEntryCard(
                        headers = data.headers,
                        row = data.rows[i],
                        nameHeader = "课程名称",
                        highlightHeader = "学分",
                        highlightFormat = { "$it 学分" }
                    )
                }
            }
        }
    }
}

/** 在筛选项前补充「全部」以清除该条件。 */
private fun withAll(options: List<TermOption>): List<TermOption> =
    listOf(TermOption("", "全部")) + options
