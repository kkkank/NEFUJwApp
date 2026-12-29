package com.lindajw.app

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.lindajw.app.data.AcademicApi
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.ClassroomUsageApi
import com.lindajw.app.data.CalendarHelper
import com.lindajw.app.data.LocalCourseStore
import com.lindajw.app.data.SameOriginBridge
import com.lindajw.app.data.WebLoader
import com.lindajw.app.model.ClassroomColumn
import com.lindajw.app.model.ClassroomFilters
import com.lindajw.app.model.ClassroomFormOptions
import com.lindajw.app.model.ClassroomMatrix
import com.lindajw.app.model.ClassroomRoom
import com.lindajw.app.model.CourseItem
import com.lindajw.app.model.CourseOfferingData
import com.lindajw.app.model.CourseOfferingFilters
import com.lindajw.app.model.CourseScoreData
import com.lindajw.app.model.CourseScoreFilters
import com.lindajw.app.model.CourseScoreRef
import com.lindajw.app.model.CourseScoreStat
import com.lindajw.app.model.CourseScoreStats
import com.lindajw.app.model.TrainingPlanData
import com.lindajw.app.model.TrainingPlanFilters
import com.lindajw.app.model.ExamData
import com.lindajw.app.model.GradeData
import com.lindajw.app.model.NoticeAttachment
import com.lindajw.app.model.NoticeDetail
import com.lindajw.app.model.NoticeItem
import com.lindajw.app.model.StudentProfile
import com.lindajw.app.model.TermOption
import com.lindajw.app.model.TimetableData
import com.lindajw.app.widget.TodayWidgetProvider
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 各页面进程内首次自动刷新的完成标记。 */
private val autoRefreshDoneKeys = mutableSetOf<String>()

/** 登录态确认结果的可复用时长。 */
private const val LOGIN_CACHE_MS = 10 * 60 * 1000L

/** 表格解析结果：表头与数据行。 */
private data class JsonTable(val headers: List<String>, val rows: List<List<String>>)

/** 分页采集是否完整；旧缓存无该字段时按完整处理。 */
private fun isPageCollectionComplete(json: String): Boolean =
    runCatching { JSONObject(json).optBoolean("complete", true) }.getOrDefault(true)

/** 解析下拉选项数组 [{v,t}]，忽略空值项。 */
private fun optTermOptions(root: JSONObject, key: String): List<TermOption> {
    val arr = root.optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        TermOption(o.optString("v"), o.optString("t"))
    }.filter { it.value.isNotBlank() }
}

/** 解析表头与二维数据行，非数组元素与缺失值按空值处理。 */
private fun optTable(root: JSONObject): JsonTable {
    val headersArr = root.optJSONArray("headers") ?: JSONArray()
    val rowsArr = root.optJSONArray("rows") ?: JSONArray()
    return JsonTable(
        headers = (0 until headersArr.length()).map { headersArr.optString(it) },
        rows = (0 until rowsArr.length()).mapNotNull { r ->
            val arr = rowsArr.optJSONArray(r) ?: return@mapNotNull null
            (0 until arr.length()).map { arr.optString(it) }
        }
    )
}

class AppViewModel(app: Application) : AndroidViewModel(app) {

    init {
        app.getSharedPreferences("jw_prefs", Context.MODE_PRIVATE).edit()
            .remove("grade_cache")
            .remove("grade_ids_cache")
            .remove("course_score_cache")
            .remove("training_plan_cache")
            .apply()
    }

    // ---------- 课表状态 ----------
    var timetable by mutableStateOf<TimetableData?>(null)
        private set
    var ttLoading by mutableStateOf(false)
        private set
    var ttError by mutableStateOf<String?>(null)
        private set
    var ttTerm by mutableStateOf("")
    var ttCampus by mutableStateOf("")
    var currentWeek by mutableStateOf(1)
        private set

    /** 由日期锚点推算的当前教学周。 */
    var realWeek by mutableStateOf(1)
        private set

    /** 当前展示学期的首周周一 epochDay；切换学期时随所选学期更新。 */
    var weekAnchorEpoch by mutableStateOf(0L)
        private set
    /** 主页当前学期的首周周一 epochDay，由服务器周次推算。 */
    private var currentTermAnchorEpoch = 0L
    var timetableExporting by mutableStateOf(false)
        private set
    var sessionExpired by mutableStateOf(false)
        private set

    /** 本地课程编辑：覆盖解析课程、隐藏课程或新增课程。 */
    private var localEdits: Map<String, LocalCourseStore.Edit> = LocalCourseStore.load(app)

    /** 展示层最终课程：解析结果叠加本地编辑与考试安排。 */
    var effectiveCourses by mutableStateOf<List<CourseItem>>(emptyList())
        private set

    /** 登录后待执行的动作，由 AppRoot 取出。 */
    private var pendingLoginAction: (() -> Unit)? = null

    /** 最近一次确认登录有效的时间戳，用于跳过短时间内的重复登录检查。 */
    var loginVerifiedAt by mutableStateOf(0L)
        private set

    // ---------- 考试状态 ----------
    var exam by mutableStateOf<ExamData?>(null)
        private set
    var examLoading by mutableStateOf(false)
        private set
    var examError by mutableStateOf<String?>(null)
        private set
    var examTerm by mutableStateOf("")
    var examCategory by mutableStateOf("")
    /** 数据是否来自本地缓存。 */
    var examFromCache by mutableStateOf(false)
        private set
    /** 登录态是否失效。 */
    var examLoginExpired by mutableStateOf(false)
        private set
    /** 请求序号，用于丢弃过期回调。 */
    private var examLoadSeq = 0

    // ---------- 个人成绩状态（整合在考试页中） ----------
    var grade by mutableStateOf<GradeData?>(null)
        private set
    var gradeLoading by mutableStateOf(false)
        private set
    /** 与 grade.rows 一一对应的成绩详情 id（cj0703id）。 */
    var gradeDetailIds by mutableStateOf<List<String>>(emptyList())
        private set
    /** 成绩详情 HTML，由隐藏 WebView 抓取后排版。 */
    var gradeDetailHtml by mutableStateOf<String?>(null)
        private set
    var gradeDetailLoading by mutableStateOf(false)
        private set
    /** 详情请求序号，丢弃上一弹窗的迟到结果。 */
    private var gradeDetailLoadSeq = 0
    private var gradeDetailActiveId: String? = null
    var gradeError by mutableStateOf<String?>(null)
        private set
    var gradeTerm by mutableStateOf("")
    var gradeKind by mutableStateOf("")
    var gradeLoginExpired by mutableStateOf(false)
        private set

