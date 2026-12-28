package app.somedaybox

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.somedaybox.core.DueText
import app.somedaybox.core.Kind
import app.somedaybox.ui.icon
import app.somedaybox.ui.pastel

/** The Up next widget on the home screen. */
class UpNextWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { draw(context, manager, it) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = draw(context, manager, id)

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            manager.getAppWidgetIds(ComponentName(context, UpNextWidget::class.java)).forEach { draw(context, manager, it) }
        }

        private fun draw(context: Context, manager: AppWidgetManager, id: Int) {
            val store = context.someday.store
            val tall = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            val rows = if (tall == 0) 3 else ((tall - 66) / 38).coerceIn(1, 8)
            val items = store.today + store.comingUp + store.someday
            val open = PendingIntent.getActivity(context, 3, MainActivity.open(context, null), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val view = RemoteViews(context.packageName, R.layout.widget)
            view.setOnClickPendingIntent(R.id.widget, open)
            view.setOnClickPendingIntent(R.id.box, Alerts.record(context))
            view.setViewVisibility(R.id.empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            view.removeAllViews(R.id.rows)
            for (item in items.take(rows)) {
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                val kind = item.kind ?: Kind.idea
                row.setImageViewResource(R.id.icon, kind.icon)
                row.setInt(R.id.icon, "setColorFilter", kind.pastel.toInt())
                row.setInt(R.id.back, "setColorFilter", kind.pastel.toInt())
                row.setInt(R.id.back, "setImageAlpha", 51)
                row.setTextViewText(R.id.title, item.text)
                row.setTextViewText(R.id.due, item.due?.let { DueText.short(it, item.hasTime) } ?: "")
                row.setContentDescription(R.id.tick, "Finish ${item.text}")
                row.setOnClickPendingIntent(R.id.tick, Alerts.action(context, "done", item.id))
                view.addView(R.id.rows, row)
            }
            manager.updateAppWidget(id, view)
        }
    }
}
