package com.lindajw.app.model

/** 下拉选项（学期 / 校区 / 类别 / 周次）。 */
data class TermOption(val value: String, val label: String)

/** 单条课程记录。id 为展示层稳定标识，本地编辑用它定位对应课程。 */
data class CourseItem(
    val id: String = "",
    val name: String,
    val slot: Int,           // 大节行索引（0 起，对应页面表格行）
    val day: Int,            // 1=星期一 … 7=星期日
    val weeksText: String,   // 原始时间文本，如 "6-11周[1-2节]"
    val weekStart: Int,      // 起始周（0 表示未知）
    val weekEnd: Int,        // 结束周
    val sectionStart: Int,   // 起始小节（0 表示未知）
    val sectionEnd: Int,     // 结束小节
    val teacher: String,
    val room: String,
    val code: String,        // 课程编号
    val extra: String        // 班级 / 总人数 / 考核方式等
)

/** 课表页解析结果。 */
data class TimetableData(
    val terms: List<TermOption>,
    val selectedTerm: String,
    val campuses: List<TermOption>,
    val selectedCampus: String,
    val maxWeek: Int,
    val slots: List<String>,        // 大节名称（含表头下所有行）
    val slotSections: List<String>, // 大节对应小节说明
    val courses: List<CourseItem>,
    val exportUrl: String = "",     // 导出/下载链接（xskb_print.do，含当前学期参数）
    val isLogin: Boolean = false    // 拿到的是登录页（会话失效）
)

/** 考试安排页解析结果。 */
data class ExamData(
    val terms: List<TermOption>,
    val selectedTerm: String,
    val categories: List<TermOption>,
    val headers: List<String>,
    val rows: List<List<String>>,
    val error: String = "",        // 数据获取失败原因（空表示成功）
    val diag: String = "",         // 页面渲染的提示文本（如 layui"无数据"）
    val isLogin: Boolean = false   // 拿到的是登录页（会话失效）
)

/** 个人成绩查询页解析结果。 */
data class GradeData(
    val terms: List<TermOption>,
    val selectedTerm: String,
    val kinds: List<TermOption>,   // 考试性质：正常/补考/重修/毕业清考
    val selectedKind: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val error: String = "",
    val isLogin: Boolean = false
)

/** 课程成绩查询（cjcx_frm）当前筛选条件。 */
data class CourseScoreFilters(
    val zytype: String = "0",   // 专业类型：0 主修 / 1 辅修 / 2 微专业
    val kksj: String = "",      // 开课时间（学期），空为全部
    val kcxz: String = "",      // 课程性质代码
    val kcsx: String = "",      // 课程属性代码
    val kcmc: String = "",      // 课程名称关键字
    val xsfs: String = "all"    // 显示方式：all 全部 / max 最好成绩
)

/** 四项统计值，rank 为专业排名文本。 */
data class CourseScoreStat(val value: String = "", val rank: String = "")

/** 课程成绩四项汇总。 */
data class CourseScoreStats(
    val pjxfjd: CourseScoreStat = CourseScoreStat(),       // 平均学分绩点
    val jqpjf: CourseScoreStat = CourseScoreStat(),        // 加权平均成绩
    val bxjqpjf: CourseScoreStat = CourseScoreStat(),      // 必修加权平均成绩
    val sspjf: CourseScoreStat = CourseScoreStat()         // 算术平均成绩
)

/** 成绩详情所需的服务端标识。 */
data class CourseScoreRef(
    val xs0101id: String = "",
    val jx0404id: String = "",
    val cj0708id: String = "",
    val zcj: String = ""
)

/** 课程成绩查询页（cjcx_frm）解析结果，独立于个人成绩页。 */
data class CourseScoreData(
    val zytypes: List<TermOption>,
    val terms: List<TermOption>,
    val kcxzs: List<TermOption>,
    val kcsxs: List<TermOption>,
    val xsfs: List<TermOption>,
    val headers: List<String>,
    val rows: List<List<String>>,
    val refs: List<CourseScoreRef>,
    val stats: CourseScoreStats,
    val error: String = "",
    val isLogin: Boolean = false
)

/** 教学执行计划查询（pyfa_query）当前筛选条件。 */
data class TrainingPlanFilters(
    val kkxq: String = "",      // 开课学期，空为全部
    val kcxx: String = ""       // 课程信息关键字
)

/** 教学执行计划页解析结果：10 列课程明细 + 汇总。 */
data class TrainingPlanData(
    val terms: List<TermOption>,
    val headers: List<String>,
    val rows: List<List<String>>,
    val totalCredits: Double = 0.0,
    val totalHours: Int = 0,
    val error: String = "",
    val isLogin: Boolean = false
)

/** 学籍卡片个人信息：仅进程内展示，不持久化、不缓存、不写入项目。 */
data class StudentProfile(
    val name: String = "",
    val studentId: String = "",
    val college: String = "",
    val major: String = "",
    val className: String = "",
    val studyLength: String = ""
)

/** 首页通知列表条目，id 对应公告详情入口参数。 */
data class NoticeItem(
    val id: String = "",
    val title: String = "",
    val badge: String = "",
    val subtitle: String = ""
)

/** 公告详情元信息键值对。 */
data class NoticeMeta(val label: String, val value: String)

/** 公告详情附件。 */
data class NoticeAttachment(val label: String, val url: String)

/** 公告详情解析结果。 */
data class NoticeDetail(
    val title: String = "",
    val meta: List<NoticeMeta> = emptyList(),
    val contentHtml: String = "",
    val attachments: List<NoticeAttachment> = emptyList()
)

/** 开课课程信息查询筛选条件，空值表示不附加该条件。 */
data class CourseOfferingFilters(
    val xnxqid: String = "",
    val kkyx: String = "",
    val skyx: String = "",
    val sknj: String = "",
    val skzy: String = "",
    val kcsx: String = "",
    val kcxz: String = "",
    val kcmc: String = ""
)

/** 开课课程信息查询结果：筛选项与 11 列表格数据。 */
data class CourseOfferingData(
    val selectedTerm: String = "",
    val terms: List<TermOption>,
    val kkyxes: List<TermOption>,
    val skyxes: List<TermOption>,
    val grades: List<TermOption>,
    val kcsxs: List<TermOption>,
    val kcxzs: List<TermOption>,
    val headers: List<String>,
    val rows: List<List<String>>,
    val total: Int = 0,
    val error: String = "",
    val isLogin: Boolean = false
)

