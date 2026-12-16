package com.lindajw.app.data

import android.content.Context
import com.lindajw.app.model.CourseItem
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地课程覆盖存储：记录用户对单节课的编辑和自行新增的课程。
 * 仅作用于展示层，与教务课表缓存分开持久化。
 */
object LocalCourseStore {
    private const val PREF = "jw_prefs"
    private const val KEY = "local_courses"

    /** added 表示本地新增；removed 表示隐藏解析出的课程。 */
    data class Edit(val course: CourseItem, val added: Boolean, val removed: Boolean = false)

    fun load(context: Context): Map<String, Edit> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyMap()
        val result = mutableMapOf<String, Edit>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val course = courseFromJson(o.optJSONObject("course") ?: continue)
                val id = o.optString("id").ifBlank { course.id }
                if (id.isNotBlank()) {
                    result[id] = Edit(course, o.optBoolean("added"), o.optBoolean("removed"))
                }
            }
        }
        return result
    }

    fun save(context: Context, edits: Map<String, Edit>) {
        val arr = JSONArray()
        edits.forEach { (id, edit) ->
            arr.put(
                JSONObject()
                    .put("id", id)
                    .put("added", edit.added)
                    .put("removed", edit.removed)
                    .put("course", courseToJson(edit.course))
            )
        }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    /** 按内容生成稳定标识，用于覆盖解析课程。 */
    fun stableId(c: CourseItem): String =
        listOf(c.name, c.day, c.slot, c.sectionStart, c.sectionEnd, c.code)
            .joinToString("|")

    private fun courseToJson(c: CourseItem) = JSONObject()
        .put("id", c.id)
        .put("name", c.name)
        .put("slot", c.slot)
        .put("day", c.day)
        .put("weeksText", c.weeksText)
        .put("weekStart", c.weekStart)
        .put("weekEnd", c.weekEnd)
        .put("sectionStart", c.sectionStart)
        .put("sectionEnd", c.sectionEnd)
        .put("teacher", c.teacher)
        .put("room", c.room)
        .put("code", c.code)
        .put("extra", c.extra)

    private fun courseFromJson(o: JSONObject) = CourseItem(
        id = o.optString("id"),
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
}
