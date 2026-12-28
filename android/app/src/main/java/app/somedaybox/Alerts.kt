package app.somedaybox

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import app.somedaybox.core.Alert
import app.somedaybox.core.Box
import app.somedaybox.core.Item
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Deadline reminders, gentle nudges, the evening check-in and the lock screen mic.
 * The phone is only ever asked to wake for the next one, which then asks for the one after.
 */
object Alerts {
    private const val DUE = "due"
    private const val NUDGE = "nudge"
    private const val EVENING = "evening"
    private const val MIC = "mic"
    const val RECORD = "record"
    private const val SHOWN = "shownUntil"
    private const val MIC_ID = 1
    private const val EVENING_ID = 2

    fun makeChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(listOf(
            NotificationChannel(DUE, "Deadlines", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(NUDGE, "Gentle nudges", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(EVENING, "Evening check-in", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(MIC, "Lock screen mic", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        ))
    }

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Shows whatever came due since last time. Things missed by more than half a day are left out. */
    fun showDue(context: Context, box: Box) {
        val now = LocalDateTime.now()
        val prefs = context.someday.prefs
        val last = prefs.getString(SHOWN, null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        prefs.edit { putString(SHOWN, now.toString()) }
        if (last == null || last >= now) return
        for (alert in box.alerts(maxOf(last, now.minusHours(12)))) if (alert.date <= now) show(context, alert)
    }

    fun schedule(context: Context, box: Box) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val wake = PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarms.cancel(wake)
        val next = box.alerts(LocalDateTime.now()).firstOrNull() ?: return
        val at = next.date.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
    }

    private fun show(context: Context, alert: Alert) {
        when (alert) {
            is Alert.Due -> post(context, alert.item.id, 0, item(context, alert.item, alert.text, DUE)
                .addAction(0, "Done", action(context, "done", alert.item.id))
                .addAction(0, "In an hour", action(context, "hour", alert.item.id))
                .addAction(0, "Tomorrow", action(context, "tomorrow", alert.item.id)))
            is Alert.Nudge -> nudge(context, alert.item)
            is Alert.Evening -> {
                val n = alert.items.size
                val text = alert.items.take(3).joinToString(", ") { it.text } + (if (n > 3) " and ${n - 3} more" else "") + ". Tap and say what you did."
                post(context, null, EVENING_ID, builder(context, EVENING, if (n == 1) "1 thing left today. How did it go?" else "$n things left today. How did it go?", text)
                    .setContentIntent(record(context)))
            }
        }
    }

    fun nudge(context: Context, item: Item) = post(context, item.id, 0, item(context, item, "No rush. Feel like it today?", NUDGE)
        .addAction(0, "Do today", action(context, "today", item.id))
        .addAction(0, "Not now", action(context, "later", item.id))
        .addAction(0, "Let it go", action(context, "drop", item.id)))

    /** A quiet notification that stays put, so the mic is one tap away on the lock screen. */
    fun showMic(context: Context) {
        if (!context.someday.prefs.getBoolean("lockMic", false)) return NotificationManagerCompat.from(context).cancel(MIC_ID)
        val mic = builder(context, MIC, "What's on your mind?", "Tap to record a thought")
            .setContentIntent(record(context)).setOngoing(true).setAutoCancel(false).setShowWhen(false).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        // Android 11 and older ask for the PIN before opening a tapped notification, but not before running a button inside it.
        if (Build.VERSION.SDK_INT < 31) {
            val view = RemoteViews(context.packageName, R.layout.mic)
            view.setOnClickPendingIntent(R.id.mic, action(context, RECORD, ""))
            mic.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomContentView(view)
        }
        post(context, null, MIC_ID, mic)
    }

    fun record(context: Context): PendingIntent = PendingIntent.getActivity(context, 1, RecordActivity.intent(context), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun item(context: Context, item: Item, text: String, channel: String) = builder(context, channel, item.text, text)
        .setContentIntent(PendingIntent.getActivity(context, item.id.hashCode(), MainActivity.open(context, item.id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))

    private fun builder(context: Context, channel: String, title: String, text: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_box).setColor(0xFF7A2A5C.toInt()).setContentTitle(title).setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true)
        .setPriority(if (channel == DUE) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)

    fun action(context: Context, name: String, id: String): PendingIntent = PendingIntent.getBroadcast(context, (name + id).hashCode(),
        Intent(context, ActionReceiver::class.java).setAction(name).putExtra("item", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun post(context: Context, tag: String?, id: Int, builder: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        NotificationManagerCompat.from(context).notify(tag, id, builder.build())
    }

    fun clear(context: Context, item: String) = NotificationManagerCompat.from(context).cancel(item, 0)
}

/** Woken for the next reminder, and after a restart or a change of clock. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.someday.store.refresh() // shows what's due, then asks for the next one
        Alerts.showMic(context)
    }
}

/** Buttons on notifications and ticks in the widget. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Alerts.RECORD) return context.startActivity(RecordActivity.intent(context))
        val id = intent.getStringExtra("item") ?: return
        val store = context.someday.store
        when (intent.action) {
            "done" -> store.finish(id)
            "hour" -> store.remindAgain(id)
            "tomorrow" -> store.toTomorrow(id)
            "today" -> store.setToday(id, true)
            "drop" -> store.remove(setOf(id))
        }
        Alerts.clear(context, id)
    }
}
