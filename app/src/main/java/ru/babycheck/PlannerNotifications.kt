package ru.babycheck

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

internal const val PLANNER_ALARM_ACTION = "ru.babycheck.planner.ALARM"
internal const val PLANNER_OPEN_ACTION = "ru.babycheck.planner.OPEN"
internal const val PLANNER_DAY_EXTRA = "planner_day"
private const val PLANNER_NOTIFICATION_ID = 55
private const val DELIVERED = "delivered"

internal val Context.plannerNotifications: PlannerNotifications
    get() = (applicationContext as DiaryApplication).planner

internal class PlannerNotifications(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val prefs = context.getSharedPreferences("planner-reminders", Context.MODE_PRIVATE)
    private val lock = Mutex()

    suspend fun changed(id: String) {
        notifications.cancel(id, PLANNER_NOTIFICATION_ID)
        refresh()
    }

    suspend fun refresh(deliver: Boolean = false) {
        try {
            lock.withLock {
                val alarm = PendingIntent.getBroadcast(
                    context, PLANNER_NOTIFICATION_ID,
                    Intent(context, ReminderReceiver::class.java).setAction(PLANNER_ALARM_ACTION),
                    PendingIntent.FLAG_IMMUTABLE,
                )
                alarms.cancel(alarm)
                val zone = ZoneId.systemDefault()
                val day = Instant.now().atZone(zone).toLocalDate().toString()
                val records = context.diaryStore.db.care().upcomingReminders(day)
                val now = Instant.now()
                val schedules = plannerReminders(records, now, zone)
                val previous = prefs.getStringSet(DELIVERED, emptySet()).orEmpty()
                val delivered = previous.intersect(schedules.mapTo(HashSet(), PlannerReminder::key)).toMutableSet()
                if (schedules.isNotEmpty()) {
                    val reminders = context.diaryReminders
                    reminders.ensureChannel()
                    if (reminders.canNotify()) {
                        val quiet = reminders.settings.value.quiet
                        val pending = schedules.filter { it.key !in delivered }
                        if (deliver) pending.filter { plannerAlarmTime(it, now, zone, quiet) == now }.forEach { reminder ->
                            show(reminder.item)
                            delivered.add(reminder.key)
                        }
                        val next = pending.asSequence().filter { it.key !in delivered }
                            .mapNotNull { plannerAlarmTime(it, now, zone, quiet) }.minOrNull()
                        if (next != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), alarm)
                    }
                }
                if (previous != delivered) prefs.edit().putStringSet(DELIVERED, delivered).apply()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Log.w("PlannerNotifications", "Could not update planner reminders")
        }
    }

    @SuppressLint("MissingPermission")
    private fun show(item: CareItem) {
        val openPlanner = Intent(context, MainActivity::class.java).setAction(PLANNER_OPEN_ACTION)
            .setData(Uri.Builder().scheme("babycheck").authority("planner").appendPath(item.id).build())
            .putExtra(PLANNER_DAY_EXTRA, item.day)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val content = PendingIntent.getActivity(context, 0, openPlanner, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notifications.notify(item.id, PLANNER_NOTIFICATION_ID, Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(item.title)
            .setContentText("${item.time} · Дело в планере")
            .setContentIntent(content)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build())
    }
}
