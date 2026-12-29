package com.lindajw.app.ui.tools

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lindajw.app.AppViewModel
import com.lindajw.app.model.ClassroomColumn
import com.lindajw.app.model.ClassroomFilters
import com.lindajw.app.model.ClassroomFormOptions
import com.lindajw.app.model.ClassroomKind
import com.lindajw.app.model.ClassroomMatrix
import com.lindajw.app.model.ClassroomRoom
import com.lindajw.app.model.TermOption
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.FilterChipsRow
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.OptionChip
import com.lindajw.app.ui.common.PanelSurface
import com.lindajw.app.ui.common.QueryStateNotices
import com.lindajw.app.ui.common.SectionTitle
import com.lindajw.app.ui.common.SubPageTopBar
import java.time.LocalDate

private val JC_OPTIONS = listOf(
    "0102" to "0102", "0304" to "0304", "0506" to "0506",
    "0708" to "0708", "0910" to "0910", "1112" to "1112"
)
private val XQ_OPTIONS = listOf("1" to "一", "2" to "二", "3" to "三", "4" to "四", "5" to "五", "6" to "六", "7" to "日")
private val SORT_OPTIONS = listOf(
    TermOption("default", "默认顺序"),
    TermOption("free", "空闲优先"),
    TermOption("seats", "座位优先"),
    TermOption("name", "按名称")
)

// 固定列按内容宽度收紧，给右侧时段列留出可视空间
private val COL_NAME_W = 60.dp
private val COL_TYPE_W = 48.dp
private val COL_SEAT_W = 44.dp
private val COL_SLOT_W = 44.dp
private val LEFT_FIXED_W = COL_NAME_W + COL_TYPE_W + COL_SEAT_W
private val HEADER_DAY_H = 26.dp
private val HEADER_SLOT_H = 40.dp
private val ROW_H = 48.dp

private data class CellDetail(
    val room: ClassroomRoom,
    val columnIndex: Int,
    val column: ClassroomColumn,
    val kinds: List<String>,
    val freeCount: Int
)

