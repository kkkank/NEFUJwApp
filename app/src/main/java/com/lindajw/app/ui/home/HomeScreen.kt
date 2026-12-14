package com.lindajw.app.ui.home

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lindajw.app.AppViewModel
import com.lindajw.app.model.CourseItem
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip
import com.lindajw.app.widget.TodayWidgetProvider
import java.time.LocalDate
import kotlin.math.abs

private val DAY_CHARS = listOf("一", "二", "三", "四", "五", "六", "日")
private val AXIS_WIDTH = 44.dp
private val SECTION_ROW = 72.dp
private val DAY_HEADER_H = 56.dp

// 1~12 节上下课时间。
private val SECTION_TIMES = listOf(
    "08:00" to "08:45", "08:50" to "09:35", "10:05" to "10:50", "10:55" to "11:40",
    "13:40" to "14:25", "14:30" to "15:15", "15:35" to "16:20", "16:25" to "17:10",
    "18:00" to "18:45", "18:50" to "19:35", "19:40" to "20:25", "20:30" to "21:15"
)

/** 课程卡配色：浅色与暗色模式的背景/文字。 */
private data class Pastel(
    val bgLight: androidx.compose.ui.graphics.Color,
    val fgLight: androidx.compose.ui.graphics.Color,
    val bgDark: androidx.compose.ui.graphics.Color,
    val fgDark: androidx.compose.ui.graphics.Color
)

private val PASTELS = listOf(
    Pastel(androidx.compose.ui.graphics.Color(0xFFE6E2FA), androidx.compose.ui.graphics.Color(0xFF5B4BC4), androidx.compose.ui.graphics.Color(0xFF3E3A66), androidx.compose.ui.graphics.Color(0xFFC7C0F2)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFE3F2DF), androidx.compose.ui.graphics.Color(0xFF3D8B37), androidx.compose.ui.graphics.Color(0xFF2F4430), androidx.compose.ui.graphics.Color(0xFFA5D6A7)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFFFF6D6), androidx.compose.ui.graphics.Color(0xFF9A7B00), androidx.compose.ui.graphics.Color(0xFF4A4425), androidx.compose.ui.graphics.Color(0xFFFFF176)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFFBE1E7), androidx.compose.ui.graphics.Color(0xFFC25B6E), androidx.compose.ui.graphics.Color(0xFF54303A), androidx.compose.ui.graphics.Color(0xFFF2A7B8)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFDDF0FB), androidx.compose.ui.graphics.Color(0xFF2E7BA6), androidx.compose.ui.graphics.Color(0xFF274156), androidx.compose.ui.graphics.Color(0xFF7FC4EA)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFEFE7DC), androidx.compose.ui.graphics.Color(0xFF8D7B66), androidx.compose.ui.graphics.Color(0xFF453E36), androidx.compose.ui.graphics.Color(0xFFD7C3A8)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFDFF2EE), androidx.compose.ui.graphics.Color(0xFF2E8B7B), androidx.compose.ui.graphics.Color(0xFF2A4A44), androidx.compose.ui.graphics.Color(0xFF7FD1C0)),
    Pastel(androidx.compose.ui.graphics.Color(0xFFFFEDDB), androidx.compose.ui.graphics.Color(0xFFC07221), androidx.compose.ui.graphics.Color(0xFF4E3A28), androidx.compose.ui.graphics.Color(0xFFFFB74D))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel) {
    val tt = vm.timetable
    val context = LocalContext.current
    var detail by remember { mutableStateOf<CourseItem?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("我的课表") },
            actions = {
                TextButton(onClick = { requestPinWidget(context) }) {
                    Text("创建桌面组件")
                }
                TextButton(
                    onClick = { vm.exportTimetable() },
                    enabled = tt?.exportUrl?.isNotBlank() == true && !vm.timetableExporting
                ) {
                    Text("导出")
                }
                IconButton(onClick = {
                    vm.loadTimetable(
                        vm.ttTerm.ifBlank { null },
                        vm.ttCampus.ifBlank { null }
                    )
                }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新课表")
                }
            }
        )

        // 学期 / 校区切换会重新加载，周次为本地过滤
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OptionChip(
                fallbackLabel = "学期",
                options = tt?.terms,
                current = vm.ttTerm,
                onSelect = { vm.loadTimetable(it, vm.ttCampus.ifBlank { null }) }
            )
            OptionChip(
                fallbackLabel = "校区",
                options = tt?.campuses,
                current = vm.ttCampus,
                onSelect = { vm.loadTimetable(vm.ttTerm.ifBlank { null }, it) }
            )
            WeekChip(vm, tt?.maxWeek ?: 25)
        }

        when {
            vm.ttLoading -> LoadingView("正在加载课表…")
            vm.ttError != null -> ErrorView(vm.ttError ?: "", onRetry = { vm.loadTimetable() })
            tt == null -> EmptyView("暂无课表数据")
            else -> TimetableContent(vm, tt, onCourseClick = { detail = it })
        }
    }

    detail?.let { course ->
        CourseDetailSheet(course, onDismiss = { detail = null })
    }
}

