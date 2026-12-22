package com.lindajw.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 用户脚本：来源可为粘贴、本地文件或 URL；匹配规则来自油猴脚本头。 */
data class UserScript(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val code: String,
    val matches: List<String> = emptyList(),
    val includes: List<String> = emptyList(),
    val excludes: List<String> = emptyList(),
    val source: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

/** 用户脚本存储：持久化到独立 SharedPreferences，按油猴规则匹配页面 URL。 */
object UserScriptStore {
    private const val PREF_NAME = "user_scripts"
    private const val KEY_SCRIPTS = "scripts"

    private lateinit var prefs: SharedPreferences

    val scripts = mutableStateOf<List<UserScript>>(emptyList())

    /** 须在 setContent 之前调用。 */
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        scripts.value = parseList(prefs.getString(KEY_SCRIPTS, "[]").orEmpty())
    }

    /** 由脚本文本创建条目，解析油猴头中的名称与匹配规则。 */
    fun create(code: String, source: String): UserScript {
        val meta = parseHeader(code)
        return UserScript(
            name = meta.name?.takeIf { it.isNotBlank() } ?: "未命名脚本",
            code = code,
            matches = meta.matches,
            includes = meta.includes,
            excludes = meta.excludes,
            source = source
        )
    }

    fun add(script: UserScript) {
        scripts.value = listOf(script) + scripts.value
        persist()
    }

    fun remove(id: String) {
        scripts.value = scripts.value.filterNot { it.id == id }
        persist()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        scripts.value = scripts.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        persist()
    }

    /** 注入代码：常用 GM API 兼容层 + 去掉头注释后的脚本体，统一包在 IIFE 内。 */
    fun injectionCode(script: UserScript): String {
        return "(function(){\n$GM_SHIM\n${stripHeader(script.code)}\n})();"
    }

    private fun persist() {
        val array = JSONArray()
        scripts.value.forEach { s ->
            array.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("code", s.code)
                    .put("matches", JSONArray(s.matches))
                    .put("includes", JSONArray(s.includes))
                    .put("excludes", JSONArray(s.excludes))
                    .put("source", s.source)
                    .put("enabled", s.enabled)
                    .put("createdAt", s.createdAt)
            )
        }
        prefs.edit().putString(KEY_SCRIPTS, array.toString()).apply()
    }

    private fun parseList(json: String): List<UserScript> {
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val code = o.optString("code")
            if (code.isBlank()) return@mapNotNull null
            UserScript(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "未命名脚本" },
                code = code,
                matches = o.optJSONArray("matches").toStringList(),
                includes = o.optJSONArray("includes").toStringList(),
                excludes = o.optJSONArray("excludes").toStringList(),
                source = o.optString("source"),
                enabled = o.optBoolean("enabled", true),
                createdAt = o.optLong("createdAt")
            )
        }
    }

    private data class Meta(
        val name: String?,
        val matches: List<String>,
        val includes: List<String>,
        val excludes: List<String>
    )

    private fun parseHeader(code: String): Meta {
        var name: String? = null
        val matches = mutableListOf<String>()
        val includes = mutableListOf<String>()
        val excludes = mutableListOf<String>()
        var inHeader = false
        val lineRegex = Regex("""^//\s*@(\S+)\s+(.*)$""")
        code.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("// ==UserScript==")) {
                inHeader = true
                return@forEach
            }
            if (line.startsWith("// ==/UserScript==")) {
                inHeader = false
                return@forEach
            }
            if (!inHeader) return@forEach
            val m = lineRegex.find(line) ?: return@forEach
            when (m.groupValues[1].lowercase()) {
                "name" -> if (name == null) name = m.groupValues[2].trim()
                "match" -> matches.add(m.groupValues[2].trim())
                "include" -> includes.add(m.groupValues[2].trim())
                "exclude" -> excludes.add(m.groupValues[2].trim())
            }
        }
        return Meta(name, matches, includes, excludes)
    }

    private fun stripHeader(code: String): String =
        code.replace(Regex("""(?s)//\s*==UserScript==.*?//\s*==/UserScript=="""), "")

    /** 页面 URL 是否命中脚本：委托油猴规则匹配器。 */
    fun matches(url: String, script: UserScript): Boolean = UrlPatternMatcher.matches(url, script)

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
    }

    private val GM_SHIM = """
(function(){
  try{
    if(!window.GM_addStyle) window.GM_addStyle=function(css){var s=document.createElement('style');s.textContent=css;(document.head||document.documentElement).appendChild(s);return s;};
    if(!window.GM_log) window.GM_log=function(){console.log.apply(console,arguments);};
    if(!window.GM_setValue) window.GM_setValue=function(k,v){try{localStorage.setItem('gm_'+k,JSON.stringify(v));}catch(e){}};
    if(!window.GM_getValue) window.GM_getValue=function(k,d){try{var v=localStorage.getItem('gm_'+k);return v===null?d:JSON.parse(v);}catch(e){return d;}};
    if(!window.GM_deleteValue) window.GM_deleteValue=function(k){try{localStorage.removeItem('gm_'+k);}catch(e){}};
    if(!window.GM_xmlhttpRequest) window.GM_xmlhttpRequest=function(d){
      var init={method:d.method||'GET',headers:d.headers||{}};
      if(d.data) init.body=d.data;
      fetch(d.url,init).then(function(r){r.text().then(function(t){if(d.onload)d.onload({status:r.status,responseText:t,responseHeaders:r.headers.toString()});});}).catch(function(e){if(d.onerror)d.onerror(e);});
    };
    if(!window.unsafeWindow) window.unsafeWindow=window;
  }catch(e){}
})();
""".trimIndent()
}
