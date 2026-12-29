package com.lindajw.app.data

import android.content.Context
import com.lindajw.app.model.ClassroomColumn
import com.lindajw.app.model.ClassroomFilters
import com.lindajw.app.model.ClassroomFormOptions
import com.lindajw.app.model.ClassroomKind
import com.lindajw.app.model.ClassroomMatrix
import com.lindajw.app.model.ClassroomRoom
import com.lindajw.app.model.TermOption
import org.json.JSONArray
import org.json.JSONObject

typealias KbApiResult<T> = ApiResult<T>

/** 教室使用情况数据接口：查询与下拉联动均沿用同源请求通道。 */
object ClassroomUsageApi {

    val ENTRY_URL: String get() = SameOriginBridge.CLASSROOM_ENTRY_URL
    private const val QUERY_PATH = "/jsxsd/kbxx/jsjy_query2"
    private const val LINK_PATH = "/jsxsd/kbxx/jsjy_processAjax"
    private const val LINK_NEW_PATH = "/jsxsd/jsjynew/jsjy_processAjax_new"

    private val ICON_KIND_MAP = mapOf(
        "shangke" to ClassroomKind.CLASS,
        "kaoshi" to ClassroomKind.EXAM,
        "jieyong" to ClassroomKind.BORROW,
        "suoding" to ClassroomKind.LOCK,
        "kuamoshi" to ClassroomKind.OTHER,
        "linshitiaoke" to ClassroomKind.OTHER,
        "gudingtiaoke" to ClassroomKind.OTHER
    )

    private val ICON_REGEX = Regex("name\\s*=\\s*[\"']([^\"']+)[\"']")

    /** 入口页原生 select 为服务端直出，无需等待 layui 与矩阵 AJAX 完成即可读取。 */
    private val FORM_OPTIONS_JS = """
(function(){
  function opts(id){
    var s=document.getElementById(id); var out=[];
    if(!s||!s.options) return out;
    for(var i=0;i<s.options.length;i++){
      var v=String(s.options[i].value||'').replace(/^\s+|\s+$/g,'');
      var t=String(s.options[i].textContent||'').replace(/\s+/g,' ').replace(/^\s+|\s+$/g,'');
      out.push({v:v,t:t});
    }
    return out;
  }
  function val(id){var e=document.getElementById(id);return e?String(e.value||''):'';}
  var isLogin=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'))||
              (document.title||'').indexOf('登录')>=0;
  return {
    isLogin:isLogin,
    terms:opts('xnxq'), modes:opts('kbjcmsid'), campuses:opts('xqbh'), roomTypes:opts('jslx'),
    operators:opts('bjfh'), units:opts('yx'),
    xnxqh:val('xnxqh')||val('xnxq'), jyms:val('jyms')||'0', kbjcmsid:val('kbjcmsid'),
    xqbh:val('xqbh'), jxqbh:val('jxqbh'), jxlbh:val('jxlbh'), jsbh:val('jsbh'), jslx:val('jslx'),
    bjfh:val('bjfh')||'=', yx:val('yx'), selectZc:val('selectZc'), selectXq:val('selectXq'), selectJc:val('selectJc')
  };
})()
""".trimIndent()

    /** 读取入口页表单静态选项；失败或会话失效时返回错误说明。 */
    fun fetchFormOptions(context: Context, forceReload: Boolean = false, onResult: (KbApiResult<ClassroomFormOptions>) -> Unit) {
        SameOriginBridge.evalOnPage(context.applicationContext, FORM_OPTIONS_JS, forceReload = forceReload) { json ->
            if (json.isNullOrBlank()) {
                onResult(KbApiResult(error = "教室表单加载超时，请检查网络后重试"))
                return@evalOnPage
            }
            runCatching { parseFormOptions(json) }.onSuccess { opts ->
                if (opts.defaults.xnxqh.isBlank()) {
                    onResult(KbApiResult(error = "未获取到学年学期，请重新登录后重试", loginRequired = true))
                } else {
                    onResult(KbApiResult(data = opts))
                }
            }.onFailure { e ->
                onResult(KbApiResult(error = "教室表单解析失败：${e.message ?: "格式异常"}", loginRequired = true))
            }
        }
    }

