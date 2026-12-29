package com.lindajw.app.ui.exam

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.lindajw.app.AppViewModel
import com.lindajw.app.data.CalendarHelper
import com.lindajw.app.data.WebLoader
import com.lindajw.app.ui.common.CacheStatusBanner
import com.lindajw.app.ui.common.CourseFieldRows
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.FilterChipsRow
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.LoginExpiredHint
import com.lindajw.app.ui.common.OptionChip
import com.lindajw.app.ui.common.PanelDivider
import com.lindajw.app.ui.common.PanelSurface
import com.lindajw.app.ui.tools.CourseScoreSection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamScreen(vm: AppViewModel) {
    // 0=考试安排，1=过程成绩，2=课程成绩
    var mode by remember { mutableStateOf(0) }
    val context = LocalContext.current

    // 用主页学期初始化考试筛选条件，并触发考试安排首刷
    LaunchedEffect(Unit) {
        if (vm.ttTerm.isNotBlank()) {
            vm.examTerm = vm.ttTerm
            vm.gradeTerm = vm.ttTerm
        }
        vm.autoRefreshExamScreenOnce()
    }

    var pendingEvent by remember { mutableStateOf<ExamEvent?>(null) }
    val calPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val readOk = grants[Manifest.permission.READ_CALENDAR] == true
        val writeOk = grants[Manifest.permission.WRITE_CALENDAR] == true
        if (readOk && writeOk) {
            pendingEvent?.let { writeExamEvent(context, it) }
        } else {
            Toast.makeText(context, "需要日历读写权限才能写入日程", Toast.LENGTH_SHORT).show()
        }
        pendingEvent = null
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    "考试 / 成绩",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            actions = {
                IconButton(
                    enabled = when (mode) {
                        0 -> !vm.examLoading
                        1 -> !vm.gradeLoading
                        else -> !vm.courseScoreLoading
                    },
                    onClick = {
                        vm.requireLoginThen {
                            when (mode) {
                                0 -> vm.loadExams(vm.examTerm.ifBlank { null }, vm.examCategory.ifBlank { null })
                                1 -> vm.loadGrades(vm.gradeTerm.ifBlank { null }, vm.gradeKind.ifBlank { null })
                                else -> vm.loadCourseScores()
                            }
                        }
                    }
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
            }
        )
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val chipColors = FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            FilterChip(
                selected = mode == 0,
                onClick = { mode = 0 },
                label = { Text("考试安排") },
                colors = chipColors
            )
            FilterChip(
                selected = mode == 1,
                onClick = { mode = 1 },
                label = { Text("过程成绩") },
                colors = chipColors
            )
            FilterChip(
                selected = mode == 2,
                onClick = { mode = 2 },
                label = { Text("课程成绩") },
                colors = chipColors
            )
        }
        when (mode) {
            0 -> ExamSection(vm, onAddCalendar = { ev ->
                val readGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.READ_CALENDAR
                ) == PackageManager.PERMISSION_GRANTED
                val writeGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_CALENDAR
                ) == PackageManager.PERMISSION_GRANTED
                if (readGranted && writeGranted) {
                    writeExamEvent(context, ev)
                } else {
                    pendingEvent = ev
                    calPermissionLauncher.launch(
                        arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                    )
                }
            })
            1 -> GradeSection(vm)
            else -> CourseScoreSection(vm)
        }
    }
}

/** 写入系统日历并提示结果。 */
private fun writeExamEvent(context: Context, ev: ExamEvent) {
    val range = CalendarHelper.parseExamTime(ev.timeText)
    if (range == null) {
        Toast.makeText(context, "无法识别考试时间：${ev.timeText}", Toast.LENGTH_SHORT).show()
        return
    }
    val title = "${ev.course}考试"
    val location = listOf(ev.campus, ev.room).filter { it.isNotBlank() }.joinToString(" ")
    val description = buildString {
        append("课程：").append(ev.course).append('\n')
        if (ev.code.isNotBlank()) append("课程编号：").append(ev.code).append('\n')
        if (ev.teacher.isNotBlank()) append("授课教师：").append(ev.teacher).append('\n')
        if (ev.sections.isNotBlank()) append("考试节次：").append(ev.sections).append('\n')
        if (ev.timeText.isNotBlank()) append("考试时间：").append(ev.timeText).append('\n')
    }.trimEnd()

    val result = CalendarHelper.addExamEvent(
        context, title, location, description, range.first, range.second
    )
    if (result.ok) {
        Toast.makeText(context, "已写入手机日程：${CalendarHelper.formatRange(range.first, range.second)}", Toast.LENGTH_LONG).show()
        return
    }
    val opened = CalendarHelper.openInCalendarApp(
        context, title, location, description, range.first, range.second
    )
    Toast.makeText(
        context,
        if (opened) "请在打开的日历中确认保存（${CalendarHelper.formatRange(range.first, range.second)}）"
        else "写入失败：${result.reason}，且无法打开系统日历",
        Toast.LENGTH_LONG
    ).show()
}