    // ---------- 课程成绩查询（cjcx_frm，独立于个人成绩） ----------
    var courseScore by mutableStateOf<CourseScoreData?>(null)
        private set
    var courseScoreLoading by mutableStateOf(false)
        private set
    var courseScoreError by mutableStateOf<String?>(null)
        private set
    var courseScoreLoginExpired by mutableStateOf(false)
        private set
    var courseScoreFilters by mutableStateOf(CourseScoreFilters())
        private set
    private var courseScoreSeq = 0

    // ---------- 教学执行计划查询（pyfa_query） ----------
    var trainingPlan by mutableStateOf<TrainingPlanData?>(null)
        private set
    var trainingPlanLoading by mutableStateOf(false)
        private set
    var trainingPlanError by mutableStateOf<String?>(null)
        private set
    var trainingPlanLoginExpired by mutableStateOf(false)
        private set
    var trainingPlanFilters by mutableStateOf(TrainingPlanFilters())
        private set
    private var trainingPlanSeq = 0

    // ---------- 开课课程信息查询（kkkcxxQuery，只读） ----------
    var courseOffering by mutableStateOf<CourseOfferingData?>(null)
        private set
    var courseOfferingLoading by mutableStateOf(false)
        private set
    var courseOfferingError by mutableStateOf<String?>(null)
        private set
    var courseOfferingLoginExpired by mutableStateOf(false)
        private set
    var courseOfferingFilters by mutableStateOf(CourseOfferingFilters())
        private set
    private var courseOfferingSeq = 0

    // ---------- 个人信息（仅内存展示，不缓存） ----------
    var studentProfile by mutableStateOf<StudentProfile?>(null)
        private set
    var studentProfileLoading by mutableStateOf(false)
        private set
    var logoutBusy by mutableStateOf(false)
        private set
    private var profileSeq = 0

    // ---------- 课表加载 ----------
    /** 加载课表：先解析主页周次确定日期锚点，再解析课表页课程表格。 */
    fun loadTimetable(term: String? = null, campus: String? = null) {
        ttLoading = true
        ttError = null
        AcademicApi.fetchWeekAnchor(getApplication()) { weekJson ->
            resolveWeekAnchor(weekJson)
            TodayWidgetProvider.refresh(getApplication<Application>())
            currentWeek = realWeek
            AcademicApi.fetchTimetable(getApplication(), term, campus) { json ->
                if (json == null) {
                    ttLoading = false
                    ttError = "加载失败，请检查网络后重试"
                    return@fetchTimetable
                }
                runCatching { parseTimetable(json) }
                    .onSuccess { data ->
                        if (data.isLogin) {
                            ttLoading = false
                            ttError = "登录会话已失效，请重新登录"
                            sessionExpired = true
                            return@fetchTimetable
                        }
                        timetable = data
                        ttTerm = data.selectedTerm
                        ttCampus = data.selectedCampus
                        applyTermAnchor(data.selectedTerm)
                        prefs().edit().putString("tt_cache", json).apply()
                        refreshEffectiveCourses()
                        ttLoading = false
                    }
                    .onFailure {
                        ttLoading = false
                        ttError = "课表解析失败：${it.message}"
                    }
            }
        }
    }

    /** 解析主页周次推算当前学期首周周一；失败时回退本地缓存锚点。 */
    private fun resolveWeekAnchor(weekJson: String?) {
        val todayEpoch = LocalDate.now().toEpochDay()
        // epochDay 0 = 1970-01-01（周四），(epochDay+3)%7 = 距本周一的天数
        val thisMonday = todayEpoch - ((todayEpoch + 3) % 7)
        var week = 0
        runCatching { JSONObject(weekJson ?: "{}") }
            .onSuccess { week = it.optInt("week", 0) }
        if (week in 1..30) {
            currentTermAnchorEpoch = thisMonday - (week - 1) * 7L
            prefs().edit().putString("tt_week_anchor", "${week},${thisMonday}").apply()
        } else {
            val raw = prefs().getString("tt_week_anchor", null)
            if (raw != null) {
                val p = raw.split(",")
                val w = p.getOrNull(0)?.toIntOrNull() ?: 0
                val monday = p.getOrNull(1)?.toLongOrNull() ?: 0L
                if (w in 1..30 && monday > 0) {
                    currentTermAnchorEpoch = monday - (w - 1) * 7L
                }
            }
        }
        weekAnchorEpoch = currentTermAnchorEpoch
        if (currentTermAnchorEpoch > 0) {
            realWeek = ((((todayEpoch - currentTermAnchorEpoch) / 7) + 1).toInt()).coerceIn(1, 30)
        }
    }

    /** 按所选学期设定展示周次的日期锚点。 */
    private fun applyTermAnchor(term: String) {
        weekAnchorEpoch = anchorForTerm(term)
    }

    /**
     * 所选学期首周周一，按惯例固定：第一学期取学年起始年 8 月 31 日、第二学期取次年 3 月 1 日，
     * 再回退到该日期所在周的周一，使第 1 周表格包含开学前的日期并凑满完整七天。
     * 学期文本无法解析时回退主页周次推算的锚点。
     */
    private fun anchorForTerm(term: String): Long {
        val (startYear, semester) = parseTerm(term) ?: return currentTermAnchorEpoch
        val start = if (semester == 1) LocalDate.of(startYear, 8, 31)
        else LocalDate.of(startYear + 1, 3, 1)
        return start.minusDays((start.dayOfWeek.value - 1).toLong()).toEpochDay()
    }

    /** 学期文本解析为 (学年起始年, 1/2 学期)，支持 "2026-2027-2" 与 "2026-2027学年第二学期"；无法解析返回 null。 */
    private fun parseTerm(term: String): Pair<Int, Int>? {
        val t = term.trim()
        if (t.isEmpty()) return null
        val m = Regex("(20\\d{2})\\s*-\\s*20\\d{2}\\s*[-—/]?\\s*([12])(?!\\d)").find(t)
        if (m != null) return m.groupValues[1].toInt() to m.groupValues[2].toInt()
        val cn = Regex("(20\\d{2})\\s*-\\s*20\\d{2}.*?第\\s*([一二])\\s*学期").find(t)
        if (cn != null) return cn.groupValues[1].toInt() to if (cn.groupValues[2] == "一") 1 else 2
        return null
    }

    /** 本地是否有可用课表缓存。 */
    fun hasCachedTimetable(): Boolean {
        val raw = prefs().getString("tt_cache", null) ?: return false
        return runCatching {
            val root = JSONObject(raw)
            !root.optBoolean("isLogin") && (root.optJSONArray("courses")?.length() ?: 0) > 0
        }.getOrDefault(false)
    }

