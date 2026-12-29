package com.lindajw.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import com.lindajw.app.model.CourseOfferingFilters
import com.lindajw.app.model.CourseScoreFilters
import com.lindajw.app.model.NoticeAttachment
import com.lindajw.app.model.NoticeDetail
import com.lindajw.app.model.NoticeItem
import com.lindajw.app.model.NoticeMeta
import com.lindajw.app.model.StudentProfile
import com.lindajw.app.model.TermOption
import com.lindajw.app.model.TrainingPlanFilters
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** 教务查询接口层：按入口页默认参数分页读取查询结果，输出与缓存模型同构的 JSON。 */
object AcademicApi {

    private const val MAX_PAGES = 60
    private const val MAX_RETRIES = 2
    private const val RETRY_BASE_MS = 400L
    private const val EXAM_PATH = "/jsxsd/xsks/xsksap_list"
    private const val GRADE_PATH = "/jsxsd/kscj/xsgccj_list"
    private const val COURSE_SCORE_PATH = "/jsxsd/kscj/cjcx_list"
    private const val TRAINING_PLAN_PATH = "/jsxsd/pyfa/pyfa_query"
    private const val COURSE_OFFERING_PATH = "/jsxsd/xkgl/loadKkkcxxList"
    private const val MAJORS_PATH = "/jsxsd/comm/getZy"
    /** 主页「注销登录」按钮 tcdl() 提交地址与隐藏表单字段。 */
    private const val LOGOUT_PATH = "/jsxsd/xk/LoginToXk"
    /** WebVPN 线路下统一身份认证平台与 WebVPN 门户的注销地址。 */
    private const val VPN_CAS_LOGOUT_URL = "https://cas-443.webvpn.nefu.edu.cn/authserver/logout"
    private const val VPN_PORTAL_SIGNOUT_URL = "https://webvpn.nefu.edu.cn/users/sign_out"

    private const val EXAM_HEADER_JSON =
        "[\"序号\",\"考试校区\",\"考试时间\",\"考试节次\",\"考场\",\"课程编号\",\"课程名称\",\"授课教师\",\"座位号\",\"准考证号\",\"考试场次\",\"考试类型\",\"备注\"]"
    private const val COURSE_SCORE_HEADER_JSON =
        "[\"开课学期\",\"课程编号\",\"课程名称\",\"开课单位\",\"成绩\",\"成绩标识\",\"学分\",\"总学时\",\"绩点\",\"补重学期\",\"考核方式\",\"考试性质\",\"课程属性\",\"课程性质\",\"通选课类别\"]"
    private const val TRAINING_PLAN_HEADER_JSON =
        "[\"开课学期\",\"课程编号\",\"课程名称\",\"开课单位\",\"学分\",\"总学时\",\"考核方式\",\"课程性质\",\"课程属性\",\"考试\"]"
    private const val COURSE_OFFERING_HEADER_JSON =
        "[\"序号\",\"学年学期\",\"课程编号\",\"课程名称\",\"上课教师\",\"上课时间\",\"上课地点\",\"开课周次\",\"上课班级\",\"考核方式\",\"学分\"]"

    private val main = Handler(Looper.getMainLooper())

    private val courseScoreKeys = listOf(
        "xnxqid", "kch", "kc_mc", "ksdw", "zcjstr", "cjbs", "xf", "zxs",
        "jd", "bcxq", "ksfs", "ksxz", "kcsx", "kcxzmc", "txklb"
    )
    private val trainingPlanKeys = listOf(
        "kkxq", "kch", "kc_mc", "yx_mc", "xf", "zxs", "khlb_mc", "kcxz_mc", "kclb_mc", "sfks"
    )
    private val courseOfferingKeys = listOf(
        "xnxqmc", "kch", "kcmc", "skjs", "sksj", "skdd", "skzc", "skbj", "khfs", "xf"
    )

    private class FormState(
        val values: Map<String, String>,
        val options: Map<String, List<TermOption>>,
        val pageSize: Int
    )

    private class PageBundle(
        val rows: List<JSONObject>,
        val first: JSONObject?,
        val last: JSONObject?,
        val pages: Int,
        val complete: Boolean
    )