/** 从考试卡片提取的日程信息。 */
data class ExamEvent(
    val course: String,
    val code: String,
    val teacher: String,
    val campus: String,
    val room: String,
    val sections: String,
    val timeText: String
)

@Composable
private fun ExamSection(vm: AppViewModel, onAddCalendar: (ExamEvent) -> Unit) {
    val exam = vm.exam

    LaunchedEffect(Unit) {
        vm.initExam()
    }

    Column(Modifier.fillMaxSize()) {
        FilterChipsRow {
            OptionChip(
                fallbackLabel = "学期",
                options = exam?.terms,
                current = vm.examTerm,
                labelPrefix = "学期",
                onSelect = {
                    vm.examTerm = it
                    vm.requireLoginThen { vm.loadExams(it, vm.examCategory.ifBlank { null }) }
                }
            )
            OptionChip(
                fallbackLabel = "考试类别",
                options = exam?.categories,
                current = vm.examCategory,
                labelPrefix = "考试类别",
                onSelect = {
                    vm.examCategory = it
                    vm.requireLoginThen { vm.loadExams(vm.examTerm.ifBlank { null }, it) }
                }
            )
        }

        CacheStatusBanner(
            fromCache = vm.examFromCache,
            loading = vm.examLoading,
            cachedHint = "当前显示本地缓存，点右上角刷新获取最新考试安排",
            visible = exam != null
        )

        when {
            exam != null -> {
                if (vm.examLoginExpired) {
                    LoginExpiredHint(
                        onClick = { vm.requireLoginThen { vm.loadExams(vm.examTerm.ifBlank { null }, vm.examCategory.ifBlank { null }) } }
                    )
                }
                if (exam.rows.isEmpty()) EmptyView("当前条件下暂无考试安排")
                else DataTableList(exam.headers, exam.rows, onAddCalendar)
            }
            vm.examLoading -> LoadingView("正在加载考试安排…")
            vm.examError != null -> ErrorView(vm.examError ?: "", onRetry = {
                vm.requireLoginThen { vm.loadExams() }
            })
            else -> EmptyView("暂无数据，请点右上角刷新")
        }
    }
}

@Composable
private fun GradeSection(vm: AppViewModel) {
    val grade = vm.grade
    var detailIndex by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        vm.requireLoginThen { vm.loadGrades(vm.gradeTerm.ifBlank { null }, vm.gradeKind.ifBlank { null }) }
    }

    Column(Modifier.fillMaxSize()) {
        FilterChipsRow {
            OptionChip(
                fallbackLabel = "学期",
                options = grade?.terms,
                current = vm.gradeTerm,
                labelPrefix = "学期",
                onSelect = {
                    detailIndex = -1
                    vm.gradeTerm = it
                    vm.requireLoginThen { vm.loadGrades(it, vm.gradeKind.ifBlank { null }) }
                }
            )
            OptionChip(
                fallbackLabel = "考试性质",
                options = grade?.kinds,
                current = vm.gradeKind,
                labelPrefix = "考试性质",
                onSelect = {
                    detailIndex = -1
                    vm.gradeKind = it
                    vm.requireLoginThen { vm.loadGrades(vm.gradeTerm.ifBlank { null }, it) }
                }
            )
        }

        when {
            grade != null -> {
                if (vm.gradeLoginExpired) {
                    LoginExpiredHint(
                        onClick = { vm.requireLoginThen { vm.loadGrades(vm.gradeTerm.ifBlank { null }, vm.gradeKind.ifBlank { null }) } }
                    )
                }
                if (grade.rows.isEmpty()) EmptyView("当前条件下暂无成绩记录")
                else DataTableList(
                    headers = grade.headers,
                    rows = grade.rows,
                    onAddCalendar = null,
                    onViewDetail = { idx -> detailIndex = idx }
                )
            }
            vm.gradeLoading -> LoadingView("正在加载成绩…")
            vm.gradeError != null -> ErrorView(vm.gradeError ?: "", onRetry = {
                vm.requireLoginThen { vm.loadGrades() }
            })
            else -> EmptyView("暂无数据，请点右上角刷新")
        }

        val detailId = vm.gradeDetailIds.getOrNull(detailIndex).orEmpty()
        if (detailIndex >= 0 && detailId.isNotBlank()) {
            val courseName = cell(grade?.headers ?: emptyList(), grade?.rows?.getOrNull(detailIndex) ?: emptyList(), "课程名称")
            GradeDetailDialog(
                vm = vm,
                courseName = courseName,
                detailId = detailId,
                onDismiss = { detailIndex = -1 }
            )
        }
    }
}

