package com.lindajw.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.lindajw.app.MainActivity
import com.lindajw.app.R
import com.lindajw.app.ui.theme.WidgetColors
import com.lindajw.app.ui.theme.widgetColors

class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val schedule = TodaySchedule.load(context)
        appWidgetIds.forEach { id ->
            manager.updateAppWidget(id, buildViews(context, schedule, metrics(manager.getAppWidgetOptions(id))))
        }
    }

    /** 拖拽调整尺寸后重新排版，条数与详情行随新的可用空间变化。 */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        manager.updateAppWidget(
            appWidgetId,
            buildViews(context, TodaySchedule.load(context), metrics(newOptions))
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_CONFIGURATION_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refresh(context)
        }
    }

    companion object {
        /** 声明的默认尺寸，启动器未上报 options 时按此估算。 */
        private const val DEFAULT_WIDTH_DP = 180
        private const val DEFAULT_HEIGHT_DP = 110

        /** 标题与内边距的固定开销，估算可容纳行数时先扣除。 */
        private const val CHROME_HEIGHT_DP = 46

        /** 单行占高，按课程行实际渲染高度估算。 */
        private const val ROW_HEIGHT_DP = 48

        /** 最多显示的行数。 */
        private const val MAX_ROWS = 6

        /** 宽度低于此值时不再单独占一列显示时间，改为并入地点行。 */
        private const val COMPACT_WIDTH_DP = 220

        /** 高度低于此值时不显示节次与教师行，把空间留给课程名。 */
        private const val DETAIL_MIN_HEIGHT_DP = 170

        /** 课表更新后由 AppViewModel 调用，仅刷新桌面。 */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val schedule = TodaySchedule.load(context)
                ids.forEach {
                    manager.updateAppWidget(
                        it,
                        buildViews(context, schedule, metrics(manager.getAppWidgetOptions(it)))
                    )
                }
            }
        }

        /** 由可用尺寸推导出的排版参数。 */
        private data class Metrics(
            val rows: Int,
            val compact: Boolean,
            val showDetail: Boolean
        )

        private fun metrics(options: Bundle?): Metrics {
            fun opt(key: String): Int = options?.getInt(key, 0) ?: 0
            // MIN 是可收缩下限，常远小于当前占位；MAX 在竖屏下更接近实际高度。
            // 优先取 MAX，避免下限低估导致只渲染一行。
            val maxH = opt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val minH = opt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxW = opt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val minW = opt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height = maxH.takeIf { it > 0 }
                ?: minH.takeIf { it > 0 }
                ?: DEFAULT_HEIGHT_DP
            val width = maxW.takeIf { it > 0 }
                ?: minW.takeIf { it > 0 }
                ?: DEFAULT_WIDTH_DP

            val usable = (height - CHROME_HEIGHT_DP).coerceAtLeast(0)
            val rows = (usable / ROW_HEIGHT_DP).coerceIn(1, MAX_ROWS)
            return Metrics(
                rows = rows,
                compact = width < COMPACT_WIDTH_DP,
                showDetail = height >= DETAIL_MIN_HEIGHT_DP
            )
        }

        private fun buildViews(context: Context, s: WidgetSchedule, m: Metrics): RemoteViews {
            val colors = widgetColors(context)
            val views = RemoteViews(context.packageName, R.layout.widget_today)
            views.setColorStateList(
                R.id.widget_root,
                "setBackgroundTintList",
                ColorStateList.valueOf(colors.cardBackground)
            )
            views.setTextColor(R.id.widget_header, colors.text)
            views.setTextColor(R.id.widget_empty, colors.textSecondary)
            views.setTextColor(R.id.widget_more, colors.accent)
            views.setTextViewText(R.id.widget_header, s.header.ifBlank { "临近课程" })
            views.setOnClickPendingIntent(R.id.widget_root, openApp(context))

            if (s.emptyReason != null) {
                views.setViewVisibility(R.id.widget_courses, View.GONE)
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                views.setTextViewText(R.id.widget_empty, s.emptyReason)
                views.setViewVisibility(R.id.widget_more, View.GONE)
                return views
            }

            views.setViewVisibility(R.id.widget_empty, View.GONE)
            views.setViewVisibility(R.id.widget_courses, View.VISIBLE)
            views.removeAllViews(R.id.widget_courses)
            val shown = s.courses.take(m.rows.coerceAtLeast(1))
            shown.forEach { course ->
                views.addView(R.id.widget_courses, buildRow(context, course, m, colors))
            }

            val hidden = s.hiddenCount + (s.courses.size - shown.size)
            if (hidden > 0) {
                views.setViewVisibility(R.id.widget_more, View.VISIBLE)
                views.setTextViewText(R.id.widget_more, "+${hidden} 节")
            } else {
                views.setViewVisibility(R.id.widget_more, View.GONE)
            }
            return views
        }

        private fun buildRow(
            context: Context,
            course: WidgetCourse,
            m: Metrics,
            colors: WidgetColors
        ): RemoteViews {
            val row = RemoteViews(context.packageName, R.layout.widget_course_row)
            val startTime = course.time.substringBefore('\n')
            val place = listOf(course.whenLabel, course.room).filter { it.isNotBlank() }
            val rowText = if (course.ongoing) colors.onNow else colors.text
            val secondaryText = if (course.ongoing) colors.onNow else colors.textSecondary
            val rowAccent = if (course.ongoing) colors.onNow else colors.accent
            val background = if (course.ongoing) R.drawable.widget_row_now_bg else R.drawable.widget_row_bg
            val backgroundColor = if (course.ongoing) colors.nowBackground else colors.rowBackground

            row.setInt(R.id.widget_course_row, "setBackgroundResource", background)
            row.setColorStateList(
                R.id.widget_course_row,
                "setBackgroundTintList",
                ColorStateList.valueOf(backgroundColor)
            )
            row.setTextColor(R.id.widget_course_time, rowAccent)
            row.setTextColor(R.id.widget_course_name, rowText)
            row.setTextColor(R.id.widget_course_room, secondaryText)
            row.setTextColor(R.id.widget_course_detail, secondaryText)
            row.setTextColor(R.id.widget_course_flag, rowAccent)
            row.setColorStateList(
                R.id.widget_course_flag,
                "setBackgroundTintList",
                ColorStateList.valueOf(rowAccent)
            )

            if (m.compact) {
                // 窄尺寸下时间列挤占课程名空间，改为把开始时间并入地点行
                row.setViewVisibility(R.id.widget_course_time, View.GONE)
                row.setTextViewText(R.id.widget_course_room, (listOf(startTime) + place).joinToString(" · "))
            } else {
                row.setViewVisibility(R.id.widget_course_time, View.VISIBLE)
                row.setTextViewText(R.id.widget_course_time, course.time)
                row.setTextViewText(R.id.widget_course_room, place.joinToString(" · "))
            }

            row.setTextViewText(R.id.widget_course_name, course.name)
            row.setTextViewText(R.id.widget_course_detail, course.detail)
            row.setViewVisibility(
                R.id.widget_course_detail,
                if (m.showDetail && course.detail.isNotBlank()) View.VISIBLE else View.GONE
            )
            row.setTextViewText(R.id.widget_course_flag, course.flag)
            row.setViewVisibility(
                R.id.widget_course_flag,
                if (course.flag.isBlank()) View.GONE else View.VISIBLE
            )
            return row
        }

        private fun openApp(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