    /** 缓存课表是否属于当前学年；学年优先取主页学期，缺失时回退本机日期。 */
    fun isCachedTimetableCurrentYear(): Boolean {
        val raw = prefs().getString("tt_cache", null) ?: return false
        val cachedTerm = runCatching { JSONObject(raw).optString("selectedTerm") }.getOrDefault("")
        val cachedYear = termStartYear(cachedTerm) ?: return false
        val homeTerm = WebLoader.homeTerm
        val currentStartYear = termStartYear(homeTerm) ?: fallbackCurrentYear()
        return cachedYear == currentStartYear
    }

    /** 取学期文本 "2026-2027-1" 中的学年起始年；无法解析返回 null。 */
    private fun termStartYear(term: String): Int? =
        Regex("(\\d{4})\\s*-\\s*\\d{4}").find(term)?.groupValues?.get(1)?.toIntOrNull()

    /** 本机日期推算当前学年起始年：9 月及以后算当年，否则算上一年。 */
    private fun fallbackCurrentYear(): Int {
        val now = LocalDate.now()
        return if (now.monthValue >= 9) now.year else now.year - 1
    }

    /** 清除会话失效标志。 */
    fun clearSessionExpired() {
        sessionExpired = false
    }

    /** 从本地缓存初始化课表展示。 */
    fun initTimetable() {
        if (timetable != null) return
        resolveWeekAnchor(null)
        currentWeek = realWeek
        // 考试并入开启时载入考试缓存，并在有效登录态下首次进入课表即静默刷新
        if (AppSettings.examsInTimetable.value) {
            initExam()
            if (!sessionExpired && System.currentTimeMillis() - loginVerifiedAt < LOGIN_CACHE_MS) {
                autoRefreshExamScreenOnce()
            }
        }
        val cached = prefs().getString("tt_cache", null)
        if (!cached.isNullOrBlank()) {
            runCatching { parseTimetable(cached) }.onSuccess { data ->
                timetable = data
                ttTerm = data.selectedTerm
                ttCampus = data.selectedCampus
                applyTermAnchor(data.selectedTerm)
                refreshEffectiveCourses()
                return
            }
        }
        loadTimetable()
    }

    private fun parseTimetable(json: String): TimetableData {
        val root = JSONObject(json)
        val coursesArr = root.optJSONArray("courses") ?: JSONArray()
        val courses = (0 until coursesArr.length()).map {
            val o = coursesArr.getJSONObject(it)
            val item = CourseItem(
                name = o.optString("name"),
                slot = o.optInt("slot"),
                day = o.optInt("day"),
                weeksText = o.optString("weeksText"),
                weekStart = o.optInt("weekStart"),
                weekEnd = o.optInt("weekEnd"),
                sectionStart = o.optInt("sectionStart"),
                sectionEnd = o.optInt("sectionEnd"),
                teacher = o.optString("teacher"),
                room = o.optString("room"),
                code = o.optString("code"),
                extra = o.optString("extra")
            )
            item.copy(id = o.optString("id").ifBlank { LocalCourseStore.stableId(item) })
        }
        val slotsArr = root.optJSONArray("slots") ?: JSONArray()
        val sectionsArr = root.optJSONArray("slotSections") ?: JSONArray()
        return TimetableData(
            terms = optTermOptions(root, "terms"),
            selectedTerm = root.optString("selectedTerm"),
            campuses = optTermOptions(root, "campuses"),
            selectedCampus = root.optString("selectedCampus"),
            maxWeek = root.optInt("maxWeek", 25),
            slots = (0 until slotsArr.length()).map { slotsArr.getString(it) },
            slotSections = (0 until sectionsArr.length()).map { sectionsArr.getString(it) },
            courses = courses,
            exportUrl = root.optString("exportUrl"),
            isLogin = root.optBoolean("isLogin")
        )
    }

    /** 重新登录后重置会话标志与数据。 */
    fun resetForRelogin() {
        sessionExpired = false
        markLoginVerified()
        timetable = null
        ttError = null
        examLoadSeq++
        exam = null
        examError = null
        examLoading = false
        examLoginExpired = false
        grade = null
        gradeError = null
        gradeLoginExpired = false
        cancelNoticeDetail()
        noticeSeq++
        noticeLoading = false
        noticeItems = emptyList()
        noticeLoginExpired = false
        noticeError = null
        studentProfile = null
        studentProfileLoading = false
        refreshEffectiveCourses()
        initExam()
    }

