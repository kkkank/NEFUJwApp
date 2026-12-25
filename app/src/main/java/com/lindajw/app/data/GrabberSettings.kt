package com.lindajw.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import org.json.JSONObject

/** 抢课引擎扫描的教务课程类别标识。 */
object GrabberCats {
    const val GG = "gg"
    const val BX = "bx"
    const val XX = "xx"
    const val YY = "yy"
    const val KF = "kf"

    val ALL = listOf(GG, BX, XX, YY, KF)
    val NAMES = mapOf(
        GG to "公选课",
        BX to "必修",
        XX to "选修",
        YY to "英语分级",
        KF to "个性化"
    )
}

/** 抢课助手原生面板配置，落盘于独立 SharedPreferences。 */
data class GrabberConfig(
    val targets: String = "",
    val cats: Set<String> = GrabberCats.ALL.toSet(),
    val interval: Int = 2000,
    val lead: Int = 800,
    val stopOnDone: Boolean = true,
    val conflict: Boolean = false,
    val notify: Boolean = false
) {
    fun toJson(): String = JSONObject()
        .put("ta", targets)
        .put("cats", JSONObject().apply { cats.forEach { put(it, true) } })
        .put("interval", interval)
        .put("lead", lead)
        .put("stopOnDone", stopOnDone)
        .put("conflict", conflict)
        .put("notify", notify)
        .toString()
}

/** 抢课助手配置持久化，供原生面板与 WebView 注入脚本共享。 */
object GrabberSettings {
    private const val PREF_NAME = "grabber_settings"
    private const val KEY_TARGETS = "targets"
    private const val KEY_CATS = "cats"
    private const val KEY_INTERVAL = "interval"
    private const val KEY_LEAD = "lead"
    private const val KEY_STOP_ON_DONE = "stop_on_done"
    private const val KEY_CONFLICT = "conflict"
    private const val KEY_NOTIFY = "notify"
    private const val KEY_ENABLED = "enabled"

    private lateinit var prefs: SharedPreferences
    val config = mutableStateOf(GrabberConfig())

    /** 抢课助手功能总开关，默认关闭；开启前须在设置页确认免责声明。 */
    val enabled = mutableStateOf(false)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val savedCats = prefs.getString(KEY_CATS, null)
            ?.split(',')
            ?.filter { it in GrabberCats.ALL }
            ?.toSet()
        config.value = GrabberConfig(
            targets = prefs.getString(KEY_TARGETS, "").orEmpty(),
            cats = if (savedCats.isNullOrEmpty()) GrabberCats.ALL.toSet() else savedCats,
            interval = prefs.getInt(KEY_INTERVAL, 2000),
            lead = prefs.getInt(KEY_LEAD, 800),
            stopOnDone = prefs.getBoolean(KEY_STOP_ON_DONE, true),
            conflict = prefs.getBoolean(KEY_CONFLICT, false),
            notify = prefs.getBoolean(KEY_NOTIFY, false)
        )
        enabled.value = prefs.getBoolean(KEY_ENABLED, false)
    }

    /** 切换功能总开关并落盘。 */
    fun setEnabled(value: Boolean) {
        enabled.value = value
        if (!::prefs.isInitialized) return
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
    }

    fun update(value: GrabberConfig) {
        config.value = value
        if (!::prefs.isInitialized) return
        prefs.edit()
            .putString(KEY_TARGETS, value.targets)
            .putString(KEY_CATS, value.cats.joinToString(","))
            .putInt(KEY_INTERVAL, value.interval)
            .putInt(KEY_LEAD, value.lead)
            .putBoolean(KEY_STOP_ON_DONE, value.stopOnDone)
            .putBoolean(KEY_CONFLICT, value.conflict)
            .putBoolean(KEY_NOTIFY, value.notify)
            .apply()
    }
}
