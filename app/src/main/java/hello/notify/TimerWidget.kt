package hello.notify

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import android.util.Log

class TimerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            try {
                appWidgetManager.updateAppWidget(widgetId, buildViews(context))
            } catch (e: Exception) {
                Log.e("TimerWidget", "onUpdate error: ${e.message}")
            }
        }
    }

    companion object {
        fun formatHMS(ms: Long): String {
            val h = ms / 3_600_000L
            val m = (ms % 3_600_000L) / 60_000L
            val s = (ms % 60_000L) / 1_000L
            return "%02d:%02d:%02d".format(h, m, s)
        }

        fun pushUpdate(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(android.content.ComponentName(context, TimerWidget::class.java))
                ids.forEach { widgetId ->
                    manager.updateAppWidget(widgetId, buildViews(context))
                }
            } catch (e: Exception) {
                Log.e("TimerWidget", "pushUpdate error: ${e.message}")
            }
        }

        private fun buildViews(context: Context): RemoteViews {
            return try {
                val views = RemoteViews(context.packageName, R.layout.widget_timer)
                val t1 = GeofenceService.TimerBus.lastTimer1
                val t2 = GeofenceService.TimerBus.lastTimer2
                val inZone = GeofenceService.TimerBus.lastInZone
                val status = if (inZone) "ภายในโซน" else "นอกโซน"

                val need1 = (10 * 3_600_000L - t1).coerceAtLeast(0)
                val need2 = (8 * 3_600_000L - t2).coerceAtLeast(0)
                val remainToday = SpeechPhraseBank.remainingMinutesToday(context) * 60_000L

                val progress1 = ((t1.toFloat() / (10 * 3_600_000f)) * 100).toInt().coerceIn(0, 100)
                val progress2 = ((t2.toFloat() / (8 * 3_600_000f)) * 100).toInt().coerceIn(0, 100)

                views.setTextViewText(R.id.widget_status_icon, if (inZone) "\uD83D\uDFE2" else "\uD83D\uDD34")
                views.setTextViewText(R.id.widget_status, status)
                views.setTextViewText(R.id.widget_timer1, " ${formatHMS(t1)}")
                views.setTextViewText(R.id.widget_timer2, " ${formatHMS(t2)}")
                views.setTextViewText(R.id.widget_need1, "-${formatHMS(need1)}")
                views.setTextViewText(R.id.widget_need2, "-${formatHMS(need2)}")
                views.setProgressBar(R.id.widget_progress1, 100, progress1, false)
                views.setProgressBar(R.id.widget_progress2, 100, progress2, false)
                views.setTextViewText(R.id.widget_dayleft,
                    "\u23F1\uFE0F \u0E40\u0E2B\u0E25\u0E37\u0E2D ${formatHMS(remainToday)}")
                views
            } catch (e: Exception) {
                Log.e("TimerWidget", "buildViews error: ${e.message}")
                RemoteViews(context.packageName, R.layout.widget_timer)
            }
        }
    }
}
