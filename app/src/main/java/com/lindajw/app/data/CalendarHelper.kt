package com.lindajw.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

/** 用系统日历 API 把考试安排写入日历。 */
object CalendarHelper {

    /** 写入结果及失败原因。 */
    data class Result(val ok: Boolean, val reason: String = "")

    /** 写入单条事件并返回结果。 */
    fun addExamEvent(
        context: Context,
        title: String,
        location: String,
        description: String,
        startMs: Long,
        endMs: Long
    ): Result {
        val calId = writableCalendarId(context)
        if (calId == null) return Result(false, "未找到可写的日历账户")
        return try {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.EVENT_LOCATION, location)
                put(CalendarContract.Events.DESCRIPTION, description)
                put(CalendarContract.Events.DTSTART, startMs)
                put(CalendarContract.Events.DTEND, endMs)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            }
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: return Result(false, "系统拒绝创建日程")
            val eventId = uri.lastPathSegment?.toLongOrNull()
            if (eventId != null) {
                try {
                    val reminder = ContentValues().apply {
                        put(CalendarContract.Reminders.EVENT_ID, eventId)
                        put(CalendarContract.Reminders.MINUTES, 24 * 60)
                        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                    }
                    context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminder)
                } catch (ignored: Exception) {
                }
            }
            Result(true)
        } catch (e: Exception) {
            Result(false, e.message ?: "写入异常")
        }
    }

    /** 兜底：用 ACTION_INSERT 打开系统日历编辑界面并预填字段，由用户确认写入。 */
    fun openInCalendarApp(
        context: Context,
        title: String,
        location: String,
        description: String,
        startMs: Long,
        endMs: Long
    ): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title)
                putExtra(CalendarContract.Events.EVENT_LOCATION, location)
                putExtra(CalendarContract.Events.DESCRIPTION, description)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** 选取可写日历账户：标准权限过滤无果时放宽到全部，再按 owner > contributor > 任意 排序。 */
    private fun writableCalendarId(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        val strict = queryIds(
            context, projection,
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        )
        chooseBest(strict)?.let { return it }
        val all = queryIds(context, projection, null, null)
        return chooseBest(all)
    }

    private fun queryIds(
        context: Context,
        projection: Array<String>,
        selection: String?,
        args: Array<String>?
    ): List<Pair<Long, Int>> {
        val cursor = try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null
            )
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return cursor.use {
            val list = mutableListOf<Pair<Long, Int>>()
            while (it.moveToNext()) {
                try {
                    list.add(it.getLong(0) to it.getInt(1))
                } catch (e: Exception) {
                }
            }
            list
        }
    }

    /** 按 owner > contributor > 任意 的优先级选取。 */
    private fun chooseBest(ids: List<Pair<Long, Int>>): Long? {
        if (ids.isEmpty()) return null
        ids.firstOrNull { it.second == CalendarContract.Calendars.CAL_ACCESS_OWNER }?.let { return it.first }
        ids.firstOrNull { it.second >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR }?.let { return it.first }
        return ids.first().first
    }

    /**
     * 解析考试时间为起止毫秒。支持 "2026-01-05" / "2026/01/05" / "2026年1月5日"，
     * 可带星期、节次或 "08:00-10:00"。无时刻时按节次推断（1-2 节 08:00 起，每节 45 分钟 + 10 分钟间隔，至少 90 分钟）。
     * 无法识别返回 null。
     */
    /** 从考试时间文本提取日期，用于把考试映射到课表的星期与教学周。 */
    fun parseExamDate(text: String): LocalDate? {
        val startMs = parseExamTime(text)?.first ?: return null
        return java.time.Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).toLocalDate()
    }

    /** 从考试节次文本提取起止小节，用于把考试映射到课表的节次行。 */
    fun parseExamSections(text: String): Pair<Int, Int>? = parseSectionRange(text)

    fun parseExamTime(text: String): Pair<Long, Long>? {
        val date = parseDate(text) ?: return null
        val times = parseClockRange(text)
        if (times != null) {
            val (sh, sm, eh, em) = times
            val start = date.atTime(sh, sm).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            var end = date.atTime(eh, em).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (end <= start) end = start + 90 * 60 * 1000L
            return start to end
        }
        val sections = parseSectionRange(text)
        if (sections != null) {
            val (startSec, endSec) = sections
            val (sh, sm) = sectionStart(startSec)
            val start = date.atTime(sh, sm).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val spans = (endSec - startSec + 1).coerceIn(2, 12)
            val end = start + (spans * 45L + (spans / 2) * 10L) * 60 * 1000L
            return start to end
        }
        val start = date.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return start to start + 2 * 60 * 60 * 1000L
    }

    private val DATE_PATTERNS = listOf(
        Regex("(\\d{4})\\s*[-/.]\\s*(\\d{1,2})\\s*[-/.]\\s*(\\d{1,2})"),
        Regex("(\\d{4})\\s*年\\s*(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日?")
    )

    private fun parseDate(text: String): java.time.LocalDate? {
        for (re in DATE_PATTERNS) {
            val m = re.find(text) ?: continue
            val y = m.groupValues[1].toIntOrNull() ?: continue
            val mo = m.groupValues[2].toIntOrNull() ?: continue
            val d = m.groupValues[3].toIntOrNull() ?: continue
            return runCatching { java.time.LocalDate.of(y, mo, d) }.getOrNull()
        }
        return null
    }

    /** 匹配 HH:mm-HH:mm 或 HH:mm~HH:mm。 */
    private fun parseClockRange(text: String): IntArray? {
        val re = Regex("(\\d{1,2})\\s*[:：]\\s*(\\d{2})\\s*[-~—至]\\s*(\\d{1,2})\\s*[:：]\\s*(\\d{2})")
        val m = re.find(text) ?: return null
        val sh = m.groupValues[1].toIntOrNull() ?: return null
        val sm = m.groupValues[2].toIntOrNull() ?: return null
        val eh = m.groupValues[3].toIntOrNull() ?: return null
        val em = m.groupValues[4].toIntOrNull() ?: return null
        if (sh !in 0..23 || eh !in 0..23 || sm !in 0..59 || em !in 0..59) return null
        return intArrayOf(sh, sm, eh, em)
    }

    /** 匹配 "第1-2节" / "1-4节" / "第3节" / 连写 "0506节"、"050607节"。 */
    private fun parseSectionRange(text: String): Pair<Int, Int>? {
        val sequence = Regex("(?<!\\d)((?:0[1-9]|1[0-2]){2,})\\s*节").find(text)
        if (sequence != null) {
            val values = sequence.groupValues[1].chunked(2).mapNotNull { it.toIntOrNull() }
            if (values.size >= 2 && values.all { it in 1..12 }) {
                return values.first() to values.last()
            }
        }
        val m = Regex("第?\\s*(\\d{1,2})\\s*[-~—至]\\s*(\\d{1,2})\\s*节").find(text)
            ?: Regex("第\\s*(\\d{1,2})\\s*节").find(text)
            ?: return null
        val a = m.groupValues[1].toIntOrNull() ?: return null
        val b = m.groupValues.getOrNull(2)?.toIntOrNull() ?: a
        if (a < 1 || b < a) return null
        return a to b
    }

    /** 第 N 节的开始时刻（1-2 节 08:00 起）。 */
    private fun sectionStart(section: Int): Pair<Int, Int> {
        val pair = when (section) {
            1 -> 8 to 0
            3 -> 10 to 0
            5 -> 14 to 0
            7 -> 16 to 0
            9 -> 19 to 0
            11 -> 20 to 40
            else -> {
                when (section) {
                    2 -> 8 to 45
                    4 -> 10 to 45
                    6 -> 14 to 45
                    8 -> 16 to 45
                    10 -> 19 to 45
                    12 -> 21 to 25
                    else -> 8 to 0
                }
            }
        }
        return pair
    }

    /** 把毫秒区间格式化为 "M月d日 HH:mm-HH:mm"。 */
    fun formatRange(startMs: Long, endMs: Long): String {
        val zone = ZoneId.systemDefault()
        val s = java.time.Instant.ofEpochMilli(startMs).atZone(zone)
        val e = java.time.Instant.ofEpochMilli(endMs).atZone(zone)
        fun hhmm(t: java.time.ZonedDateTime) = String.format("%02d:%02d", t.hour, t.minute)
        return s.monthValue.toString() + "月" + s.dayOfMonth + "日 " + hhmm(s) + "-" + hhmm(e)
    }
}