/** 请求添加「临近课程」小组件到桌面。 */
private fun requestPinWidget(context: Context) {
    val appContext = context.applicationContext
    val manager = AppWidgetManager.getInstance(appContext)
    if (!manager.isRequestPinAppWidgetSupported) {
        Toast.makeText(appContext, "当前桌面不支持快捷添加，请长按桌面添加组件", Toast.LENGTH_SHORT).show()
        return
    }
    val requested = runCatching {
        manager.requestPinAppWidget(
            ComponentName(appContext, TodayWidgetProvider::class.java),
            null,
            null
        )
    }.getOrDefault(false)
    Toast.makeText(
        appContext,
        if (requested) "请在桌面确认添加" else "添加已取消，可长按桌面添加组件",
        Toast.LENGTH_SHORT
    ).show()
}

/** 周次选择 Chip，“设为本周”保存基准周。 */
@Composable
private fun WeekChip(vm: AppViewModel, maxWeek: Int) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = false,
            onClick = { open = true },
            label = { Text("第${vm.currentWeek}周") },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (1..maxWeek).forEach { w ->
                DropdownMenuItem(
                    text = { Text("第${w}周") },
                    onClick = {
                        vm.selectWeek(w)
                        open = false
                    }
                )
            }
        }
    }
}

/** 课表主体：今日摘要 + 周视图网格。 */
@Composable
private fun TimetableContent(
    vm: AppViewModel,
    tt: com.lindajw.app.model.TimetableData,
    onCourseClick: (CourseItem) -> Unit
) {
    val week = vm.currentWeek
    val todayIdx = LocalDate.now().dayOfWeek.value // 1=周一 … 7=周日
    val todayDate = LocalDate.now()

    fun inWeek(c: CourseItem) = c.weekStart == 0 || week in c.weekStart..c.weekEnd

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp)
    ) {
        val weekDates = if (vm.weekAnchorEpoch > 0) {
            (1..7).map { d ->
                LocalDate.ofEpochDay(vm.weekAnchorEpoch + ((week - 1) * 7 + d - 1).toLong())
            }
        } else {
            val mondayOfThisWeek = LocalDate.now().minusDays((todayIdx - 1).toLong())
            (1..7).map { d -> mondayOfThisWeek.plusDays(((week - vm.realWeek) * 7 + d - 1).toLong()) }
        }
        // 七列等分屏宽（不横向滚动），左右滑动切换周次
        val dragAccum = remember { mutableFloatStateOf(0f) }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum.floatValue = 0f },
                        onHorizontalDrag = { change, amount ->
                            dragAccum.floatValue += amount
                            change.consume()
                        },
                        onDragEnd = {
                            val threshold = 80.dp.toPx()
                            val w = vm.currentWeek
                            when {
                                dragAccum.floatValue <= -threshold ->
                                    vm.selectWeek((w + 1).coerceAtMost(tt.maxWeek))
                                dragAccum.floatValue >= threshold ->
                                    vm.selectWeek((w - 1).coerceAtLeast(1))
                            }
                        }
                    )
                }
        ) {
            val dayW = (maxWidth - AXIS_WIDTH) / 7
            Column(Modifier.fillMaxWidth()) {

            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.width(AXIS_WIDTH)) {
                    Box(
                        Modifier.height(DAY_HEADER_H).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${weekDates[0].monthValue}月",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                weekDates.forEachIndexed { i, date ->
                    val isToday = date == todayDate
                    val dark = isSystemInDarkTheme()
                    Box(
                        Modifier.width(dayW).height(DAY_HEADER_H),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                DAY_CHARS[i],
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(28.dp).then(
                                    if (isToday) Modifier.background(
                                        if (dark) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                        CircleShape
                                    ) else Modifier
                                )
                            ) {
                                Text(
                                    "${date.dayOfMonth}",
                                    fontSize = 15.sp,
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isToday) {
                                        if (dark) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.surface
                                    } else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.width(AXIS_WIDTH)) {
                    (1..12).forEach { s ->
                        val t = SECTION_TIMES.getOrNull(s - 1)
                        Box(
                            Modifier.height(SECTION_ROW).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "$s",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (t != null) {
                                    Text(t.first, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(t.second, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                (1..7).forEach { day ->
                    Box(Modifier.width(dayW).height(SECTION_ROW * 12)) {
                        Column(Modifier.fillMaxSize()) {
                            (1..12).forEach {
                                Box(
                                    Modifier
                                        .height(SECTION_ROW)
                                        .fillMaxWidth()
                                        .border(0.5.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(0.dp))
                                )
                            }
                        }
                        val dayCourses = tt.courses
                            .filter { it.day == day && inWeek(it) && it.sectionStart in 1..12 }
                            .sortedBy { it.sectionStart }
                        val groups = mutableListOf<MutableList<CourseItem>>()
                        dayCourses.forEach { c ->
                            val g = groups.lastOrNull()
                            if (g != null && g.any { it.sectionEnd >= c.sectionStart }) g.add(c)
                            else groups.add(mutableListOf(c))
                        }
                        groups.forEach { group ->
                            val w = (dayW - 4.dp) / group.size
                            group.forEachIndexed { idx, c ->
                                val span = (c.sectionEnd - c.sectionStart + 1)
                                    .coerceAtMost(13 - c.sectionStart)
                                val cardWidth: androidx.compose.ui.unit.Dp = w - 2.dp
                                val cardHeight: androidx.compose.ui.unit.Dp =
                                    SECTION_ROW * span - 4.dp
                                val offX: androidx.compose.ui.unit.Dp = w * idx + 2.dp
                                val offY: androidx.compose.ui.unit.Dp =
                                    SECTION_ROW * (c.sectionStart - 1) + 2.dp
                                CourseCard(
                                    c,
                                    Modifier
                                        .offset(x = offX, y = offY)
                                        .width(cardWidth)
                                        .height(cardHeight)
                                ) { onCourseClick(c) }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun CourseCard(c: CourseItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = PASTELS[abs(c.name.hashCode()) % PASTELS.size]
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (dark) p.bgDark else p.bgLight,
        modifier = modifier.clickable { onClick() }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (c.room.isBlank()) c.name else "${c.name} @${c.room}",
                color = if (dark) p.fgDark else p.fgLight,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 课程详情底部弹窗。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseDetailSheet(course: CourseItem, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(course.name, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            val sectionText = if (course.sectionStart > 0) "第${course.sectionStart}-${course.sectionEnd}节" else ""
            val rows = listOf(
                "时间" to course.weeksText,
                "节次" to sectionText,
                "教师" to course.teacher,
                "地点" to course.room,
                "课程编号" to course.code,
                "其他" to course.extra
            ).filter { it.second.isNotBlank() }
            rows.forEach { (k, v) ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(
                        "$k：",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(84.dp)
                    )
                    Text(v, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
