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