    /** 读取入口页默认表单值与下拉选项，以及 layui 表格每页条数。 */
    private val FORM_STATE_JS = """
(function(){
  function clean(s){ return (s==null?'':String(s)).replace(/\s+/g,' ').trim(); }
  function opts(el){
    if(!el||!el.options) return [];
    var out=[];
    for(var i=0;i<el.options.length;i++){
      out.push({v:clean(el.options[i].value),t:clean(el.options[i].textContent)});
    }
    return out;
  }
  var fields={}, options={};
  var els=document.querySelectorAll('input,select,textarea');
  for(var i=0;i<els.length;i++){
    var e=els[i];
    var n=e.name||e.id;
    if(!n) continue;
    fields[n]=clean(e.value);
    if(e.tagName==='SELECT') options[n]=opts(e);
  }
  var pageSize=0;
  try{
    if(window.layui&&window.layui.table&&window.layui.table.getOptions){
      var ids=['dataTable','cjcx_table'];
      for(var j=0;j<ids.length;j++){
        var o=window.layui.table.getOptions(ids[j]);
        if(o&&o.page&&o.page.limit){ pageSize=parseInt(o.page.limit,10)||0; break; }
      }
    }
  }catch(e){}
  return {fields:fields,options:options,pageSize:pageSize};
})()
""".trimIndent()

    /** 读取入口页默认表单值与下拉选项；入口页初始化未完成时有限次重试。 */
    private fun readFormState(
        app: Context,
        entry: String,
        attempt: Int = 0,
        onResult: (ApiResult<FormState>) -> Unit
    ) {
        SameOriginBridge.evalOnPage(app, FORM_STATE_JS, entry = entry) { json ->
            val parsed = if (json.isNullOrBlank()) {
                null
            } else {
                runCatching {
                    val root = JSONObject(json)
                    val fields = mutableMapOf<String, String>()
                    root.optJSONObject("fields")?.let { obj ->
                        for (k in obj.keys()) fields[k] = obj.optString(k)
                    }
                    val options = mutableMapOf<String, List<TermOption>>()
                    root.optJSONObject("options")?.let { obj ->
                        for (k in obj.keys()) {
                            val arr = obj.optJSONArray(k) ?: continue
                            options[k] = (0 until arr.length()).mapNotNull { i ->
                                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                                TermOption(o.optString("v"), o.optString("t"))
                            }.filter { it.value.isNotBlank() }
                        }
                    }
                    FormState(fields, options, root.optInt("pageSize", 0))
                }.getOrNull()
            }
            if (parsed == null || parsed.values.isEmpty()) {
                if (attempt < MAX_RETRIES) {
                    main.postDelayed({ readFormState(app, entry, attempt + 1, onResult) }, RETRY_BASE_MS shl attempt)
                } else {
                    onResult(ApiResult(error = "入口表单加载失败，请检查网络后重试"))
                }
                return@evalOnPage
            }
            onResult(ApiResult(data = parsed))
        }
    }

    /** 查询单页 JSON；考试、个人成绩、课程成绩与教学执行计划共用，瞬时异常有限次重试，登录页不重试。 */
    private fun fetchJsonObject(
        app: Context,
        path: String,
        entry: String,
        query: Map<String, String>,
        attempt: Int = 0,
        onResult: (ApiResult<JSONObject>) -> Unit
    ) {
        SameOriginBridge.fetchText(app, "GET", path, entry = entry, query = query) { code, text ->
            val trimmed = text?.trimStart('\ufeff', ' ', '\t', '\r', '\n').orEmpty()
            val loginPage = text != null && SameOriginBridge.isLoginPageHtml(text)
            val transient = !loginPage && (text == null || code !in 200..299 || !trimmed.startsWith("{"))
            if (transient && attempt < MAX_RETRIES) {
                main.postDelayed({ fetchJsonObject(app, path, entry, query, attempt + 1, onResult) }, RETRY_BASE_MS shl attempt)
                return@fetchText
            }
            when {
                text == null -> onResult(ApiResult(error = "查询失败，请检查网络后重试"))
                code !in 200..299 -> onResult(ApiResult(error = "查询失败（HTTP $code）"))
                loginPage -> onResult(ApiResult(error = "登录会话已失效，请重新登录", loginRequired = true))
                !trimmed.startsWith("{") ->
                    onResult(ApiResult(error = SameOriginBridge.extractHtmlHint(text) ?: "接口返回了非 JSON 数据"))
                else -> runCatching { JSONObject(trimmed) }
                    .onSuccess { onResult(ApiResult(data = it)) }
                    .onFailure {
                        if (attempt < MAX_RETRIES) {
                            main.postDelayed({ fetchJsonObject(app, path, entry, query, attempt + 1, onResult) }, RETRY_BASE_MS shl attempt)
                        } else {
                            onResult(ApiResult(error = "响应解析失败：${it.message ?: "格式异常"}"))
                        }
                    }
            }
        }
    }

