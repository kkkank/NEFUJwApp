package com.lindajw.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.lindajw.app.MainActivity
import com.lindajw.app.R

class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val schedule = TodaySchedule.load(context)
        appWidgetIds.forEach { id ->
            manager.updateAppWidget(id, buildViews(context, schedule, rowLimit(manager.getAppWidgetOptions(id))))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refresh(context)
        }
    }

    companion object {
        /** 课表更新后由 AppViewModel 调用，仅刷新桌面。 */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val schedule = TodaySchedule.load(context)
                ids.forEach {
                    manager.updateAppWidget(
                        it,
                        buildViews(context, schedule, rowLimit(manager.getAppWidgetOptions(it)))
                    )
                }
            }
        }

        /** 按组件可用高度决定显示条数，避免小尺寸裁切。 */
        private fun rowLimit(options: Bundle?): Int {
            val maxDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
            val minDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
            val dp = maxOf(maxDp, minDp)
            return when {
                dp >= 210 -> 3
                dp >= 140 -> 2
                else -> 1
            }
        }

        private fun buildViews(context: Context, s: WidgetSchedule, limit: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_today)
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
            val shown = s.courses.take(limit.coerceAtLeast(1))
            shown.forEach { course ->
                val row = RemoteViews(context.packageName, R.layout.widget_course_row)
                row.setTextViewText(R.id.widget_course_time, course.time)
                row.setTextViewText(R.id.widget_course_name, course.name)
                row.setTextViewText(
                    R.id.widget_course_room,
                    listOf(course.whenLabel, course.room).filter { it.isNotBlank() }.joinToString(" · ")
                )
                row.setTextViewText(R.id.widget_course_detail, course.detail)
                row.setTextViewText(R.id.widget_course_flag, course.flag)
                row.setViewVisibility(
                    R.id.widget_course_detail,
                    if (course.detail.isBlank()) View.GONE else View.VISIBLE
                )
                row.setViewVisibility(
                    R.id.widget_course_flag,
                    if (course.flag.isBlank()) View.GONE else View.VISIBLE
                )
                if (course.ongoing) {
                    row.setInt(
                        R.id.widget_course_row,
                        "setBackgroundColor",
                        context.getColor(R.color.widget_now_bg)
                    )
                }
                views.addView(R.id.widget_courses, row)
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
