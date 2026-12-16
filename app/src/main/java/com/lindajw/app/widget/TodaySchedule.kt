package com.lindajw.app.widget

import android.content.Context
import org.json.JSONArray
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException

/** 小组件上的一条课程。 */
data class WidgetCourse(
    val name: String,
    val time: String,
    val whenLabel: String,
    val room: String,
    val detail: String,
    val flag: String,
    val ongoing: Boolean
)

/** 小组件数据集，全部来自本地缓存。 */
data class WidgetSchedule(
    val header: String,
    val courses: List<WidgetCourse>,
    val hiddenCount: Int,
    val emptyReason: String? = null
)

object TodaySchedule {

    private val DAY_CN = listOf("日", "一", "二", "三", "四", "五", "六")

    private val SECTION_TIMES = listOf(
        "08:00" to "08:45", "08:50" to "09:35", "10:05" to "10:50", "10:55" to "11:40",
        "13:40" to "14:25", "14:30" to "15:15", "15:35" to "16:20", "16:25" to "17:10",
        "18:00" to "18:45", "18:50" to "19:35", "19:40" to "20:25", "20:30" to "21:15"
    )

    /** 数据层提供的最大条数，实际展示行数由小组件按可用高度决定。 */
    private const val MAX_ROWS = 6

    /** 向后查找的天数，保证跨周末也能看到下一节课。 */
    private const val LOOKAHEAD_DAYS = 14

    fun load(context: Context): WidgetSchedule {
        val prefs = context.getSharedPreferences("jw_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("tt_cache", null)
        if (raw.isNullOrBlank()) {
            return WidgetSchedule("临近课程", emptyList(), 0, "打开应用同步课表后显示")
        }

        val today = LocalDate.now()
        val firstMonday = resolveFirstMonday(prefs.getString("tt_week_anchor", null))
        val currentWeek = weekOf(today, firstMonday)
        val header = "临近课程" + if (currentWeek > 0) " · 第${currentWeek}周" else ""

        val root = runCatching { org.json.JSONObject(raw) }.getOrNull()
            ?: return WidgetSchedule(header, emptyList(), 0, "课表缓存异常，请重新同步")
        if (root.optBoolean("isLogin")) {
            return WidgetSchedule(header, emptyList(), 0, "登录已失效，请打开应用重新登录")
        }

        val coursesArr: JSONArray = root.optJSONArray("courses") ?: JSONArray()
        val now = LocalDateTime.now()
        val tomorrow = today.plusDays(1)
        val candidates = mutableListOf<Pair<LocalDateTime, WidgetCourse>>()

        for (offset in 0 until LOOKAHEAD_DAYS) {
            val date = today.plusDays(offset.toLong())
            val day = date.dayOfWeek.value // 1=周一 … 7=周日
            val week = weekOf(date, firstMonday)

            for (i in 0 until coursesArr.length()) {
                val o = coursesArr.optJSONObject(i) ?: continue
                if (o.optInt("day") != day) continue

                val ws = o.optInt("weekStart")
                val we = o.optInt("weekEnd")
                val weekMatches = week <= 0 || ws <= 0 || (if (we >= ws) week in ws..we else week == ws)
                if (!weekMatches) continue

                val startSection = o.optInt("sectionStart")
                val endSection = o.optInt("sectionEnd")
                if (startSection !in 1..12 || endSection !in 1..12) continue
                val startTime = SECTION_TIMES.getOrNull(startSection - 1)?.first ?: continue
                val endTime = SECTION_TIMES.getOrNull(endSection - 1)?.second ?: continue
                val startLocal = startTime.toLocalTimeOrNull() ?: continue
                val endLocal = endTime.toLocalTimeOrNull() ?: continue
                if (!endLocal.isAfter(startLocal)) continue

                val start = date.atTime(startLocal)
                val end = date.atTime(endLocal)
                if (!end.isAfter(now)) continue

                val ongoing = !start.isAfter(now) && end.isAfter(now)
                val minutesToStart = Duration.between(now, start).toMinutes()
                val flag = when {
                    ongoing -> "上课中"
                    minutesToStart <= 30L -> "即将"
                    else -> ""
                }

                val dayLabel = when (date) {
                    today -> "今天"
                    tomorrow -> "明天"
                    else -> "周${DAY_CN[day % 7]}"
                }
                val whenLabel = "${date.monthValue}/${date.dayOfMonth} $dayLabel"
                val room = o.optString("room").ifBlank { o.optString("extra") }
                val teacher = o.optString("teacher")
                val weekLabel = if (week > 0) "第${week}周" else ""
                val detail = listOfNotNull(
                    weekLabel.ifBlank { null },
                    "第${startSection}-${endSection}节",
                    teacher.ifBlank { null }
                ).joinToString(" · ")

                candidates += start to WidgetCourse(
                    name = o.optString("name").ifBlank { "未命名课程" },
                    time = "$startTime\n$endTime",
                    whenLabel = whenLabel,
                    room = room,
                    detail = detail,
                    flag = flag,
                    ongoing = ongoing
                )
            }
        }

        if (candidates.isEmpty()) {
            return WidgetSchedule(header, emptyList(), 0, "近期没有课程安排")
        }

        val sorted = candidates.sortedBy { it.first }.map { it.second }.toMutableList()
        var nextMarked = false
        for (index in sorted.indices) {
            val c = sorted[index]
            if (c.ongoing || c.flag.isNotBlank() || nextMarked) continue
            sorted[index] = c.copy(flag = "下一节")
            nextMarked = true
        }

        return WidgetSchedule(
            header = header,
            courses = sorted.take(MAX_ROWS),
            hiddenCount = (sorted.size - MAX_ROWS).coerceAtLeast(0)
        )
    }

    /** 缓存格式 "抓取周次,该周一epochDay"，与 AppViewModel.resolveWeekAnchor() 一致。 */
    private fun resolveFirstMonday(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(",")
        val storedWeek = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val storedMonday = parts.getOrNull(1)?.toLongOrNull() ?: return null
        if (storedWeek !in 1..30 || storedMonday <= 0) return null
        return storedMonday - (storedWeek - 1) * 7L
    }

    /** 计算日期所在教学周；无锚点返回 0（不按周过滤）。 */
    private fun weekOf(date: LocalDate, firstMonday: Long?): Int {
        if (firstMonday == null || firstMonday <= 0) return 0
        return ((date.toEpochDay() - firstMonday) / 7 + 1).toInt().coerceIn(1, 30)
    }

    private fun String.toLocalTimeOrNull(): LocalTime? = try {
        if (length >= 5 && getOrNull(2) == ':') LocalTime.parse(take(5)) else null
    } catch (_: DateTimeParseException) {
        null
    }
}