    /** 按页面默认每页条数逐页读取，直到达到服务端 count 或响应为空。 */
    private fun fetchAllPages(
        app: Context,
        entry: String,
        path: String,
        baseQuery: Map<String, String>,
        pageSize: Int,
        onResult: (ApiResult<PageBundle>) -> Unit
    ) {
        val rows = mutableListOf<JSONObject>()
        var first: JSONObject? = null
        var last: JSONObject? = null
        var size = pageSize.takeIf { it > 0 }

        fun nextPage(page: Int) {
            val query = LinkedHashMap(baseQuery).apply {
                put("pageNum", page.toString())
                size?.let { put("pageSize", it.toString()) }
            }
            fetchJsonObject(app, path, entry, query) { res ->
                val json = res.data
                if (json == null) {
                    onResult(ApiResult(data = PageBundle(rows, first, last, page - 1, complete = false), error = res.error, loginRequired = res.loginRequired))
                    return@fetchJsonObject
                }
                if (first == null) first = json
                last = json
                val arr = json.optJSONArray("data") ?: JSONArray()
                if (size == null && arr.length() > 0) size = arr.length()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    rows.add(o)
                }
                val count = json.optInt("count", 0)
                val full = count <= 0 || rows.size >= count
                val shortPage = size != null && arr.length() < size
                if (full || arr.length() == 0 || shortPage || page >= MAX_PAGES) {
                    onResult(ApiResult(data = PageBundle(rows, first, last, page, complete = full && !shortPage || count > 0 && rows.size >= count)))
                } else {
                    nextPage(page + 1)
                }
            }
        }
        nextPage(1)
    }

    private fun JSONObject.str(key: String): String {
        val raw = optString(key, "")
        return if (raw == "null") "" else raw
    }

    private fun optOptions(state: FormState, key: String): JSONArray =
        JSONArray(state.options[key].orEmpty().map { JSONObject().put("v", it.value).put("t", it.label) })

    private fun errorFrom(json: JSONObject?): String =
        json?.let { it.str("msg").takeIf { m -> m.isNotBlank() && it.optInt("code", 0) != 0 } }.orEmpty()

    /** 查询考试安排，输出与考试表格采集同构的 JSON。 */
    fun fetchExams(app: Context, term: String?, category: String?, onResult: (String?) -> Unit) {
        readFormState(app, SameOriginBridge.EXAM_ENTRY_URL) { formRes ->
            val form = formRes.data
            if (form == null) {
                onResult(null)
                return@readFormState
            }
            val query = LinkedHashMap<String, String>()
            val selTerm = term?.takeIf { it.isNotBlank() } ?: form.values["xnxqid"].orEmpty()
            val selCat = category?.takeIf { it.isNotBlank() } ?: form.values["xqlb"].orEmpty()
            if (selTerm.isNotBlank()) query["xnxqid"] = selTerm
            if (selCat.isNotBlank()) query["xqlb"] = selCat
            fetchAllPages(app, SameOriginBridge.EXAM_ENTRY_URL, EXAM_PATH, query, form.pageSize) { res ->
                val bundle = res.data
                if (bundle == null) {
                    onResult(JSONObject().put("isLogin", res.loginRequired).put("error", res.error.orEmpty()).toString())
                    return@fetchAllPages
                }
                val rows = JSONArray()
                bundle.rows.forEachIndexed { index, r ->
                    rows.put(JSONArray().apply {
                        put((index + 1).toString())
                        put(r.str("ksxq"))
                        put(r.str("kssj"))
                        put(r.str("ksjc_text"))
                        put(r.str("js_mc"))
                        put(r.str("kch"))
                        put(r.str("kskcmc"))
                        put(r.str("jsxm"))
                        put(r.str("zwh"))
                        put(r.str("zkzh"))
                        put(r.str("ksccmc"))
                        put(r.str("kslxmc"))
                        put(r.str("bzywmc"))
                    })
                }
                val out = JSONObject().apply {
                    put("isLogin", res.loginRequired)
                    put("terms", optOptions(form, "xnxqid"))
                    put("selectedTerm", selTerm)
                    put("categories", optOptions(form, "xqlb"))
                    put("headers", JSONArray(EXAM_HEADER_JSON))
                    put("rows", rows)
                    put("error", res.error ?: errorFrom(bundle.first))
                    put("diag", "")
                    put("complete", res.error == null && bundle.complete)
                    put("pages", bundle.pages)
                    put("total", bundle.first?.optInt("count", 0) ?: 0)
                }
                onResult(out.toString())
            }
        }
    }

    /** 查询个人成绩列表与详情 id，输出与成绩列表采集同构的 JSON。 */
    fun fetchGrades(app: Context, term: String?, kind: String?, onResult: (String?) -> Unit) {
        readFormState(app, SameOriginBridge.GRADE_ENTRY_URL) { formRes ->
            val form = formRes.data
            if (form == null) {
                onResult(null)
                return@readFormState
            }
            val query = LinkedHashMap<String, String>().apply { put("type", "list") }
            val selTerm = term?.takeIf { it.isNotBlank() } ?: form.values["xnxqid"].orEmpty()
            val selKind = kind?.takeIf { it.isNotBlank() } ?: form.values["ksxz"].orEmpty()
            if (selTerm.isNotBlank()) query["xnxqid"] = selTerm
            if (selKind.isNotBlank()) query["ksxz"] = selKind
            form.values["kcxx"]?.takeIf { it.isNotBlank() }?.let { query["kcxx"] = it }
            form.values["sffx"]?.takeIf { it.isNotBlank() }?.let { query["sffx"] = it }
            fetchAllPages(app, SameOriginBridge.GRADE_ENTRY_URL, GRADE_PATH, query, form.pageSize) { res ->
                val bundle = res.data
                if (bundle == null) {
                    onResult(JSONObject().put("isLogin", res.loginRequired).put("error", res.error.orEmpty()).toString())
                    return@fetchAllPages
                }
                val items = JSONArray()
                bundle.rows.forEach { r ->
                    items.put(JSONObject().apply {
                        put("id", r.str("cj0703id"))
                        put("qxmc", r.str("xqmc"))
                        put("kch", r.str("kch"))
                        put("kcmc", r.str("kcmc"))
                        put("xf", r.str("xf"))
                        put("zxs", r.str("zxs"))
                        put("khfs", r.str("khfs"))
                        put("kcsx", r.str("kcsx"))
                    })
                }
                val out = JSONObject().apply {
                    put("isLogin", res.loginRequired)
                    put("terms", optOptions(form, "xnxqid"))
                    put("selectedTerm", selTerm)
                    put("kinds", optOptions(form, "ksxz"))
                    put("selectedKind", selKind)
                    put("items", items)
                    put("complete", res.error == null && bundle.complete)
                    put("pages", bundle.pages)
                    put("total", bundle.first?.optInt("count", 0) ?: 0)
                    put("error", res.error ?: errorFrom(bundle.first))
                }
                onResult(out.toString())
            }
        }
    }

    /** 查询课程成绩，输出与课程成绩列表采集同构的 JSON。 */
    fun fetchCourseScores(app: Context, filters: CourseScoreFilters, onResult: (String?) -> Unit) {
        readFormState(app, SameOriginBridge.COURSE_SCORE_ENTRY_URL) { formRes ->
            val form = formRes.data
            if (form == null) {
                onResult(null)
                return@readFormState
            }
            val query = LinkedHashMap<String, String>(form.values.filter { (k, v) ->
                k in setOf("zytype", "kksj", "kcxz", "kcsx", "kcmc", "xsfs") && v.isNotBlank()
            })
            val overrides = mapOf(
                "zytype" to filters.zytype, "kksj" to filters.kksj, "kcxz" to filters.kcxz,
                "kcsx" to filters.kcsx, "kcmc" to filters.kcmc, "xsfs" to filters.xsfs
            )
            overrides.forEach { (k, v) ->
                if (v.isNotBlank()) query[k] = v else query.remove(k)
            }
            fetchAllPages(app, SameOriginBridge.COURSE_SCORE_ENTRY_URL, COURSE_SCORE_PATH, query, form.pageSize) { res ->
                val bundle = res.data
                if (bundle == null) {
                    onResult(JSONObject().put("isLogin", res.loginRequired).put("error", res.error.orEmpty()).toString())
                    return@fetchAllPages
                }
                val rows = JSONArray()
                val refs = JSONArray()
                bundle.rows.forEach { r ->
                    rows.put(JSONArray(courseScoreKeys.map { r.str(it) }))
                    refs.put(JSONObject().apply {
                        put("xs0101id", r.str("xs0101id"))
                        put("jx0404id", r.str("jx0404id"))
                        put("cj0708id", r.str("cj0708id"))
                        put("zcj", r.str("zcj"))
                    })
                }
                val stats = JSONObject()
                val st = bundle.first ?: JSONObject()
                listOf("pjxfjd", "jqpjf", "jqpjfpm", "bxjqpjf", "bxjqpjfpm", "sspjf").forEach {
                    stats.put(it, st.str(it))
                }
                val out = JSONObject().apply {
                    put("isLogin", res.loginRequired)
                    put("zytypes", optOptions(form, "zytype"))
                    put("terms", optOptions(form, "kksj"))
                    put("kcxzs", optOptions(form, "kcxz"))
                    put("kcsxs", optOptions(form, "kcsx"))
                    put("xsfs", optOptions(form, "xsfs"))
                    put("headers", JSONArray(COURSE_SCORE_HEADER_JSON))
                    put("rows", rows)
                    put("refs", refs)
                    put("stats", stats)
                    put("complete", res.error == null && bundle.complete)
                    put("pages", bundle.pages)
                    put("total", st.optInt("count", 0))
                    put("error", res.error ?: errorFrom(st))
                }
                onResult(out.toString())
            }
        }
    }

    /** 查询教学执行计划，输出与既有采集模型同构的 JSON。 */
    fun fetchTrainingPlan(app: Context, filters: TrainingPlanFilters, onResult: (String?) -> Unit) {
        readFormState(app, SameOriginBridge.TRAINING_PLAN_ENTRY_URL) { formRes ->
            val form = formRes.data
            if (form == null) {
                onResult(null)
                return@readFormState
            }
            val query = LinkedHashMap<String, String>().apply { put("islist", "1") }
            val kkxq = filters.kkxq.ifBlank { form.values["kkxq"].orEmpty() }
            val kcxx = filters.kcxx.ifBlank { form.values["kcxx"].orEmpty() }
            if (kkxq.isNotBlank()) query["kkxq"] = kkxq
            if (kcxx.isNotBlank()) query["kcxx"] = kcxx
            fetchAllPages(app, SameOriginBridge.TRAINING_PLAN_ENTRY_URL, TRAINING_PLAN_PATH, query, form.pageSize) { res ->
                val bundle = res.data
                if (bundle == null) {
                    onResult(JSONObject().put("isLogin", res.loginRequired).put("error", res.error.orEmpty()).toString())
                    return@fetchAllPages
                }
                val rows = JSONArray()
                var credits = 0.0
                var hours = 0
                bundle.rows.forEach { r ->
                    rows.put(JSONArray(trainingPlanKeys.map { r.str(it) }))
                    val xf = r.optDouble("xf", Double.NaN)
                    val zxs = r.optInt("zxs", 0)
                    if (!xf.isNaN()) credits += xf
                    hours += zxs
                }
                val out = JSONObject().apply {
                    put("isLogin", res.loginRequired)
                    put("terms", optOptions(form, "kkxq"))
                    put("headers", JSONArray(TRAINING_PLAN_HEADER_JSON))
                    put("rows", rows)
                    put("totalCredits", Math.round(credits * 10) / 10.0)
                    put("totalHours", hours)
                    put("complete", res.error == null && bundle.complete)
                    put("pages", bundle.pages)
                    put("total", bundle.first?.optInt("count", 0) ?: 0)
                    put("error", res.error ?: errorFrom(bundle.first))
                }
                onResult(out.toString())
            }
        }
    }

    /** 查询开课课程信息。 */
    fun fetchCourseOfferings(app: Context, filters: CourseOfferingFilters, onResult: (String?) -> Unit) {
        readFormState(app, SameOriginBridge.COURSE_OFFERING_ENTRY_URL) { formRes ->
            val form = formRes.data
            if (form == null) {
                onResult(null)
                return@readFormState
            }
            val query = LinkedHashMap<String, String>(form.values.filter { (k, v) ->
                k in setOf("xnxqid", "kkyx", "skyx", "sknj", "skzy", "kcsx", "kcxz", "kcmc") && v.isNotBlank()
            })
            val overrides = mapOf(
                "kkyx" to filters.kkyx, "skyx" to filters.skyx,
                "sknj" to filters.sknj, "skzy" to filters.skzy, "kcsx" to filters.kcsx,
                "kcxz" to filters.kcxz, "kcmc" to filters.kcmc
            )
            // 学年学期必填，未选时取入口页默认值
            if (filters.xnxqid.isNotBlank()) query["xnxqid"] = filters.xnxqid
            overrides.forEach { (k, v) ->
                if (v.isNotBlank()) query[k] = v else query.remove(k)
            }
            fetchAllPages(app, SameOriginBridge.COURSE_OFFERING_ENTRY_URL, COURSE_OFFERING_PATH, query, form.pageSize) { res ->
                val bundle = res.data
                if (bundle == null) {
                    onResult(JSONObject().put("isLogin", res.loginRequired).put("error", res.error.orEmpty()).toString())
                    return@fetchAllPages
                }
                val rows = JSONArray()
                bundle.rows.forEachIndexed { index, r ->
                    rows.put(JSONArray().apply {
                        put((index + 1).toString())
                        courseOfferingKeys.forEach { put(r.str(it)) }
                    })
                }
                val out = JSONObject().apply {
                    put("isLogin", res.loginRequired)
                    put("selectedTerm", form.values["xnxqid"].orEmpty())
                    put("terms", optOptions(form, "xnxqid"))
                    put("kkyxes", optOptions(form, "kkyx"))
                    put("skyxes", optOptions(form, "skyx"))
                    put("grades", optOptions(form, "sknj"))
                    put("kcsxs", optOptions(form, "kcsx"))
                    put("kcxzs", optOptions(form, "kcxz"))
                    put("headers", JSONArray(COURSE_OFFERING_HEADER_JSON))
                    put("rows", rows)
                    put("total", bundle.first?.optInt("count", 0) ?: 0)
                    put("complete", res.error == null && bundle.complete)
                    put("pages", bundle.pages)
                    put("error", res.error ?: errorFrom(bundle.first))
                }
                onResult(out.toString())
            }
        }
    }

    /** 按授课院系与年级读取可选专业，供开课课程信息查询联动筛选。 */
    fun fetchCourseOfferingMajors(
        app: Context,
        skyx: String,
        grade: String,
        onResult: (ApiResult<List<TermOption>>) -> Unit
    ) {
        fetchJsonObject(
            app, MAJORS_PATH, SameOriginBridge.COURSE_OFFERING_ENTRY_URL,
            mapOf("xx0301id" to skyx, "ksnd" to grade)
        ) { res ->
            val root = res.data
            if (root == null) {
                onResult(ApiResult(error = res.error, loginRequired = res.loginRequired))
                return@fetchJsonObject
            }
            val arr = root.optJSONArray("data") ?: JSONArray()
            val options = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val value = o.str("jx01id")
                val label = o.str("zymc2").ifBlank { o.str("zymc") }
                if (value.isBlank() || label.isBlank()) null else TermOption(value, label)
            }
            val hint = if (root.optBoolean("success")) null else "暂无可选专业"
            onResult(ApiResult(data = options, error = hint, loginRequired = res.loginRequired))
        }
    }

    /** 只读 DOM 解析脚本入口：页面未就绪或响应异常时有限次重试，登录页不重试。 */
    private fun evalReadonly(
        app: Context,
        js: String,
        entry: String,
        attempt: Int = 0,
        onResult: (ApiResult<JSONObject>) -> Unit
    ) {
        SameOriginBridge.evalOnPage(app, js, entry = entry) { text ->
            val trimmed = text?.trimStart('\ufeff', ' ', '\t', '\r', '\n')
            val transient = trimmed == null || !trimmed.startsWith("{")
            if (transient && attempt < MAX_RETRIES) {
                main.postDelayed({ evalReadonly(app, js, entry, attempt + 1, onResult) }, RETRY_BASE_MS shl attempt)
                return@evalOnPage
            }
            when {
                trimmed == null -> onResult(ApiResult(error = "页面加载失败，请检查网络后重试"))
                !trimmed.startsWith("{") ->
                    onResult(ApiResult(error = SameOriginBridge.extractHtmlHint(trimmed) ?: "页面返回了非预期内容"))
                else -> runCatching { JSONObject(trimmed) }
                    .onSuccess { onResult(ApiResult(data = it)) }
                    .onFailure {
                        if (attempt < MAX_RETRIES) {
                            main.postDelayed({ evalReadonly(app, js, entry, attempt + 1, onResult) }, RETRY_BASE_MS shl attempt)
                        } else {
                            onResult(ApiResult(error = "页面解析失败：${it.message ?: "格式异常"}"))
                        }
                    }
            }
        }
    }

    /** 读取首页通知列表；仅解析服务端直出的通知条目。 */
    fun fetchNotices(app: Context, onResult: (ApiResult<List<NoticeItem>>) -> Unit) {
        evalReadonly(app, ParseScripts.NOTICE_LIST_JS, SameOriginBridge.NOTICE_ENTRY_URL) { res ->
            val root = res.data
            if (root == null) {
                onResult(ApiResult(error = res.error, loginRequired = res.loginRequired))
                return@evalReadonly
            }
            if (root.optBoolean("isLogin")) {
                onResult(ApiResult(error = "登录会话已失效，请重新登录", loginRequired = true))
                return@evalReadonly
            }
            val arr = root.optJSONArray("items") ?: JSONArray()
            val items = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.str("id")
                if (id.isBlank()) return@mapNotNull null
                NoticeItem(
                    id = id,
                    title = o.str("title"),
                    badge = o.str("badge"),
                    subtitle = o.str("subtitle")
                )
            }
            onResult(ApiResult(data = items))
        }
    }

    /** 读取单条公告详情。 */
    fun fetchNoticeDetail(app: Context, id: String, onResult: (ApiResult<NoticeDetail>) -> Unit) {
        val url = SameOriginBridge.BASE_URL + "/jsxsd/framework/main_index_tzgg_new.jsp?id=" +
            URLEncoder.encode(id, "UTF-8")
        evalReadonly(app, ParseScripts.NOTICE_DETAIL_JS, url) { res ->
            val root = res.data
            if (root == null) {
                onResult(ApiResult(error = res.error, loginRequired = res.loginRequired))
                return@evalReadonly
            }
            if (root.optBoolean("isLogin")) {
                onResult(ApiResult(error = "登录会话已失效，请重新登录", loginRequired = true))
                return@evalReadonly
            }
            if (!root.optBoolean("ok")) {
                onResult(ApiResult(error = "未读取到公告内容"))
                return@evalReadonly
            }
            val metaArr = root.optJSONArray("meta") ?: JSONArray()
            val meta = (0 until metaArr.length()).mapNotNull { i ->
                val o = metaArr.optJSONObject(i) ?: return@mapNotNull null
                val k = o.str("k")
                val v = o.str("v")
                if (k.isBlank() && v.isBlank()) null else NoticeMeta(k, v)
            }
            val attArr = root.optJSONArray("attachments") ?: JSONArray()
            val attachments = (0 until attArr.length()).mapNotNull { i ->
                val o = attArr.optJSONObject(i) ?: return@mapNotNull null
                val href = o.str("href")
                if (!href.startsWith("/") && !href.startsWith(SameOriginBridge.BASE_URL)) return@mapNotNull null
                NoticeAttachment(
                    label = o.str("label").ifBlank { "附件" },
                    url = if (href.startsWith("http")) href else SameOriginBridge.BASE_URL + href.removePrefix("/")
                )
            }
            onResult(ApiResult(data = NoticeDetail(
                title = root.str("title"),
                meta = meta,
                contentHtml = root.str("contentHtml"),
                attachments = attachments
            )))
        }
    }

    /** 课表服务端直出 HTML 表格，通过同源入口页加载完成事件执行解析脚本。 */
    fun fetchTimetable(app: Context, term: String?, campus: String?, onResult: (String?) -> Unit) {
        val url = StringBuilder(SameOriginBridge.BASE_URL).append("/jsxsd/xskb/xskb_list.do?viweType=0")
            .append("&xnxq01id=").append(URLEncoder.encode(term.orEmpty(), "UTF-8"))
            .append("&kbjcmsid=").append(URLEncoder.encode(campus.orEmpty(), "UTF-8"))
            .toString()
        SameOriginBridge.evalOnPage(app, ParseScripts.TIMETABLE_JS, entry = url, onResult = onResult)
    }

    /** 从主页解析当前教学周。 */
    fun fetchWeekAnchor(app: Context, onResult: (String?) -> Unit) {
        SameOriginBridge.evalOnPage(app, ParseScripts.WEEK_JS, entry = SameOriginBridge.HOME_ENTRY_URL, onResult = onResult)
    }

    /** 读取成绩详情页分项分数。 */
    fun fetchGradeDetail(app: Context, detailId: String, onResult: (String?) -> Unit) {
        val url = SameOriginBridge.BASE_URL + "/jsxsd/kscj/xsgccj_view?type=list&cj0703id=" +
            URLEncoder.encode(detailId, "UTF-8")
        SameOriginBridge.evalOnPage(app, ParseScripts.GRADE_SCORES_JS, entry = url, onResult = onResult)
    }

    /** 读取学籍卡片个人信息，仅驻留内存。 */
    fun fetchStudentProfile(app: Context, onResult: (ApiResult<StudentProfile>) -> Unit) {
        evalReadonly(app, ParseScripts.STUDENT_PROFILE_JS, SameOriginBridge.PROFILE_ENTRY_URL) { res ->
            val root = res.data
            if (root == null) {
                onResult(ApiResult(error = res.error, loginRequired = res.loginRequired))
                return@evalReadonly
            }
            if (root.optBoolean("isLogin")) {
                onResult(ApiResult(error = "登录会话已失效，请重新登录", loginRequired = true))
                return@evalReadonly
            }
            val profile = StudentProfile(
                name = root.str("name"),
                studentId = root.str("studentId"),
                college = root.str("college"),
                major = root.str("major"),
                className = root.str("className"),
                studyLength = root.str("studyLength")
            )
            onResult(ApiResult(data = profile))
        }
    }

    /** 提交教务退出请求。 */
    fun logout(app: Context, onResult: (Boolean) -> Unit) {
        SameOriginBridge.fetchText(
            app,
            "POST",
            LOGOUT_PATH,
            entry = SameOriginBridge.HOME_ENTRY_URL,
            query = mapOf("method" to "exit"),
            form = mapOf("method" to "exit"),
            xhrHeader = false
        ) { code, _ ->
            onResult(code in 200..299)
        }
    }

    /** 依次注销统一身份认证（CASTGC）与 WebVPN 门户会话，与 WebView 共用 CookieManager。 */
    fun logoutVpnAuth(onResult: (Boolean) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            fun get(url: String): Pair<Int, String?> {
                var current = url
                var hop = 0
                while (hop < 5) {
                    if (!WebLoader.isVpnAuthHost(current)) return -1 to null
                    val conn = (java.net.URL(current).openConnection() as java.net.HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 10000
                        readTimeout = 10000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", WebLoader.DESKTOP_UA)
                    }
                    val cm = CookieManager.getInstance()
                    val cookie = runCatching { cm.getCookie(current) }.getOrNull()
                    if (!cookie.isNullOrBlank()) conn.setRequestProperty("Cookie", cookie)
                    val code = conn.responseCode
                    val headers = conn.headerFields
                    val setCookies = headers.filterKeys { it.equals("Set-Cookie", true) }.values.flatten()
                    setCookies.forEach { runCatching { cm.setCookie(current, it) } }
                    val location = conn.getHeaderField("Location")
                    runCatching { (if (code in 300..399) conn.errorStream else conn.inputStream)?.close() }
                    conn.disconnect()
                    if (code in 300..399 && !location.isNullOrBlank()) {
                        current = java.net.URL(java.net.URL(current), location).toString()
                        hop++
                        continue
                    }
                    runCatching { cm.flush() }
                    return code to location
                }
                return -1 to null
            }
            val cas = runCatching { get(VPN_CAS_LOGOUT_URL) }.getOrDefault(-1 to null)
            AppLog.event(message = "统一身份认证注销结果 code=${cas.first}")
            val portal = runCatching { get(VPN_PORTAL_SIGNOUT_URL) }.getOrDefault(-1 to null)
            AppLog.event(message = "WebVPN 门户会话注销结果 code=${portal.first}")
            val ok = cas.first in 200..399 || portal.first in 200..399
            main.post { onResult(ok) }
        }.start()
    }

    /** 登录态三态检测：true=已登录，false=登录页，null=无法判定。 */
    fun checkLoggedIn(app: Context, onResult: (Boolean?) -> Unit) {
        SameOriginBridge.evalOnPage(app, ParseScripts.LOGIN_CHECK_JS, entry = SameOriginBridge.HOME_ENTRY_URL) { json ->
            if (json != null && json.contains("\"ok\":true")) {
                val term = runCatching { JSONObject(json).optString("term") }.getOrDefault("")
                if (term.isNotBlank()) WebLoader.homeTerm = term
            }
            onResult(json?.let { it.contains("\"ok\":true") })
        }
    }
}