    private fun parseFormOptions(json: String): ClassroomFormOptions {
        val root = JSONObject(json)
        if (root.optBoolean("isLogin")) throw IllegalArgumentException("登录会话已失效")
        val terms = readSelectOptions(root.optJSONArray("terms"), allowBlank = false)
        val modes = readSelectOptions(root.optJSONArray("modes"), allowBlank = false)
        if (terms.isEmpty() || modes.isEmpty()) throw IllegalArgumentException("表单选项为空")
        val xnxqh = root.optString("xnxqh").ifBlank { terms.first().value }
        val defaults = ClassroomFilters(
            xnxqh = xnxqh,
            jyms = root.optString("jyms").ifBlank { "0" },
            kbjcmsid = root.optString("kbjcmsid").ifBlank { modes.first().value },
            xqbh = root.optString("xqbh"),
            jxqbh = root.optString("jxqbh"),
            jxlbh = root.optString("jxlbh"),
            jsbh = root.optString("jsbh"),
            jslx = root.optString("jslx"),
            bjfh = root.optString("bjfh").ifBlank { "=" },
            selectZc = root.optString("selectZc").ifBlank { "1" },
            selectXq = root.optString("selectXq").ifBlank { "1,2,3,4,5,6,7" },
            selectJc = root.optString("selectJc").ifBlank { "0102,0304,0506,0708,0910,1112" }
        )
        return ClassroomFormOptions(
            terms = terms,
            kbModes = modes,
            campuses = readSelectOptions(root.optJSONArray("campuses"), allowBlank = true, blankLabel = "全部校区"),
            roomTypes = readSelectOptions(root.optJSONArray("roomTypes"), allowBlank = true, blankLabel = "全部类型"),
            operators = readSelectOptions(root.optJSONArray("operators"), allowBlank = false),
            units = readSelectOptions(root.optJSONArray("units"), allowBlank = true, blankLabel = "全部单位"),
            defaults = defaults
        )
    }