/** 考试与成绩共用的表格卡片列表。 */
@Composable
private fun DataTableList(
    headers: List<String>,
    rows: List<List<String>>,
    onAddCalendar: ((ExamEvent) -> Unit)?,
    onViewDetail: ((Int) -> Unit)? = null
) {
    val nameIdx = headers.indexOfFirst { it.contains("课程名称") }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(rows.size) { i ->
            DataCard(headers, rows[i], nameIdx, onAddCalendar, onViewDetail, i)
        }
    }
}

@Composable
private fun DataCard(
    headers: List<String>,
    row: List<String>,
    nameIdx: Int,
    onAddCalendar: ((ExamEvent) -> Unit)?,
    onViewDetail: ((Int) -> Unit)? = null,
    rowIndex: Int = -1
) {
    PanelSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            val name = if (nameIdx >= 0) row.getOrNull(nameIdx) ?: "" else ""
            if (name.isNotBlank()) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            val skip = headers.indices.filter {
                it == nameIdx || headers[it] == "序号" || headers[it] == "操作"
            }.toIntArray()
            CourseFieldRows(headers, row, *skip)
        }
        if (onAddCalendar != null || (onViewDetail != null && rowIndex >= 0)) {
            PanelDivider(startPadding = 14.dp)
            Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                if (onAddCalendar != null) {
                    val ev = ExamEvent(
                        course = cell(headers, row, "课程名称"),
                        code = cell(headers, row, "课程编号"),
                        teacher = cell(headers, row, "授课教师"),
                        campus = cell(headers, row, "考试校区"),
                        room = cell(headers, row, "考场"),
                        sections = cell(headers, row, "考试节次"),
                        timeText = cell(headers, row, "考试时间")
                    )
                    TextButton(onClick = { onAddCalendar(ev) }) {
                        Icon(Icons.Filled.DateRange, contentDescription = null)
                        Text(" 写入手机日程", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                if (onViewDetail != null && rowIndex >= 0) {
                    TextButton(onClick = { onViewDetail(rowIndex) }) {
                        Text("查看成绩")
                    }
                }
            }
        }
    }
}

/** 成绩详情弹窗：隐藏 WebView 抓取详情页节点，用自包含 HTML 排版，可纵向滚动。 */
@Composable
private fun GradeDetailDialog(
    vm: AppViewModel,
    courseName: String,
    detailId: String,
    onDismiss: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    DisposableEffect(Unit) {
        onDispose { vm.cancelGradeDetailLoad() }
    }
    LaunchedEffect(detailId, dark) { vm.loadGradeDetailHtml(detailId, dark) }
    val html = vm.gradeDetailHtml
    val loading = vm.gradeDetailLoading
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 620.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (courseName.isNotBlank()) "$courseName · 成绩详情" else "成绩详情",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            Spacer(Modifier.height(8.dp))
            if (loading && html == null) {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (html != null) {
                val content = html
                key(detailId, content) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = false
                                settings.domStorageEnabled = false
                                settings.userAgentString = WebLoader.DESKTOP_UA
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                webViewClient = object : android.webkit.WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: android.webkit.WebResourceRequest?
                                    ): Boolean = true
                                }
                                loadDataWithBaseURL(null, content, "text/html", "utf-8", null)
                            }
                        },
                        onRelease = { it.destroy() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 520.dp)
                            .background(MaterialTheme.colorScheme.surface)
                    )
                }
            } else {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("成绩详情加载失败", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { vm.loadGradeDetailHtml(detailId, dark) }) {
                            Text("重试")
                        }
                    }
                }
            }
        }
    }
}

/** 按表头名取单元格值（包含匹配）。 */
private fun cell(headers: List<String>, row: List<String>, name: String): String {
    val idx = headers.indexOfFirst { it.contains(name) }
    return if (idx >= 0) row.getOrNull(idx) ?: "" else ""
}
