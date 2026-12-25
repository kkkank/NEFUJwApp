package com.lindajw.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 更新检测结果：版本号与发布页地址。 */
data class UpdateInfo(val version: String, val url: String, val notes: String)

/** GitHub Release 更新检测：后台请求最新版本，回调主线程。 */
object UpdateChecker {
    const val REPO_URL = "https://github.com/kkkank/NEFUJwApp"
    const val SITE_URL = "https://kkkank.github.io/NEFUJwApp/"
    const val RELEASES_URL = "https://github.com/kkkank/NEFUJwApp/releases"
    private const val API = "https://api.github.com/repos/kkkank/NEFUJwApp/releases/latest"
    private val main = Handler(Looper.getMainLooper())

    /** 当前应用版本名。 */
    fun currentVersion(context: Context): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    } catch (_: PackageManager.NameNotFoundException) {
        ""
    }

    /**
     * 检测是否存在更新。有更新时回调 UpdateInfo，否则（含网络失败）回调 null。
     */
    fun check(context: Context, onResult: (UpdateInfo?) -> Unit) {
        val current = currentVersion(context)
        Thread {
            val result = runCatching {
                val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "NEFUJwApp")
                }
                try {
                    if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(text)
                    val tag = json.optString("tag_name").orEmpty()
                    if (!isNewer(tag, current)) return@runCatching null
                    UpdateInfo(
                        version = tag,
                        url = json.optString("html_url").ifBlank { RELEASES_URL },
                        notes = json.optString("body")
                    )
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            main.post { onResult(result) }
        }.start()
    }

    /** 点分版本号逐段比较，仅识别数字段；无法解析时视为无更新。 */
    private fun isNewer(latest: String, current: String): Boolean {
        fun parse(v: String): List<Int> = v.removePrefix("v").split(".").mapNotNull { it.toIntOrNull() }
        val a = parse(latest)
        val b = parse(current)
        if (a.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i) ?: 0
            val y = b.getOrNull(i) ?: 0
            if (x != y) return x > y
        }
        return false
    }
}