@Composable
fun ClassroomUsageScreen(vm: AppViewModel, onClose: () -> Unit) {
    val options = vm.kbFormOptions
    val loading = vm.kbUsageLoading
    val error = vm.kbUsageError

    var draft by remember { mutableStateOf(vm.kbUsageFilters ?: options?.defaults) }
    var filterExpanded by remember { mutableStateOf(false) }
    var onlyAllFree by remember { mutableStateOf(false) }
    var keyword by remember { mutableStateOf("") }
    var sortKey by remember { mutableStateOf("default") }
    var focusColumn by remember { mutableStateOf<Int?>(null) }
    var focusRoom by remember { mutableStateOf<String?>(null) }
    var highlightKind by remember { mutableStateOf<String?>(null) }
    var onlyFocusFree by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var cellDetail by remember { mutableStateOf<CellDetail?>(null) }

    LaunchedEffect(vm.kbUsageMatrix) {
        focusColumn = null
        focusRoom = null
        onlyFocusFree = false
        highlightKind = null
        cellDetail = null
    }

    LaunchedEffect(options) {
        if (draft == null && options != null) draft = vm.kbUsageFilters ?: options.defaults
    }
    LaunchedEffect(vm.kbAreaOptions, vm.kbBuildingOptions, vm.kbRoomOptions) {
        val d = draft ?: return@LaunchedEffect
        var next = d
        if (vm.kbAreaOptions != null && next.jxqbh.isNotBlank() && vm.kbAreaOptions!!.none { it.value == next.jxqbh }) next = next.copy(jxqbh = "")
        if (vm.kbBuildingOptions != null && next.jxlbh.isNotBlank() && vm.kbBuildingOptions!!.none { it.value == next.jxlbh }) next = next.copy(jxlbh = "")
        if (vm.kbRoomOptions != null && next.jsbh.isNotBlank() && vm.kbRoomOptions!!.none { it.value == next.jsbh }) next = next.copy(jsbh = "")
        if (next != d) draft = next
    }

    BackHandler(enabled = true) { onClose() }

    LaunchedEffect(Unit) {
        vm.initClassroomUsage()
    }

    fun validate(d: ClassroomFilters): String? {
        if (d.xnxqh.isBlank()) return "缺少学年学期信息，请重新加载"
        if (d.selectJc.split(',').none { it.isNotBlank() }) return "请至少选择一个节次"
        if (d.jyms == "0") {
            if (d.selectZc.split(',').none { it.isNotBlank() }) return "请至少选择一个周次"
            if (d.selectXq.split(',').none { it.isNotBlank() }) return "请至少选择一个星期"
        } else {
            if (d.startDate.isBlank() || d.endDate.isBlank()) return "请选择起止日期"
            val s = runCatching { LocalDate.parse(d.startDate) }.getOrNull()
            val e = runCatching { LocalDate.parse(d.endDate) }.getOrNull()
            if (s == null || e == null) return "日期格式不正确"
            if (s.isAfter(e)) return "开始日期不能晚于结束日期"
        }
        if (d.rnrs.isNotBlank() && d.rnrs.toIntOrNull() == null) return "有效座位数需填写整数"
        return null
    }

    fun submitQuery(d: ClassroomFilters) {
        val err = validate(d)
        if (err != null) {
            localError = err
            return
        }
        localError = null
        vm.requireLoginThen { vm.queryClassroomUsage(d) }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(
            title = "教室使用情况",
            onBack = onClose,
            onRefresh = {
                val applied = vm.kbUsageFilters ?: options?.defaults
                if (applied != null) submitQuery(applied)
            },
            loading = loading,
            hasData = vm.kbUsageMatrix != null
        )

        if (options == null || draft == null) {
            when {
                error != null -> Column(Modifier.fillMaxWidth()) {
                    ErrorView(error) { vm.requireLoginThen { vm.initClassroomUsage(forceReloadOptions = true) } }
                    if (vm.kbUsageLoginExpired) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { vm.requireLoginAfterSessionLoss { vm.initClassroomUsage(forceReloadOptions = true) } }) {
                                Text("重新登录")
                            }
                        }
                    }
                }
                loading -> LoadingView("正在加载教室查询条件…")
                else -> EmptyView("暂未获取到查询条件")
            }
            return@Column
        }

        val d = draft!!
        val applied = vm.kbUsageFilters ?: options.defaults
        val dirty = d != applied
        val matrix = vm.kbUsageMatrix

        FilterChipsRow {
            val modeOptions = remember {
                listOf(
                    TermOption("0", "按周次借用"),
                    TermOption("1", "按时间借用")
                )
            }
            EffectiveFilterChip("按周次借用", modeOptions, d.jyms, labelPrefix = "借用方式") { v ->
                val today = LocalDate.now().toString()
                val next = d.copy(
                    jyms = v,
                    startDate = if (v == "1" && d.startDate.isBlank()) today else d.startDate,
                    endDate = if (v == "1" && d.endDate.isBlank()) today else d.endDate
                )
                draft = next
                submitQuery(next)
            }
            EffectiveFilterChip("校区", options.campuses, d.xqbh, labelPrefix = "校区") { v ->
                val next = d.copy(xqbh = v, jxqbh = "", jxlbh = "", jsbh = "")
                draft = next
                vm.refreshKbLinkedOptions(next, reloadArea = true, reloadBuilding = true, reloadRoom = true)
                submitQuery(next)
            }
            EffectiveFilterChip("教学楼", vm.kbBuildingOptions ?: listOf(TermOption("", "全部教学楼")), d.jxlbh, labelPrefix = "教学楼") { v ->
                val next = d.copy(jxlbh = v, jsbh = "")
                draft = next
                vm.refreshKbLinkedOptions(next, reloadRoom = true)
                submitQuery(next)
            }
            EffectiveFilterChip("教室类型", options.roomTypes, d.jslx, labelPrefix = "教室类型") { v ->
                val next = d.copy(jslx = v, jsbh = "")
                draft = next
                vm.refreshKbLinkedOptions(next, reloadRoom = true)
                submitQuery(next)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = { filterExpanded = !filterExpanded }) {
                Text(if (filterExpanded) "收起筛选" else "更多筛选")
            }
            TextButton(onClick = {
                val reset = options.defaults
                draft = reset
                filterExpanded = false
                onlyAllFree = false
                keyword = ""
                sortKey = "default"
                focusColumn = null
                focusRoom = null
                onlyFocusFree = false
                highlightKind = null
                submitQuery(reset)
            }) { Text("重置") }
            Spacer(Modifier.weight(1f))
            Button(onClick = { submitQuery(d) }, enabled = !loading) {
                Text(if (loading) "查询中…" else if (dirty) "查询（应用修改）" else "查询")
            }
        }

        if (filterExpanded) {
            FilterDetailPanel(
                draft = d,
                options = options,
                areaOptions = vm.kbAreaOptions ?: listOf(TermOption("", "全部功能区")),
                buildingOptions = vm.kbBuildingOptions ?: listOf(TermOption("", "全部教学楼")),
                roomOptions = vm.kbRoomOptions ?: listOf(TermOption("", "全部教室")),
                defaultWeek = options.defaults.selectZc,
                onChange = { next, area, building, room ->
                    draft = next
                    vm.refreshKbLinkedOptions(next, area, building, room)
                }
            )
        }

        SectionTitle(
            summarize(applied, options),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        if (dirty) {
            Text(
                "筛选条件已修改，点击「查询」更新结果",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        if (localError != null) {
            PanelSurface(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                Text(
                    localError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (matrix != null) {
            QueryStateNotices(
                error = error,
                fromCache = false,
                loading = false,
                cachedHint = "",
                loginExpired = vm.kbUsageLoginExpired,
                onRelogin = { vm.requireLoginAfterSessionLoss { vm.initClassroomUsage(forceReloadOptions = true) } }
            )
        }

        if (matrix == null) {
            when {
                loading -> LoadingView("正在查询教室使用情况…")
                error != null -> ErrorView(error) { submitQuery(d) }
                else -> EmptyView("设置筛选条件后点击查询")
            }
        } else if (matrix.rooms.isEmpty()) {
            EmptyView(matrix.notice ?: "当前筛选条件下暂无教室数据，可调整周次或筛选条件后重新查询")
        } else {
            val kw = keyword.trim()
            val allFreeCount = matrix.rooms.count { r -> r.cells.all { it.isEmpty() } }
            val freeByColumn = matrix.columns.indices.map { j ->
                matrix.rooms.count { r -> r.cells.getOrNull(j).orEmpty().isEmpty() }
            }
            val fc = focusColumn
            val filtered = matrix.rooms.filter { r ->
                (kw.isEmpty() || r.name.contains(kw, true) || r.jsbh.contains(kw, true)) &&
                    (!onlyAllFree || r.cells.all { it.isEmpty() }) &&
                    (fc == null || !onlyFocusFree || r.cells.getOrNull(fc).orEmpty().isEmpty())
            }
            val shownRooms = when (sortKey) {
                "free" -> filtered.sortedByDescending { r -> r.cells.count { it.isEmpty() } }
                "seats" -> filtered.sortedByDescending { r -> r.seats.toIntOrNull() ?: -1 }
                "name" -> filtered.sortedBy { r -> r.name }
                else -> filtered
            }
            val hasLocalFilter = kw.isNotEmpty() || onlyAllFree || onlyFocusFree ||
                sortKey != "default" || focusColumn != null || focusRoom != null || highlightKind != null

            fun clearLocalFilters() {
                onlyAllFree = false
                keyword = ""
                sortKey = "default"
                focusColumn = null
                focusRoom = null
                onlyFocusFree = false
                highlightKind = null
            }

            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocalSearchField(keyword, { keyword = it }, Modifier.weight(1f))
                    OptionChip("排序", SORT_OPTIONS, sortKey, { sortKey = it })
                }
                FilterChipsRow {
                    FilterChip(
                        selected = onlyAllFree,
                        onClick = { onlyAllFree = !onlyAllFree },
                        label = { Text("全时段空闲") }
                    )
                    if (focusColumn != null) {
                        FilterChip(
                            selected = onlyFocusFree,
                            onClick = { onlyFocusFree = !onlyFocusFree },
                            label = { Text("仅看此时段空闲") }
                        )
                    }
                    if (hasLocalFilter) {
                        TextButton(onClick = { clearLocalFilters() }) { Text("清除筛选") }
                    }
                }
                val focusLabel = focusColumn?.let { idx ->
                    matrix.columns.getOrNull(idx)?.let { c ->
                        "${c.dayLabel} ${c.sectionLabel} · 空闲 ${freeByColumn.getOrNull(idx) ?: 0} 间"
                    }
                }
                Text(
                    if (focusLabel != null) "已聚焦 $focusLabel · 再点表头取消"
                    else "共 ${matrix.rooms.size} 间 · 全时段空闲 $allFreeCount 间${if (shownRooms.size != matrix.rooms.size) " · 显示 ${shownRooms.size} 间" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LegendRow(
                    selectedKind = highlightKind,
                    onToggle = { highlightKind = if (highlightKind == it) null else it }
                )
            }

            if (matrix.columns.isEmpty()) {
                EmptyView("当前条件下没有可展示的时段，请调整周次或节次")
            } else if (shownRooms.isEmpty()) {
                EmptyView(if (hasLocalFilter) "没有符合本地筛选的教室" else "当前条件下暂无教室数据")
            } else {
                ClassroomMatrixTable(
                    matrix = matrix,
                    rooms = shownRooms,
                    freeByColumn = freeByColumn,
                    focusColumn = focusColumn,
                    focusRoom = focusRoom,
                    highlightKind = highlightKind,
                    onColumnClick = { idx ->
                        focusColumn = if (focusColumn == idx) {
                            onlyFocusFree = false
                            null
                        } else idx
                    },
                    onRowClick = { room ->
                        focusRoom = if (focusRoom == room.jsbh) null else room.jsbh
                    },
                    onCellClick = { room, col, kinds, idx ->
                        cellDetail = CellDetail(room, idx, col, kinds, freeByColumn.getOrNull(idx) ?: 0)
                    }
                )
            }
        }
    }

    cellDetail?.let { detail ->
        CellDetailSheet(
            detail,
            onDismiss = { cellDetail = null },
            onOnlyFreeAtColumn = {
                focusColumn = detail.columnIndex
                onlyFocusFree = true
                cellDetail = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CellDetailSheet(
    detail: CellDetail,
    onDismiss: () -> Unit,
    onOnlyFreeAtColumn: () -> Unit
) {
    val (room, _, col, kinds, freeCount) = detail
    val timeRange = listOf(col.kssj, col.jssj).filter { it.isNotBlank() }.joinToString("-")
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(room.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            val rows = listOf(
                "教室类型" to room.roomType,
                "座位" to room.seats,
                "星期" to col.dayLabel,
                "节次" to col.sectionLabel,
                "时间" to timeRange
            ).filter { it.second.isNotBlank() }
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        "$k：",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(76.dp)
                    )
                    Text(v, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))
            if (kinds.isEmpty()) {
                Text(
                    "该时段空闲",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            } else {
                val labels = kinds.map(ClassroomKind::legendLabel).distinct()
                Text("占用情况：${labels.joinToString("、")}", style = MaterialTheme.typography.bodyMedium)
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    labels.forEach { label ->
                        val kind = ClassroomKind.PRIORITY.firstOrNull { ClassroomKind.legendLabel(it) == label }
                        val (bg, fg) = if (kind != null) kindColors(kind) else MaterialTheme.colorScheme.outlineVariant to MaterialTheme.colorScheme.onSurface
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 8.dp, vertical = 4.dp)
                        ) { Text(label, color = fg, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "该时段共 $freeCount 间空闲",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOnlyFreeAtColumn, modifier = Modifier.weight(1f)) {
                    Text("仅看此时段空闲")
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    }
}

/** 占用类型对应 MD3 容器色与内容色。 */
@Composable
private fun kindColors(kind: String): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (kind) {
        ClassroomKind.CLASS -> cs.primaryContainer to cs.onPrimaryContainer
        ClassroomKind.EXAM -> cs.errorContainer to cs.onErrorContainer
        ClassroomKind.BORROW -> cs.tertiaryContainer to cs.onTertiaryContainer
        ClassroomKind.GRAD -> cs.secondaryContainer to cs.onSecondaryContainer
        ClassroomKind.LOCK -> cs.surfaceVariant to cs.onSurfaceVariant
        else -> cs.outlineVariant to cs.onSurface
    }
}

@Composable
private fun LegendRow(selectedKind: String?, onToggle: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ClassroomKind.PRIORITY.forEach { kind ->
            val (bg, fg) = kindColors(kind)
            val selected = selectedKind == kind
            val dimmed = selectedKind != null && !selected
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
                    .clickable { onToggle(kind) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .then(if (dimmed) Modifier.alpha(0.45f) else Modifier),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.width(16.dp).height(14.dp).clip(MaterialTheme.shapes.extraSmall).background(bg),
                    contentAlignment = Alignment.Center
                ) { Text(ClassroomKind.shortLabel(kind), color = fg, style = MaterialTheme.typography.labelSmall) }
                Spacer(Modifier.width(3.dp))
                Text(ClassroomKind.legendLabel(kind), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun LocalSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text("搜索教室", style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall,
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = {
                    focusManager.clearFocus()
                    onValueChange("")
                }) {
                    Icon(Icons.Filled.Close, contentDescription = "清空搜索", modifier = Modifier.size(16.dp))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = modifier
    )
}

private fun summarize(d: ClassroomFilters, options: ClassroomFormOptions): String {
    val mode = options.terms.firstOrNull { it.value == d.xnxqh }?.label ?: d.xnxqh
    if (d.jyms == "1") return "$mode · 按时间借用 · ${d.startDate} 至 ${d.endDate}"
    val zcCount = d.selectZc.split(',').count { it.isNotBlank() }
    val xqCount = d.selectXq.split(',').count { it.isNotBlank() }
    val jcCount = d.selectJc.split(',').count { it.isNotBlank() }
    return "$mode · 已选 $zcCount 个周次 / $xqCount 天 / $jcCount 个节次段"
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FilterDetailPanel(
    draft: ClassroomFilters,
    options: ClassroomFormOptions,
    areaOptions: List<TermOption>,
    buildingOptions: List<TermOption>,
    roomOptions: List<TermOption>,
    defaultWeek: String,
    onChange: (ClassroomFilters, Boolean, Boolean, Boolean) -> Unit
) {
    val context = LocalContext.current
    PanelSurface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (draft.jyms == "0") {
                    EffectiveFilterChip("功能区", areaOptions, draft.jxqbh, labelPrefix = "功能区") { v ->
                        onChange(draft.copy(jxqbh = v, jxlbh = "", jsbh = ""), false, true, true)
                    }
                    EffectiveFilterChip("教室", roomOptions, draft.jsbh, labelPrefix = "教室") { v -> onChange(draft.copy(jsbh = v), false, false, false) }
                    EffectiveFilterChip("时间模式", options.kbModes, draft.kbjcmsid, labelPrefix = "时间模式") { v -> onChange(draft.copy(kbjcmsid = v), false, false, false) }
                }
                EffectiveFilterChip("所属单位", options.units, draft.yx, labelPrefix = "所属单位") { v -> onChange(draft.copy(yx = v), false, false, false) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "有效座位数",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                EffectiveFilterChip("比较符", options.operators, draft.bjfh, labelPrefix = "座位比较") { v -> onChange(draft.copy(bjfh = v), false, false, false) }
                OutlinedTextField(
                    value = draft.rnrs,
                    onValueChange = { v -> onChange(draft.copy(rnrs = v.filter { it.isDigit() }), false, false, false) },
                    placeholder = { Text("座位数") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }

            if (draft.jyms == "0") {
                Text("周次（已选 ${draft.selectZc.split(',').count { it.isNotBlank() }} 周）", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        if (defaultWeek.isNotBlank()) onChange(draft.copy(selectZc = defaultWeek), false, false, false)
                    }) { Text("本周") }
                    TextButton(onClick = { onChange(draft.copy(selectZc = (1..26).joinToString(",")), false, false, false) }) { Text("全选") }
                    TextButton(onClick = { onChange(draft.copy(selectZc = ""), false, false, false) }) { Text("清空") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val selected = draft.selectZc.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    for (w in 1..26) {
                        val key = w.toString()
                        FilterChip(
                            selected = key in selected,
                            onClick = {
                                val next = if (key in selected) selected - key else selected + key
                                val sorted = next.mapNotNull { it.toIntOrNull() }.sorted().joinToString(",")
                                onChange(draft.copy(selectZc = sorted), false, false, false)
                            },
                            label = { Text(key) }
                        )
                    }
                }

                Text("星期", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val selected = draft.selectXq.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    XQ_OPTIONS.forEach { (key, label) ->
                        FilterChip(
                            selected = key in selected,
                            onClick = {
                                val next = if (key in selected) selected - key else selected + key
                                val sorted = next.mapNotNull { it.toIntOrNull() }.sorted().joinToString(",")
                                onChange(draft.copy(selectXq = sorted), false, false, false)
                            },
                            label = { Text(label) }
                        )
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { pickDate(context, draft.startDate) { v -> onChange(draft.copy(startDate = v), false, false, false) } },
                        modifier = Modifier.weight(1f)
                    ) { Text(draft.startDate.ifBlank { "开始日期" }) }
                    OutlinedButton(
                        onClick = { pickDate(context, draft.endDate) { v -> onChange(draft.copy(endDate = v), false, false, false) } },
                        modifier = Modifier.weight(1f)
                    ) { Text(draft.endDate.ifBlank { "结束日期" }) }
                }
            }

            Text("节次（值如 0102 表示第 1-2 节）", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val selected = draft.selectJc.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                JC_OPTIONS.forEach { (key, label) ->
                    FilterChip(
                        selected = key in selected,
                        onClick = {
                            val next = if (key in selected) selected - key else selected + key
                            val sorted = JC_OPTIONS.map { it.first }.filter { it in next }.joinToString(",")
                            onChange(draft.copy(selectJc = sorted), false, false, false)
                        },
                        label = { Text(label) }
                    )
                }
            }
        }
    }
}

private fun pickDate(context: android.content.Context, current: String, onPicked: (String) -> Unit) {
    val base = runCatching { LocalDate.parse(current) }.getOrNull() ?: LocalDate.now()
    DatePickerDialog(
        context,
        { _, y, m, day -> onPicked("%04d-%02d-%02d".format(y, m + 1, day)) },
        base.year, base.monthValue - 1, base.dayOfMonth
    ).show()
}

@Composable
private fun ColumnScope.ClassroomMatrixTable(
    matrix: ClassroomMatrix,
    rooms: List<ClassroomRoom>,
    freeByColumn: List<Int>,
    focusColumn: Int?,
    focusRoom: String?,
    highlightKind: String?,
    onColumnClick: (Int) -> Unit,
    onRowClick: (ClassroomRoom) -> Unit,
    onCellClick: (ClassroomRoom, ClassroomColumn, List<String>, Int) -> Unit
) {
    val cols = matrix.columns
    val slotWidth = COL_SLOT_W * cols.size
    val scheme = MaterialTheme.colorScheme
    val headerBg = scheme.surfaceContainerLow
    val lineColor = scheme.outlineVariant.copy(alpha = 0.6f)
    val hScroll = rememberScrollState()
    val listState = rememberLazyListState()
    val cellTextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)

    LaunchedEffect(matrix) {
        hScroll.scrollTo(0)
        listState.scrollToItem(0)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        val rightWidth = (maxWidth - LEFT_FIXED_W).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(headerBg)) {
                Row(
                    Modifier.width(LEFT_FIXED_W).height(HEADER_DAY_H + HEADER_SLOT_H),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(COL_NAME_W).padding(horizontal = 3.dp)) {
                        Text("教室", style = cellTextStyle, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.width(COL_TYPE_W).padding(horizontal = 1.dp)) {
                        Text("类型", style = cellTextStyle, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.width(COL_SEAT_W).padding(horizontal = 1.dp)) {
                        Text("座位", style = cellTextStyle, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(Modifier.width(rightWidth).horizontalScroll(hScroll)) {
                    Column(Modifier.width(slotWidth)) {
                        Row(Modifier.height(HEADER_DAY_H), verticalAlignment = Alignment.CenterVertically) {
                            var idx = 0
                            while (idx < cols.size) {
                                val label = cols[idx].dayLabel
                                var end = idx
                                while (end < cols.size && cols[end].dayLabel == label) end++
                                Box(Modifier.width(COL_SLOT_W * (end - idx)), contentAlignment = Alignment.Center) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                                idx = end
                            }
                        }
                        Row(Modifier.height(HEADER_SLOT_H), verticalAlignment = Alignment.CenterVertically) {
                            cols.forEachIndexed { j, c ->
                                val selected = focusColumn == j
                                Column(
                                    Modifier
                                        .width(COL_SLOT_W)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(4.dp))
                                        .then(if (selected) Modifier.background(scheme.primaryContainer) else Modifier)
                                        .clickable { onColumnClick(j) }
                                        .padding(vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        c.sectionLabel,
                                        style = cellTextStyle,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "空${freeByColumn.getOrNull(j) ?: 0}",
                                        style = cellTextStyle,
                                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = lineColor)

            Row(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.width(LEFT_FIXED_W),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(rooms.size) { i ->
                        val room = rooms[i]
                        val rowBg = when {
                            focusRoom == room.jsbh -> scheme.primaryContainer.copy(alpha = 0.35f)
                            i % 2 == 1 -> scheme.surfaceContainerLowest.copy(alpha = 0.45f)
                            else -> Color.Transparent
                        }
                        Column {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(ROW_H)
                                    .background(rowBg)
                                    .clickable { onRowClick(room) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.width(COL_NAME_W).padding(horizontal = 3.dp)) {
                                    Text(room.name, style = cellTextStyle, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Box(Modifier.width(COL_TYPE_W).padding(horizontal = 1.dp)) {
                                    Text(room.roomType, style = cellTextStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Box(Modifier.width(COL_SEAT_W).padding(horizontal = 1.dp)) {
                                    Text(room.seats, style = cellTextStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            HorizontalDivider(color = lineColor.copy(alpha = 0.5f))
                        }
                    }
                }
                Box(Modifier.width(rightWidth).horizontalScroll(hScroll)) {
                    LazyColumn(
                        modifier = Modifier.width(slotWidth),
                        state = listState,
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(rooms.size) { i ->
                            val room = rooms[i]
                            val rowBg = when {
                                focusRoom == room.jsbh -> scheme.primaryContainer.copy(alpha = 0.35f)
                                i % 2 == 1 -> scheme.surfaceContainerLowest.copy(alpha = 0.45f)
                                else -> Color.Transparent
                            }
                            Column {
                                Row(
                                    Modifier.fillMaxWidth().height(ROW_H).background(rowBg),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    cols.forEachIndexed { j, col ->
                                        val cell = room.cells.getOrNull(j).orEmpty()
                                        val primary = cell.firstOrNull()
                                        val (bg, fg) = if (primary != null) {
                                            kindColors(primary)
                                        } else {
                                            scheme.surfaceContainerLowest to scheme.onSurfaceVariant
                                        }
                                        val focused = focusColumn == j || highlightKind == primary && primary != null
                                        val dimmed = (focusColumn != null && focusColumn != j) ||
                                            (focusRoom != null && focusRoom != room.jsbh) ||
                                            (highlightKind != null && primary != highlightKind)
                                        val cellShape = RoundedCornerShape(4.dp)
                                        Box(
                                            Modifier
                                                .padding(horizontal = 1.dp, vertical = 3.dp)
                                                .width(COL_SLOT_W - 2.dp)
                                                .height(ROW_H - 6.dp)
                                                .clip(cellShape)
                                                .background(bg)
                                                .then(
                                                    if (focused) Modifier.border(1.5.dp, scheme.primary, cellShape)
                                                    else if (primary == null) Modifier.border(1.dp, lineColor.copy(alpha = 0.45f), cellShape)
                                                    else Modifier
                                                )
                                                .clickable { onCellClick(room, col, cell, j) }
                                                .alpha(if (dimmed) 0.3f else 1f),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (primary != null) {
                                                Text(
                                                    if (cell.size > 1) ClassroomKind.shortLabel(primary) + "+" else ClassroomKind.shortLabel(primary),
                                                    color = fg,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = lineColor.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectiveFilterChip(
    fallbackLabel: String,
    options: List<TermOption>?,
    current: String,
    labelPrefix: String? = null,
    onSelect: (String) -> Unit
) {
    if (options.isNullOrEmpty() || options.none { it.value.isNotBlank() }) return
    com.lindajw.app.ui.common.OptionChip(fallbackLabel, options, current, onSelect, labelPrefix)
}