    private fun readSelectOptions(arr: JSONArray?, allowBlank: Boolean, blankLabel: String = "全部"): List<TermOption> {
        if (arr == null) return emptyList()
        val out = mutableListOf<TermOption>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val v = obj.str("v")
            val t = obj.str("t")
            if (v.isBlank()) {
                if (allowBlank) out.add(TermOption("", blankLabel))
            } else {
                out.add(TermOption(v, t.ifBlank { v }))
            }
        }
        return out
    }

    /** 校区/功能区联动功能区列表：GET jsjy_processAjax requestType=jxq。 */
    fun loadAreaOptions(context: Context, xqbh: String, onResult: (KbApiResult<List<TermOption>>) -> Unit) {
        loadLinked(context, mapOf("xqid" to xqbh, "requestType" to "jxq"), onResult = onResult)
    }

    /** 校区/功能区联动教学楼列表；有功能区时按功能区过滤，否则按校区拉取。 */
    fun loadBuildingOptions(context: Context, xqbh: String, jxqbh: String, onResult: (KbApiResult<List<TermOption>>) -> Unit) {
        val params = if (jxqbh.isNotBlank()) {
            mapOf("gnqid" to jxqbh, "xqid" to xqbh, "requestType" to "gnq")
        } else {
            mapOf("xqid" to xqbh, "requestType" to "jxl")
        }
        loadLinked(context, params, onResult = onResult)
    }

    /** 按校区/功能区/教学楼/教室类型联动教室列表；新接口无结果时回退通用接口。 */
    fun loadRoomOptions(context: Context, xqbh: String, jxqbh: String, jxlbh: String, jslx: String, onResult: (KbApiResult<List<TermOption>>) -> Unit) {
        val newParams = mapOf("xqid" to xqbh, "gnqid" to jxqbh, "jxlid" to jxlbh, "jslx" to jslx, "requestType" to "newjs")
        loadLinked(context, newParams, LINK_NEW_PATH) { first ->
            if (!first.data.isNullOrEmpty() || first.loginRequired) {
                onResult(first)
            } else {
                loadLinked(context, mapOf("xqid" to xqbh, "gnqid" to jxqbh, "jxlid" to jxlbh, "requestType" to "newjs"), LINK_PATH, onResult)
            }
        }
    }

    private fun loadLinked(context: Context, params: Map<String, String>, path: String = LINK_PATH, onResult: (KbApiResult<List<TermOption>>) -> Unit) {
        SameOriginBridge.fetchText(context.applicationContext, "GET", path, query = params) { code, res ->
            when {
                res == null -> onResult(KbApiResult(error = "下拉选项加载失败"))
                code !in 200..299 -> onResult(KbApiResult(error = "下拉选项加载失败（HTTP $code）"))
                else -> onResult(parseLinkedJson(res))
            }
        }
    }

    /** 查询教室占用矩阵。 */
    fun queryMatrix(
        context: Context,
        filter: ClassroomFilters,
        onResult: (KbApiResult<ClassroomMatrix>) -> Unit
    ) {
        val app = context.applicationContext
        val form = LinkedHashMap<String, String>().apply {
            put("xnxqh", filter.xnxqh)
            put("xqbh", filter.xqbh)
            put("jxqbh", filter.jxqbh)
            put("jxlbh", filter.jxlbh)
            put("jsbh", filter.jsbh)
            put("jslx", filter.jslx)
            put("bjfh", filter.bjfh)
            put("rnrs", filter.rnrs)
            put("yx", filter.yx)
            put("kbjcmsid", filter.kbjcmsid)
            put("selectZc", if (filter.jyms == "1") "" else filter.selectZc)
            put("startdate", if (filter.jyms == "1") filter.startDate else "")
            put("enddate", if (filter.jyms == "1") filter.endDate else "")
            put("selectXq", if (filter.jyms == "1") "" else filter.selectXq)
            put("selectJc", filter.selectJc)
            put("syjs0601id", "")
            put("typewhere", "jszq")
            put("qsxq", "1")
            put("jyms", filter.jyms)
        }
        SameOriginBridge.fetchText(app, "POST", QUERY_PATH, form = form) { code, res ->
            if (res == null || code !in 200..299) {
                onResult(KbApiResult(error = if (res == null) "查询失败，请检查网络后重试" else "查询失败（HTTP $code）"))
                return@fetchText
            }
            onResult(parseMatrixResult(res, filter))
        }
    }

    private fun parseLinkedJson(text: String): KbApiResult<List<TermOption>> {
        val t = text.trim()
        if (t.startsWith("<")) {
            if (SameOriginBridge.isLoginPageHtml(t)) {
                return KbApiResult(error = "登录会话已失效，请重新登录", loginRequired = true)
            }
            return KbApiResult(error = SameOriginBridge.extractHtmlHint(t) ?: "接口返回异常，请重试")
        }
        val arr = runCatching { JSONArray(t) }.getOrElse {
            return KbApiResult(error = "下拉选项解析失败")
        }
        val list = mutableListOf(TermOption("", "全部"))
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dm = o.str("dm")
            val name = o.str("dmmc")
            if (dm.isNotBlank() && name.isNotBlank()) list.add(TermOption(dm, name))
        }
        return KbApiResult(data = list)
    }

    private fun parseMatrixResult(text: String, filter: ClassroomFilters): KbApiResult<ClassroomMatrix> {
        val t = text.trim()
        if (t.startsWith("<")) {
            if (SameOriginBridge.isLoginPageHtml(t)) {
                return KbApiResult(error = "登录会话已失效，请重新登录", loginRequired = true)
            }
            return KbApiResult(error = SameOriginBridge.extractHtmlHint(t) ?: "接口返回异常，请重试")
        }
        if (t.startsWith("{")) {
            val msg = runCatching { JSONObject(t).optString("msg") }.getOrDefault("").trim()
            // 服务端以 {msg:...} 表示无匹配数据等业务提示，按空结果展示而非查询失败
            if (msg.isNotBlank() && !msg.contains("登录")) {
                return KbApiResult(data = ClassroomMatrix(emptyList(), emptyList(), notice = msg))
            }
            return KbApiResult(error = msg.ifBlank { "查询接口返回异常，请重试" })
        }
        val arr = runCatching { JSONArray(t) }.getOrElse {
            return KbApiResult(error = "矩阵数据解析失败，请重试")
        }
        if (arr.length() < 5) {
            return KbApiResult(data = ClassroomMatrix(emptyList(), emptyList(), notice = "当前筛选条件下暂无教室占用数据"))
        }

        val jcs = mutableListOf<JcDef>()
        val jcsArr = arr.optJSONArray(0)
        if (jcsArr != null) {
            for (i in 0 until jcsArr.length()) {
                val o = jcsArr.optJSONObject(i) ?: continue
                jcs.add(JcDef(o.str("jcb1"), o.str("jcb2"), o.str("jcb3"), o.str("kssj"), o.str("jssj")))
            }
        }
        val startXq = arr.optInt(1, 1)
        val endXq = arr.optInt(2, 7)
        val xqList = arr.optJSONArray(3)
        val kxxx = arr.optJSONArray(4) ?: JSONArray()
        val argCount = arr.optJSONArray(6)?.length() ?: 0
        val selectedXq = filter.selectXq.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
        val selectedJc = filter.selectJc.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        // 列顺序复刻页面表头生成顺序，与后端返回的格子顺序一致
        val columns = mutableListOf<ClassroomColumn>()
        if (startXq in 1..7 || endXq in 1..7) {
            for (i in startXq..endXq) {
                if (i !in 1..7) continue
                if (filter.jyms == "0" && i !in selectedXq) continue
                for (jc in jcs) {
                    val tdvalue = jc.jcb1 + jc.jcb2 + jc.jcb3
                    if (selectedJc.isNotEmpty() && tdvalue !in selectedJc) continue
                    val dayLabel = xqList?.str(i)?.takeIf { it.isNotBlank() }
                        ?: listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")[i - 1]
                    val secLabel = listOf(jc.jcb1, jc.jcb2, jc.jcb3).filter { it.isNotBlank() }.joinToString("")
                    columns.add(ClassroomColumn(i.toString(), dayLabel, secLabel, tdvalue, jc.kssj, jc.jssj))
                }
            }
        }

        val xqjg = arr.optInt(5, 0)
        val rooms = mutableListOf<ClassroomRoom>()
        for (r in 0 until kxxx.length()) {
            val row = kxxx.optJSONArray(r) ?: continue
            // 与页面脚本 jy[xqjg*jx0411count+1..3] 对齐；越界时退回行尾 4 字段定位
            val metaBase = if (xqjg > 0 && jcs.isNotEmpty() && xqjg * jcs.size + 3 < row.length()) {
                xqjg * jcs.size
            } else {
                row.length() - 4
            }
            val tailBase = metaBase
            if (tailBase < 1 || tailBase + 3 >= row.length()) continue
            val jsbh = row.str(tailBase + 1).trim()
            val cellCount = minOf(columns.size, if (argCount > 0) argCount else columns.size, tailBase).coerceAtLeast(0)
            val cells = mutableListOf<List<String>>()
            for (j in 0 until cellCount) cells.add(parseCellKinds(row.str(j + 1)))
            while (cells.size < columns.size) cells.add(emptyList())
            rooms.add(
                ClassroomRoom(
                    jsbh = jsbh,
                    name = row.str(0).ifBlank { "未命名教室" },
                    roomType = row.str(tailBase + 3),
                    seats = row.str(tailBase + 2),
                    cells = cells
                )
            )
        }
        if (rooms.isEmpty()) {
            return KbApiResult(data = ClassroomMatrix(emptyList(), columns, notice = "当前筛选条件下暂无教室占用数据"))
        }
        return KbApiResult(data = ClassroomMatrix(rooms, columns))
    }

    private class JcDef(val jcb1: String, val jcb2: String, val jcb3: String, val kssj: String, val jssj: String)

    private fun parseCellKinds(html: String): List<String> {
        if (html.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        var hasIconTag = false
        ICON_REGEX.findAll(html).forEach { m ->
            hasIconTag = true
            ICON_KIND_MAP[m.groupValues[1]]?.let { found.add(it) }
        }
        if (html.contains("y-icon")) found.add(ClassroomKind.GRAD)
        // 仅含空白 <div> 的是空闲格；存在图标、研究生标记或文字但无法归类时按其他占用处理
        val plainText = html.replace(Regex("<[^>]+>"), "").trim()
        if (found.isEmpty() && (hasIconTag || plainText.isNotEmpty())) found.add(ClassroomKind.OTHER)
        return found.toList().sortedBy { ClassroomKind.PRIORITY.indexOf(it).let { idx -> if (idx < 0) 99 else idx } }
    }

    private fun JSONObject.str(key: String): String =
        if (has(key) && !isNull(key)) optString(key, "").let { if (it == "null") "" else it } else ""

    private fun JSONArray.str(index: Int): String {
        if (index < 0 || index >= length() || isNull(index)) return ""
        val v = optString(index, "")
        return if (v == "null") "" else v
    }
}
