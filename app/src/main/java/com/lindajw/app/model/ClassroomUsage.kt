package com.lindajw.app.model

/** 教室使用情况查询条件；selectXq/selectJc/selectZc 为逗号分隔值，与教务接口参数一致。 */
data class ClassroomFilters(
    val xnxqh: String = "",
    val jyms: String = "0",
    val kbjcmsid: String = "",
    val xqbh: String = "",
    val jxqbh: String = "",
    val jxlbh: String = "",
    val jsbh: String = "",
    val jslx: String = "",
    val bjfh: String = "=",
    val rnrs: String = "",
    val yx: String = "",
    val selectZc: String = "",
    val selectXq: String = "1,2,3,4,5,6,7",
    val selectJc: String = "0102,0304,0506,0708,0910,1112",
    val startDate: String = "",
    val endDate: String = ""
)

/** 教室页初始表单下拉选项与默认勾选值。 */
data class ClassroomFormOptions(
    val terms: List<TermOption>,
    val kbModes: List<TermOption>,
    val campuses: List<TermOption>,
    val roomTypes: List<TermOption>,
    val operators: List<TermOption>,
    val units: List<TermOption>,
    val defaults: ClassroomFilters
)

/** 矩阵中的一列（某一天的一个节次段）。 */
data class ClassroomColumn(
    val xq: String,
    val dayLabel: String,
    val sectionLabel: String,
    val tdvalue: String,
    val kssj: String,
    val jssj: String
)

/** 一间教室在查询条件下的占用矩阵；cells 内层为占用类型标识，空列表表示空闲。 */
data class ClassroomRoom(
    val jsbh: String,
    val name: String,
    val roomType: String,
    val seats: String,
    val cells: List<List<String>>
)

data class ClassroomMatrix(
    val rooms: List<ClassroomRoom>,
    val columns: List<ClassroomColumn>,
    val notice: String? = null
)

/** 单元格占用类型与展示缩写。 */
object ClassroomKind {
    const val CLASS = "class"
    const val EXAM = "exam"
    const val BORROW = "borrow"
    const val GRAD = "grad"
    const val LOCK = "lock"
    const val OTHER = "other"

    /** 同一格多种占用时优先展示的图例顺序。 */
    val PRIORITY = listOf(CLASS, EXAM, BORROW, GRAD, LOCK, OTHER)

    fun shortLabel(kind: String): String = when (kind) {
        CLASS -> "上"
        EXAM -> "考"
        BORROW -> "借"
        GRAD -> "研"
        LOCK -> "锁"
        else -> "占"
    }

    fun legendLabel(kind: String): String = when (kind) {
        CLASS -> "上课"
        EXAM -> "考试"
        BORROW -> "借用"
        GRAD -> "研究生"
        LOCK -> "锁定"
        else -> "调课/跨模式"
    }
}