    /** 用 DownloadManager 下载课表导出文件，自动携带登录 Cookie。 */
    fun exportTimetable() {
        val raw = timetable?.exportUrl ?: return
        if (raw.isBlank()) return
        // 页面解析出的是相对路径，DownloadManager 需要绝对地址
        val url = if (raw.startsWith("http")) raw else WebLoader.BASE_URL + raw
        timetableExporting = true
        try {
            val app = getApplication<Application>()
            val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val name = "NEFU课表_${ttTerm.ifBlank { "导出" }}.xls"
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(name)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("Cookie", it)
                }
                addRequestHeader("User-Agent", WebLoader.DESKTOP_UA)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            }
            dm.enqueue(req)
        } catch (e: Exception) {
            ttError = "导出失败：${e.message}"
        } finally {
            timetableExporting = false
        }
    }

    // ---------- 周次 ----------
    fun selectWeek(week: Int) {
        currentWeek = week.coerceIn(1, timetable?.maxWeek ?: 25)
    }

    // ---------- 本地课程编辑与展示合并 ----------
    /** 应用本地覆盖、隐藏与新增，生成展示用课程列表。 */
    private fun rebuildEffectiveCourses() {
        val base = timetable?.courses.orEmpty()
        val merged = mutableListOf<CourseItem>()
        base.forEach { course ->
            val edit = localEdits[course.id]
            when {
                edit == null -> merged += course
                edit.removed -> Unit
                else -> merged += edit.course.copy(id = course.id)
            }
        }
        localEdits.values.filter { it.added && !it.removed }.forEach { merged += it.course }
        if (AppSettings.examsInTimetable.value) merged += examsAsCourses()
        effectiveCourses = merged
    }

    /** 考试数据按日期与节次映射到课表；仅叠加当前课表学期，无法解析时间的条目跳过。 */
    private fun examsAsCourses(): List<CourseItem> {
        val data = exam ?: return emptyList()
        // 考试属于考试页所选学期；与当前课表学期不一致时不参与叠加
        if (data.selectedTerm.isNotBlank() && ttTerm.isNotBlank() && data.selectedTerm != ttTerm) {
            return emptyList()
        }
        val headers = data.headers
        fun cell(row: List<String>, name: String): String {
            val idx = headers.indexOfFirst { it.contains(name) }
            return if (idx >= 0) row.getOrNull(idx).orEmpty() else ""
        }
        return data.rows.mapNotNull { row ->
            val name = cell(row, "课程名称")
            val timeText = cell(row, "考试时间")
            val date = CalendarHelper.parseExamDate(timeText) ?: return@mapNotNull null
            val sections = CalendarHelper.parseExamSections(cell(row, "考试节次"))
            val day = date.dayOfWeek.value
            val week = weekOf(date)
            CourseItem(
                id = "exam|${name}|${date}|${sections?.first ?: 0}",
                name = "${name}（考试）",
                slot = sections?.first ?: 0,
                day = day,
                weeksText = timeText,
                weekStart = week,
                weekEnd = week,
                sectionStart = sections?.first ?: 0,
                sectionEnd = sections?.second ?: sections?.first ?: 0,
                teacher = cell(row, "授课教师"),
                room = cell(row, "考场"),
                code = cell(row, "课程编号"),
                extra = "考试安排"
            )
        }
    }

    /** 日期相对学期锚点的教学周；无锚点时返回 0（表示不限周）。 */
    private fun weekOf(date: java.time.LocalDate): Int =
        if (weekAnchorEpoch > 0) {
            ((date.toEpochDay() - weekAnchorEpoch) / 7 + 1).toInt().coerceIn(1, 30)
        } else 0

    /** 新增或编辑课程；editedId 为空表示新增，否则覆盖对应 id 的课程。 */
    fun saveCourse(course: CourseItem, editedId: String?) {
        if (editedId.isNullOrBlank()) {
            val id = "local|${System.currentTimeMillis()}"
            val saved = course.copy(id = id)
            localEdits = localEdits + (id to LocalCourseStore.Edit(saved, added = true))
        } else {
            val added = localEdits[editedId]?.added ?: false
            localEdits = localEdits + (editedId to LocalCourseStore.Edit(course.copy(id = editedId), added))
        }
        persistLocalEdits()
    }

    /** 删除课程：新增项直接移除，解析项标记为隐藏。 */
    fun deleteCourse(course: CourseItem) {
        val id = course.id
        if (localEdits[id]?.added == true) {
            localEdits = localEdits - id
        } else {
            localEdits = localEdits + (id to LocalCourseStore.Edit(course, added = false, removed = true))
        }
        persistLocalEdits()
    }

    /** 清除全部本地课程编辑，恢复教务原始课表。 */
    fun resetLocalCourses() {
        localEdits = emptyMap()
        persistLocalEdits()
    }

    private fun persistLocalEdits() {
        LocalCourseStore.save(getApplication(), localEdits)
        rebuildEffectiveCourses()
        TodayWidgetProvider.refresh(getApplication<Application>())
    }

    /** 课表或考试数据变化后同步展示层。 */
    fun refreshEffectiveCourses() {
        rebuildEffectiveCourses()
        TodayWidgetProvider.refresh(getApplication<Application>())
    }

    /** 切换考试叠加开关。 */
    fun setExamsInTimetable(enabled: Boolean) {
        AppSettings.setExamsInTimetable(enabled)
        if (enabled && exam == null) initExam()
        refreshEffectiveCourses()
    }

    private fun prefs() = getApplication<Application>()
        .getSharedPreferences("jw_prefs", Context.MODE_PRIVATE)

    // ---------- 考试安排 ----------
    /** 从缓存初始化考试数据，返回是否命中。 */
    fun initExam(): Boolean {
        if (exam != null) return true
        val cached = prefs().getString("exam_cache", null) ?: return false
        var ok = false
        runCatching { parseExam(cached) }
            .onSuccess { data ->
                if (!data.isLogin) {
                    exam = data
                    ok = true
                }
            }
        if (ok) {
            examFromCache = true
            refreshEffectiveCourses()
        }
        return ok
    }

    fun isNetworkAvailable(): Boolean {
        val cm = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * 进程内首次进入页面：先载入缓存，有网时校验登录并后台静默刷新。
     * 断网不标记完成，下次进入可重试。
     */
    private fun autoRefreshOnce(key: String, initCache: () -> Unit, loadSilently: () -> Unit) {
        if (key in autoRefreshDoneKeys) return
        initCache()
        if (!isNetworkAvailable()) return
        autoRefreshDoneKeys += key
        requireLoginThen { loadSilently() }
    }

    /** 进程内首次进入考试页：后台静默刷新考试安排。 */
    fun autoRefreshExamScreenOnce() {
        autoRefreshOnce("exam", ::initExam) {
            loadExams(examTerm.ifBlank { null }, examCategory.ifBlank { null }, silent = true)
        }
    }

    /** 标记当前登录态已确认有效，供启动/登录成功后调用。 */
    fun markLoginVerified() {
        loginVerifiedAt = System.currentTimeMillis()
    }

    /** 近期已确认有效且未失效时直接执行动作，否则校验登录态后再执行。 */
    fun requireLoginThen(forceCheck: Boolean = false, action: () -> Unit) {
        if (!forceCheck && !sessionExpired &&
            System.currentTimeMillis() - loginVerifiedAt < LOGIN_CACHE_MS
        ) {
            action()
            return
        }
        AcademicApi.checkLoggedIn(getApplication()) { ok ->
            when (ok) {
                true -> {
                    loginVerifiedAt = System.currentTimeMillis()
                    action()
                }
                false -> {
                    pendingLoginAction = action
                    sessionExpired = true
                }
                // 不确定时照常执行，由数据解析识别登录页
                null -> action()
            }
        }
    }

    /** 页面识别到会话失效后清除登录缓存并强制校验。 */
    fun requireLoginAfterSessionLoss(action: () -> Unit) {
        loginVerifiedAt = 0L
        SameOriginBridge.invalidate()
        requireLoginThen(forceCheck = true, action = action)
    }

    /** 按需读取个人信息，仅驻留内存；页面退出或重新登录即清空。 */
    fun loadStudentProfile() {
        val seq = ++profileSeq
        studentProfileLoading = true
        AcademicApi.fetchStudentProfile(getApplication()) { res ->
            if (seq != profileSeq) return@fetchStudentProfile
            studentProfileLoading = false
            if (res.loginRequired) {
                sessionExpired = true
                studentProfile = null
            } else if (res.data != null) {
                studentProfile = res.data
            }
        }
    }

    /** 清理本地会话：隐藏通道、Cookie 与内存中的个人数据。 */
    private fun clearLocalSession() {
        SameOriginBridge.clearSession()
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        profileSeq++
        studentProfile = null
        studentProfileLoading = false
        noticeItems = emptyList()
        loginVerifiedAt = 0L
    }

    /** 清理本地会话进入登录页；WebVPN 线路先注销认证平台与门户会话，不提交教务注销。 */
    fun relogin(onDone: () -> Unit) {
        if (!WebLoader.webVpnRoute || !isNetworkAvailable()) {
            clearLocalSession()
            onDone()
            return
        }
        AcademicApi.logoutVpnAuth {
            // 注销后缓冲，等待服务端会话撤销与旧连接收尾
            Handler(Looper.getMainLooper()).postDelayed({
                clearLocalSession()
                onDone()
            }, 800)
        }
    }

    /** 提交教务退出，WebVPN 线路继续注销认证平台与门户会话，随后清理本地会话。 */
    fun logout(onDone: () -> Unit) {
        if (logoutBusy) return
        logoutBusy = true
        val finish = {
            clearLocalSession()
            logoutBusy = false
            onDone()
        }
        if (!isNetworkAvailable()) {
            finish()
            return
        }
        AcademicApi.logout(getApplication()) {
            // WebVPN 线路继续注销认证平台与门户会话
            if (WebLoader.webVpnRoute) {
                AcademicApi.logoutVpnAuth { _ -> finish() }
            } else {
                finish()
            }
        }
    }

    /** 清理旧线路会话与内存态；活跃会话标记失效。 */
    fun onRouteChanged() {
        val wasActive = loginVerifiedAt > 0L || sessionExpired
        loginVerifiedAt = 0L
        SameOriginBridge.clearSession()
        WebLoader.homeTerm = ""
        profileSeq++
        studentProfile = null
        studentProfileLoading = false
        noticeItems = emptyList()
        if (wasActive) sessionExpired = true
    }

    /** 取出并清除待执行的登录动作。 */
    fun consumePendingLoginAction(): (() -> Unit)? {
        val action = pendingLoginAction
        pendingLoginAction = null
        return action
    }

    /** 考试数据获取：触发页面自身查询后解析分页表格 DOM；silent 在失败时保留已有数据与错误。 */
    fun loadExams(
        term: String? = null,
        category: String? = null,
        retryOnTimeout: Boolean = true,
        silent: Boolean = false
    ) {
        val seq = ++examLoadSeq
        examLoading = true
        if (!silent) examError = null
        examLoginExpired = false
        AcademicApi.fetchExams(getApplication(), term, category) { json ->
            if (seq != examLoadSeq) return@fetchExams
            if (json == null && retryOnTimeout) {
                loadExams(term, category, retryOnTimeout = false, silent = silent)
                return@fetchExams
            }
            if (json == null) {
                examLoading = false
                if (exam == null) examError = "加载失败，请检查网络后重试"
                return@fetchExams
            }
            runCatching { parseExam(json) }
                .onSuccess { data ->
                    val complete = isPageCollectionComplete(json)
                    when {
                        data.isLogin -> {
                            examLoading = false
                            examLoginExpired = true
                            if (exam == null) examError = "登录会话已失效，请点刷新重新登录"
                        }
                        data.error.isNotBlank() -> {
                            examLoading = false
                            if (!silent || exam == null) examError = "考试数据获取失败：${data.error}"
                        }
                        !complete && data.rows.isEmpty() -> {
                            // 采集提前中止且无行时不判为空安排，先自动重试一次
                            if (retryOnTimeout) {
                                loadExams(term, category, retryOnTimeout = false, silent = silent)
                            } else {
                                examLoading = false
                                if (exam == null) examError = "加载失败，请检查网络后重试"
                            }
                        }
                        data.rows.isEmpty() -> {
                            examLoading = false
                            if (exam == null) {
                                exam = data
                                examFromCache = false
                            }
                        }
                        else -> {
                            examLoading = false
                            if (!complete && exam != null) return@onSuccess
                            exam = data
                            examFromCache = false
                            if (data.selectedTerm.isNotBlank()) examTerm = data.selectedTerm
                            if (complete) prefs().edit().putString("exam_cache", json).apply()
                            examError = null
                            refreshEffectiveCourses()
                        }
                    }
                }
                .onFailure {
                    examLoading = false
                    if (!silent || exam == null) examError = "考试安排解析失败：${it.message}"
                }
        }
    }

    private fun parseExam(json: String): ExamData {
        val root = JSONObject(json)
        val table = optTable(root)
        return ExamData(
            terms = optTermOptions(root, "terms"),
            selectedTerm = root.optString("selectedTerm"),
            categories = optTermOptions(root, "categories"),
            headers = table.headers,
            rows = table.rows,
            error = root.optString("error"),
            diag = root.optString("diag"),
            isLogin = root.optBoolean("isLogin")
        )
    }

    // ---------- 个人成绩（考试页内的第二标签） ----------
    /** 按需查询成绩列表及详情 id，不持久化缓存。 */
    fun loadGrades(term: String? = null, kind: String? = null) {
        gradeLoading = true
        gradeError = null
        gradeLoginExpired = false
        AcademicApi.fetchGrades(getApplication(), term, kind) { json ->
            gradeLoading = false
            if (json == null) {
                if (grade == null) gradeError = "加载失败，请检查网络后重试"
                return@fetchGrades
            }
            runCatching { JSONObject(json) }
                .onSuccess { root ->
                    if (root.optBoolean("isLogin")) {
                        gradeLoginExpired = true
                        if (grade == null) gradeError = "登录会话已失效，请点刷新重新登录"
                        return@onSuccess
                    }
                    val items = root.optJSONArray("items") ?: JSONArray()
                    val terms = root.optJSONArray("terms") ?: JSONArray()
                    val kindsArr = root.optJSONArray("kinds") ?: JSONArray()
                    val selTerm = root.optString("selectedTerm")
                    val selKind = root.optString("selectedKind")
                    if (items.length() == 0) {
                        gradeError = "当前条件下暂无成绩记录"
                        return@onSuccess
                    }

                    val baseKeys = listOf("qxmc", "kch", "kcmc", "xf", "zxs", "khfs", "kcsx")
                    val baseHeaders = listOf("开课学期", "课程号", "课程名称", "学分", "总学时", "考核方式", "课程属性")
                    val ids = mutableListOf<String>()
                    val rows = (0 until items.length()).map { i ->
                        val o = items.optJSONObject(i)
                        ids.add(o?.optString("id").orEmpty())
                        JSONArray(baseKeys.map { k -> o?.optString(k).orEmpty() })
                    }
                    val complete = isPageCollectionComplete(json)
                    val out = JSONObject().apply {
                        put("terms", terms)
                        put("selectedTerm", selTerm)
                        put("kinds", kindsArr)
                        put("selectedKind", selKind)
                        put("headers", JSONArray(baseHeaders))
                        put("rows", JSONArray(rows))
                        put("complete", complete)
                    }
                    runCatching { parseGrade(out.toString()) }
                        .onSuccess { data ->
                            grade = data
                            gradeDetailIds = ids
                            if (data.selectedTerm.isNotBlank()) gradeTerm = data.selectedTerm
                            if (data.selectedKind.isNotBlank()) gradeKind = data.selectedKind
                        }
                    gradeError = null
                }
                .onFailure { gradeError = "成绩解析失败：${it.message}" }
        }
    }

    /** 按需查询课程成绩，不持久化缓存。 */
    fun loadCourseScores() {
        val seq = ++courseScoreSeq
        courseScoreLoading = true
        courseScoreError = null
        courseScoreLoginExpired = false
        if (!isNetworkAvailable()) {
            courseScoreLoading = false
            courseScoreError = "无网络连接，请检查网络后重试"
            return
        }
        fetchCourseScores(courseScoreFilters) { json ->
            if (seq != courseScoreSeq) return@fetchCourseScores
            courseScoreLoading = false
            if (json == null) {
                if (courseScore == null) courseScoreError = "加载失败，请检查网络后重试"
                return@fetchCourseScores
            }
            runCatching { parseCourseScore(json) }
                .onSuccess { data ->
                    if (data.isLogin) {
                        courseScoreLoginExpired = true
                        if (courseScore == null) courseScoreError = "登录会话已失效，请重新登录"
                        return@onSuccess
                    }
                    if (data.error.isNotBlank() && data.rows.isEmpty()) {
                        if (courseScore == null) courseScoreError = data.error
                        return@onSuccess
                    }
                    courseScore = data
                    courseScoreError = null
                }
                .onFailure {
                    if (courseScore == null) courseScoreError = "成绩解析失败：${it.message}"
                }
        }
    }

    /** 按筛选条件重新查询课程成绩；筛选条件本地保存，数据由服务端重新返回。 */
    fun applyCourseScoreFilters(filters: CourseScoreFilters) {
        courseScoreFilters = filters
        val seq = ++courseScoreSeq
        courseScoreLoading = true
        courseScoreError = null
        courseScoreLoginExpired = false
        if (!isNetworkAvailable()) {
            courseScoreLoading = false
            courseScoreError = "无网络连接，筛选未生效"
            return
        }
        fetchCourseScores(filters) { json ->
            if (seq != courseScoreSeq) return@fetchCourseScores
            courseScoreLoading = false
            if (json == null) {
                courseScoreError = "筛选失败，请重试"
                return@fetchCourseScores
            }
            runCatching { parseCourseScore(json) }
                .onSuccess { data ->
                    if (data.isLogin) {
                        courseScoreLoginExpired = true
                        return@onSuccess
                    }
                    courseScore = data
                    courseScoreError = data.error.ifBlank { null }
                }
                .onFailure { courseScoreError = "成绩解析失败：${it.message}" }
        }
    }

    /** 按筛选条件请求课程成绩页，返回分页采集结果。 */
    private fun fetchCourseScores(filters: CourseScoreFilters, onResult: (String?) -> Unit) {
        AcademicApi.fetchCourseScores(getApplication(), filters, onResult = onResult)
    }

    /** 解析 COURSE_SCORE_LIST_JS 的结果 JSON。 */
    private fun parseCourseScore(json: String): CourseScoreData {
        val root = JSONObject(json)
        val table = optTable(root)
        val statsRoot = root.optJSONObject("stats")
        fun stat(key: String) = CourseScoreStat(statsRoot?.optString(key) ?: "")
        val stats = CourseScoreStats(
            pjxfjd = stat("pjxfjd"),
            jqpjf = CourseScoreStat(statsRoot?.optString("jqpjf") ?: "", statsRoot?.optString("jqpjfpm") ?: ""),
            bxjqpjf = CourseScoreStat(statsRoot?.optString("bxjqpjf") ?: "", statsRoot?.optString("bxjqpjfpm") ?: ""),
            sspjf = stat("sspjf")
        )
        val refs = mutableListOf<CourseScoreRef>()
        root.optJSONArray("refs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                refs.add(CourseScoreRef(
                    o.optString("xs0101id"), o.optString("jx0404id"),
                    o.optString("cj0708id"), o.optString("zcj")
                ))
            }
        }
        return CourseScoreData(
            zytypes = optTermOptions(root, "zytypes"), terms = optTermOptions(root, "terms"),
            kcxzs = optTermOptions(root, "kcxzs"), kcsxs = optTermOptions(root, "kcsxs"),
            xsfs = optTermOptions(root, "xsfs"), headers = table.headers, rows = table.rows,
            refs = refs, stats = stats,
            error = root.optString("error"), isLogin = root.optBoolean("isLogin")
        )
    }

    // ---------- 教学执行计划查询 ----------
    /** 按需查询教学执行计划，不持久化缓存。 */
    fun loadTrainingPlan(filters: TrainingPlanFilters = trainingPlanFilters) {
        val seq = ++trainingPlanSeq
        trainingPlanLoading = true
        trainingPlanError = null
        trainingPlanLoginExpired = false
        if (!isNetworkAvailable()) {
            trainingPlanLoading = false
            trainingPlanError = "无网络连接，请检查网络后重试"
            return
        }
        AcademicApi.fetchTrainingPlan(getApplication(), filters) { json ->
            if (seq != trainingPlanSeq) return@fetchTrainingPlan
            trainingPlanLoading = false
            if (json == null) {
                if (trainingPlan == null) trainingPlanError = "加载失败，请检查网络后重试"
                return@fetchTrainingPlan
            }
            runCatching { parseTrainingPlan(json) }
                .onSuccess { data ->
                    when {
                        data.isLogin -> {
                            trainingPlanLoginExpired = true
                            if (trainingPlan == null) trainingPlanError = "登录会话已失效，请重新登录"
                        }
                        data.error.isNotBlank() && data.rows.isEmpty() -> {
                            trainingPlanError = data.error
                        }
                        else -> {
                            trainingPlan = data
                            trainingPlanFilters = filters
                            trainingPlanError = null
                        }
                    }
                }
                .onFailure { if (trainingPlan == null) trainingPlanError = "教学执行计划解析失败：${it.message}" }
        }
    }

    /** 按筛选条件重新查询教学执行计划。 */
    fun applyTrainingPlanFilters(filters: TrainingPlanFilters) {
        loadTrainingPlan(filters = filters)
    }

    private fun parseTrainingPlan(json: String): TrainingPlanData {
        val root = JSONObject(json)
        val table = optTable(root)
        return TrainingPlanData(
            terms = optTermOptions(root, "terms"), headers = table.headers, rows = table.rows,
            totalCredits = root.optDouble("totalCredits", 0.0),
            totalHours = root.optInt("totalHours", 0),
            error = root.optString("error"), isLogin = root.optBoolean("isLogin")
        )
    }

    /** 抓取成绩详情页分项分数并排版为 HTML；带序号以丢弃旧弹窗结果。 */
    fun loadGradeDetailHtml(detailId: String, dark: Boolean = false) {
        val seq = ++gradeDetailLoadSeq
        gradeDetailActiveId = detailId
        gradeDetailLoading = true
        gradeDetailHtml = null
        AcademicApi.fetchGradeDetail(getApplication(), detailId) { json ->
            if (seq != gradeDetailLoadSeq || gradeDetailActiveId != detailId) return@fetchGradeDetail
            gradeDetailLoading = false
            gradeDetailHtml = buildGradeDetailHtml(json, dark)
        }
    }

    /** 作废旧请求。 */
    fun cancelGradeDetailLoad() {
        gradeDetailLoadSeq++
        gradeDetailActiveId = null
        gradeDetailLoading = false
        gradeDetailHtml = null
    }

    /** 将 GRADE_SCORES_JS 的 {items,total,note,ok} 排版为 HTML，dark 控制配色。 */
    private fun buildGradeDetailHtml(json: String?, dark: Boolean): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;")
        val textColor = if (dark) "#E6E6E6" else "#222222"
        val titleBg = if (dark) "#1B3A52" else "#EEF6FF"
        val titleColor = if (dark) "#9CCBFF" else "#1A4971"
        val divider = if (dark) "#3A3A3A" else "#EEEEEE"
        val noteColor = if (dark) "#9E9E9E" else "#888888"
        val errorColor = if (dark) "#FF8A80" else "#C62828"
        val rootBg = if (dark) "#1E1E1E" else "#FFFFFF"
        val sb = StringBuilder(
            "<div style=\"padding:4px 2px;font-family:sans-serif;color:$textColor;background:$rootBg;font-size:15px;\">"
        )
        try {
            val root = JSONObject(json ?: "{}")
            val items = root.optJSONArray("items") ?: JSONArray()
            val total = root.optString("total")
            val note = root.optString("note")
            sb.append("<div style=\"background:$titleBg;color:$titleColor;padding:10px 12px;border-radius:8px;font-weight:bold;margin-bottom:10px;\">成绩明细</div>")
            fun appendRow(text: String) {
                sb.append("<div style=\"padding:11px 12px;border-bottom:1px solid $divider;font-size:15px;\">")
                    .append(esc(text)).append("</div>")
            }
            for (i in 0 until items.length()) {
                val t = items.optString(i)
                if (t.isBlank()) continue
                appendRow(t)
            }
            if (total.isNotBlank()) appendRow(total)
            if (note.isNotBlank()) {
                sb.append("<div style=\"padding:12px;color:$noteColor;font-size:13px;line-height:1.5;\">")
                    .append(esc(note)).append("</div>")
            }
            if (items.length() == 0 && total.isBlank() && note.isBlank()) {
                sb.append("<div style=\"color:$errorColor;padding:20px;\">未读取到成绩数据，请确认已登录并点击过“查看”。</div>")
            }
        } catch (e: Exception) {
            sb.append("<div style=\"color:$errorColor;padding:20px;\">成绩详情加载失败：${esc(e.message ?: "")}</div>")
        }
        sb.append("</div>")
        return sb.toString()
    }


    // ---------- 教室使用情况 ----------
    var kbFormOptions by mutableStateOf<ClassroomFormOptions?>(null)
        private set
    var kbUsageMatrix by mutableStateOf<ClassroomMatrix?>(null)
        private set
    var kbUsageFilters by mutableStateOf<ClassroomFilters?>(null)
        private set
    var kbUsageLoading by mutableStateOf(false)
        private set
    var kbUsageError by mutableStateOf<String?>(null)
        private set
    var kbUsageLoginExpired by mutableStateOf(false)
        private set
    var kbAreaOptions by mutableStateOf<List<TermOption>?>(null)
        private set
    var kbBuildingOptions by mutableStateOf<List<TermOption>?>(null)
        private set
    var kbRoomOptions by mutableStateOf<List<TermOption>?>(null)
        private set

    // ---------- 首页通知公告 ----------
    var noticeItems by mutableStateOf<List<NoticeItem>>(emptyList())
        private set
    var noticeLoading by mutableStateOf(false)
        private set
    var noticeError by mutableStateOf<String?>(null)
        private set
    var noticeLoginExpired by mutableStateOf(false)
        private set
    private var noticeSeq = 0

    var noticeDetail by mutableStateOf<NoticeDetail?>(null)
        private set
    var noticeDetailLoading by mutableStateOf(false)
        private set
    var noticeDetailError by mutableStateOf<String?>(null)
        private set
    var noticeDetailLoginExpired by mutableStateOf(false)
        private set
    private var noticeDetailSeq = 0

    /** 按需读取首页通知列表，不持久化缓存。 */
    fun loadNotices() {
        val seq = ++noticeSeq
        noticeLoading = true
        noticeError = null
        noticeLoginExpired = false
        AcademicApi.fetchNotices(getApplication()) { res ->
            if (seq != noticeSeq) return@fetchNotices
            noticeLoading = false
            when {
                res.loginRequired -> {
                    noticeLoginExpired = true
                    noticeError = res.error ?: "登录会话已失效，请重新登录"
                    sessionExpired = true
                }
                res.data != null -> {
                    noticeItems = res.data
                    noticeError = null
                }
                else -> noticeError = res.error ?: "加载失败，请检查网络后重试"
            }
        }
    }

    /** 按需读取单条公告详情，不持久化缓存。 */
    fun loadNoticeDetail(id: String) {
        val seq = ++noticeDetailSeq
        noticeDetail = null
        noticeDetailLoading = true
        noticeDetailError = null
        noticeDetailLoginExpired = false
        AcademicApi.fetchNoticeDetail(getApplication(), id) { res ->
            if (seq != noticeDetailSeq) return@fetchNoticeDetail
            noticeDetailLoading = false
            when {
                res.loginRequired -> {
                    noticeDetailLoginExpired = true
                    noticeDetailError = res.error ?: "登录会话已失效，请重新登录"
                    sessionExpired = true
                }
                res.data != null -> {
                    noticeDetail = res.data
                    noticeDetailError = null
                }
                else -> noticeDetailError = res.error ?: "公告加载失败，请检查网络后重试"
            }
        }
    }

    /** 离开公告详情时作废旧请求。 */
    fun cancelNoticeDetail() {
        noticeDetailSeq++
        noticeDetail = null
        noticeDetailLoading = false
        noticeDetailError = null
        noticeDetailLoginExpired = false
    }

    /** 用系统下载器获取公告附件，沿用同源登录 Cookie。 */
    fun downloadNoticeAttachment(attachment: NoticeAttachment) {
        val url = attachment.url
        if (!url.startsWith(SameOriginBridge.BASE_URL)) return
        try {
            val app = getApplication<Application>()
            val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val name = attachment.label.ifBlank { "公告附件" }
                .take(80).replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(name)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("Cookie", it)
                }
                addRequestHeader("User-Agent", WebLoader.DESKTOP_UA)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            }
            dm.enqueue(req)
        } catch (_: Exception) {
            // 下载失败由系统通知提示，不打断正文阅读
        }
    }

    private var kbOptionsSeq = 0
    private var kbUsageSeq = 0
    private var kbAreaSeq = 0
    private var kbBuildingSeq = 0
    private var kbRoomSeq = 0

    /** 首次进入教室页加载表单选项，拿到默认值后立即执行一次默认查询；已加载过则复用进程内结果。 */
    fun initClassroomUsage(forceReloadOptions: Boolean = false) {
        val cachedOptions = kbFormOptions
        if (cachedOptions != null && !forceReloadOptions) {
            val cur = kbUsageFilters ?: cachedOptions.defaults
            refreshKbLinkedOptions(
                cur,
                reloadArea = kbAreaOptions == null,
                reloadBuilding = kbBuildingOptions == null,
                reloadRoom = kbRoomOptions == null
            )
            if (kbUsageMatrix == null && !kbUsageLoading) queryClassroomUsage(cur)
            return
        }
        val seq = ++kbOptionsSeq
        kbUsageLoading = true
        kbUsageError = null
        kbUsageLoginExpired = false
        ClassroomUsageApi.fetchFormOptions(getApplication(), forceReload = forceReloadOptions) { res ->
            if (seq != kbOptionsSeq) return@fetchFormOptions
            val opts = res.data
            if (opts == null) {
                kbUsageLoading = false
                kbUsageError = res.error ?: "教室表单加载失败"
                kbUsageLoginExpired = res.loginRequired
                return@fetchFormOptions
            }
            kbFormOptions = opts
            val draft = kbUsageFilters ?: opts.defaults
            kbUsageFilters = draft
            refreshKbLinkedOptions(draft, reloadArea = true, reloadBuilding = true, reloadRoom = true)
            queryClassroomUsage(draft)
        }
    }

    /** 按指定条件查询教室矩阵；失败保留旧矩阵并提示原因。 */
    fun queryClassroomUsage(filter: ClassroomFilters) {
        val seq = ++kbUsageSeq
        kbUsageFilters = filter
        kbUsageLoading = true
        kbUsageError = null
        kbUsageLoginExpired = false
        ClassroomUsageApi.queryMatrix(getApplication(), filter) { res ->
            if (seq != kbUsageSeq) return@queryMatrix
            kbUsageLoading = false
            if (res.data != null) {
                kbUsageMatrix = res.data
            } else {
                kbUsageError = res.error ?: "查询失败"
                kbUsageLoginExpired = res.loginRequired
            }
        }
    }

    /** 按筛选层级刷新下拉联动列表；仅替换对应列表，不改动用户已选值。 */
    fun refreshKbLinkedOptions(
        filter: ClassroomFilters,
        reloadArea: Boolean = false,
        reloadBuilding: Boolean = false,
        reloadRoom: Boolean = false
    ) {
        val ctx = getApplication<Application>()
        if (reloadArea) {
            val seq = ++kbAreaSeq
            ClassroomUsageApi.loadAreaOptions(ctx, filter.xqbh) { res ->
                if (seq == kbAreaSeq) res.data?.let { kbAreaOptions = it }
            }
        }
        if (reloadBuilding) {
            val seq = ++kbBuildingSeq
            ClassroomUsageApi.loadBuildingOptions(ctx, filter.xqbh, filter.jxqbh) { res ->
                if (seq == kbBuildingSeq) res.data?.let { kbBuildingOptions = it }
            }
        }
        if (reloadRoom) {
            val seq = ++kbRoomSeq
            ClassroomUsageApi.loadRoomOptions(ctx, filter.xqbh, filter.jxqbh, filter.jxlbh, filter.jslx) { res ->
                if (seq == kbRoomSeq) res.data?.let { kbRoomOptions = it }
            }
        }
    }

    private fun parseGrade(json: String): GradeData {
        val root = JSONObject(json)
        val table = optTable(root)
        return GradeData(
            terms = optTermOptions(root, "terms"),
            selectedTerm = root.optString("selectedTerm"),
            kinds = optTermOptions(root, "kinds"),
            selectedKind = root.optString("selectedKind"),
            headers = table.headers,
            rows = table.rows,
            error = root.optString("error"),
            isLogin = root.optBoolean("isLogin")
        )
    }

    /** 读取开课课程信息；filters 为空值时不附加对应查询条件。 */
    fun loadCourseOfferings(filters: CourseOfferingFilters = courseOfferingFilters) {
        val seq = ++courseOfferingSeq
        courseOfferingFilters = filters
        courseOfferingLoading = true
        courseOfferingError = null
        courseOfferingLoginExpired = false
        AcademicApi.fetchCourseOfferings(getApplication(), filters) { json ->
            if (seq != courseOfferingSeq) return@fetchCourseOfferings
            courseOfferingLoading = false
            if (json == null) {
                courseOfferingError = "加载失败，请检查网络后重试"
                return@fetchCourseOfferings
            }
            val root = JSONObject(json)
            if (root.optBoolean("isLogin")) {
                courseOfferingLoginExpired = true
                courseOfferingError = "登录会话已失效，请重新登录"
                return@fetchCourseOfferings
            }
            val table = optTable(root)
            val selectedTerm = root.optString("selectedTerm")
            if (courseOfferingFilters.xnxqid.isBlank() && selectedTerm.isNotBlank()) {
                courseOfferingFilters = courseOfferingFilters.copy(xnxqid = selectedTerm)
            }
            courseOffering = CourseOfferingData(
                selectedTerm = selectedTerm,
                terms = optTermOptions(root, "terms"),
                kkyxes = optTermOptions(root, "kkyxes"),
                skyxes = optTermOptions(root, "skyxes"),
                grades = optTermOptions(root, "grades"),
                kcsxs = optTermOptions(root, "kcsxs"),
                kcxzs = optTermOptions(root, "kcxzs"),
                headers = table.headers,
                rows = table.rows,
                total = root.optInt("total", 0),
                error = root.optString("error"),
                isLogin = false
            )
            courseOfferingError = root.optString("error").ifBlank { null }
        }
    }

    /** 按授课院系与年级联动读取专业选项。 */
    fun loadCourseOfferingMajors(
        skyx: String,
        grade: String,
        onResult: (List<TermOption>) -> Unit
    ) {
        AcademicApi.fetchCourseOfferingMajors(getApplication(), skyx, grade) { res ->
            onResult(res.data.orEmpty())
        }
    }
}
