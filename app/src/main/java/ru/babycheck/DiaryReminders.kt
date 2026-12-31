package ru.babycheck

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal const val MEAL_EXTRA = "ru.babycheck.MEAL"
internal const val CHANNEL_ID = "care-reminders"
private const val ALARM_ACTION = "ru.babycheck.reminders.ALARM"
private const val SNOOZE_ACTION = "ru.babycheck.reminders.SNOOZE"
private const val WAKE_ACTION = "ru.babycheck.reminders.WAKE"
private const val KIND_EXTRA = "reminder_kind"
private const val SNOOZE_MINUTES = 15L

internal data class ReminderSettings(val daily: Map<ReminderKind, DailyReminder>, val quiet: QuietHours, val wake: WakeSettings)

internal val Context.diaryReminders: DiaryReminders
    get() = (applicationContext as DiaryApplication).reminders

internal class DiaryReminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("care-reminders", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wakeMutex = Mutex()
    private val current = MutableStateFlow(readSettings())
    val settings = current.asStateFlow()

    private fun readSettings() = ReminderSettings(
        daily = ReminderKind.entries.associateWith { kind ->
            DailyReminder(prefs.getBoolean("${kind.name}.enabled", false), readTime("${kind.name}.time", kind.defaultTime),
                kind.meal != null && prefs.getBoolean("${kind.name}.early", true))
        },
        quiet = QuietHours(
            enabled = prefs.getBoolean("quiet.enabled", false),
            start = readTime("quiet.start", LocalTime.of(22, 0)),
            end = readTime("quiet.end", LocalTime.of(7, 0)),
        ),
        wake = WakeSettings(
            notify = prefs.getBoolean("wake.enabled", false),
            intervalMinutes = prefs.getInt("wake.interval", 0).takeIf { it in 15..480 },
        ),
    )

    private fun readTime(key: String, default: LocalTime): LocalTime {
        val minute = prefs.getInt(key, default.toSecondOfDay() / 60)
        return if (minute in 0 until 24 * 60) LocalTime.ofSecondOfDay(minute * 60L) else default
    }

    private fun due(kind: ReminderKind, key: String): Instant? = prefs.getLong("${kind.name}.$key", 0L)
        .takeIf { it > 0L }?.let(Instant::ofEpochMilli)

    fun updateReminder(kind: ReminderKind, reminder: DailyReminder) {
        if (current.value.daily.getValue(kind) == reminder) return
        val now = Instant.now()
        prefs.edit()
            .putBoolean("${kind.name}.enabled", reminder.enabled)
            .putInt("${kind.name}.time", reminder.time.toSecondOfDay() / 60)
            .putBoolean("${kind.name}.early", reminder.early)
            .remove("${kind.name}.snooze")
            .setDailyDue(kind, reminder, now)
            .apply()
        current.value = readSettings()
        if (reminder.enabled) ensureChannel()
        notifications.cancel(notificationId(kind))
        arm(kind, now)
    }

    fun updateQuietHours(quiet: QuietHours) {
        prefs.edit().putBoolean("quiet.enabled", quiet.enabled)
            .putInt("quiet.start", quiet.start.toSecondOfDay() / 60)
            .putInt("quiet.end", quiet.end.toSecondOfDay() / 60).apply()
        current.value = readSettings()
        val now = Instant.now()
        ReminderKind.entries.forEach { arm(it, now) }
        worker.launch {
            refreshWakeAlarm()
            context.plannerNotifications.refresh()
        }
    }

    fun updateWakeSettings(wake: WakeSettings) {
        prefs.edit().putBoolean("wake.enabled", wake.notify).putInt("wake.interval", wake.intervalMinutes ?: 0).apply()
        current.value = readSettings()
        if (wake.notify) ensureChannel() else notifications.cancel(49)
        worker.launch { refreshWakeAlarm() }
    }

    fun rescheduleWake() { worker.launch { refreshWakeAlarm() } }

    suspend fun refreshWakeAlarm(deliver: Boolean = false) {
        try {
            wakeMutex.withLock {
                val config = current.value
                val pending = PendingIntent.getBroadcast(
                    context, 49, Intent(context, ReminderReceiver::class.java).setAction(WAKE_ACTION),
                    PendingIntent.FLAG_IMMUTABLE,
                )
                alarms.cancel(pending)
                if (!config.wake.notify) return@withLock
                val store = context.diaryStore
                val events = store.db.events().recentSleep(wakeHistoryStart(System.currentTimeMillis(), ZoneId.systemDefault()))
                if (config.wake != current.value.wake || config.quiet != current.value.quiet) return@withLock
                val now = System.currentTimeMillis()
                val sleeping = store.timer.value?.kind == SLEEP
                if (sleeping) notifications.cancel(49)
                val prediction = predictWake(events, now, sleeping, config.wake, bounds = store::dayBounds)
                val wake = prediction.wake ?: return@withLock
                if (prefs.getLong("wake.last-notified", Long.MIN_VALUE) == wake) return@withLock
                val at = wakeAlarmTime(prediction, now, ZoneId.systemDefault(), config.quiet) ?: return@withLock
                if (deliver && at == now) {
                    if (showWakeNotification()) prefs.edit().putLong("wake.last-notified", wake).apply()
                } else {
                    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Log.w("DiaryReminders", "Could not update wake reminder")
        }
    }

    fun restoreAlarms(clockChanged: Boolean = false) {
        val now = Instant.now()
        ReminderKind.entries.forEach { kind ->
            val reminder = current.value.daily.getValue(kind)
            if (reminder.enabled && (clockChanged || due(kind, "due") == null)) {
                prefs.edit().setDailyDue(kind, reminder, now).apply()
            }
            arm(kind, now)
        }
    }

    private fun SharedPreferences.Editor.setDailyDue(kind: ReminderKind, reminder: DailyReminder, now: Instant): SharedPreferences.Editor {
        val key = "${kind.name}.due"
        return if (reminder.enabled) {
            val next = reminder.nextNotice(now, ZoneId.systemDefault())
            putLong(key, next.toEpochMilli())
        } else {
            remove(key)
        }
    }

    internal fun onAlarm(kind: ReminderKind): Instant? {
        val now = Instant.now()
        val daily = due(kind, "due")
        val snoozed = due(kind, "snooze")
        val zone = ZoneId.systemDefault()
        val wake = reminderWakeTime(daily, snoozed, now, zone, current.value.quiet)
        val reminder = current.value.daily.getValue(kind)
        if (!reminder.enabled || wake == null || wake > now) {
            arm(kind, now)
            return null
        }
        val update = prefs.edit()
        if (daily != null && daily <= now) update.setDailyDue(kind, reminder, now)
        if (snoozed != null && snoozed <= now) update.remove("${kind.name}.snooze")
        update.apply()
        arm(kind, now)
        if (kind.meal != null) return daily?.plusSeconds(reminder.leadSeconds)
        showNotification(kind)
        return null
    }

    suspend fun deliverMeal(kind: ReminderKind, target: Instant) {
        val meal = kind.meal ?: return
        val zone = ZoneId.systemDefault()
        val dayStart = target.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val store = context.diaryStore
        val events = store.db.events().mealEntries(dayStart, System.currentTimeMillis())
        val now = Instant.now()
        if (!current.value.daily.getValue(kind).enabled || current.value.quiet.endOfQuietPeriod(now, zone) != null) return
        if (!shouldNotifyMeal(meal, target, now, zone, store.timer.value?.kind == SLEEP, events)) return
        val time = target.atZone(zone).toLocalTime().withSecond(0).withNano(0)
        val remaining = (target.epochSecond - now.epochSecond + 59) / 60
        val message = if (remaining > 0) "Через $remaining мин, в $time. Можно подготовиться."
            else "По плану в $time. Предложите еду, если малыш готов."
        showNotification(kind, message)
    }

    internal fun snooze(kind: ReminderKind) {
        notifications.cancel(notificationId(kind))
        if (!current.value.daily.getValue(kind).enabled) return
        val now = Instant.now()
        val postponed = now.plus(SNOOZE_MINUTES, ChronoUnit.MINUTES)
        prefs.edit().putLong("${kind.name}.snooze", postponed.toEpochMilli()).apply()
        arm(kind, now)
    }

    fun canNotify(): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun arm(kind: ReminderKind, now: Instant) {
        val whenDue = if (current.value.daily.getValue(kind).enabled) {
            reminderWakeTime(due(kind, "due"), due(kind, "snooze"), now, ZoneId.systemDefault(), current.value.quiet)
        } else null
        val action = receiverIntent(kind, ALARM_ACTION)
        if (whenDue == null) alarms.cancel(action)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenDue.toEpochMilli(), action)
    }

    internal fun ensureChannel() {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Напоминания", NotificationManager.IMPORTANCE_DEFAULT))
    }

    @SuppressLint("MissingPermission")
    private fun showWakeNotification(): Boolean {
        ensureChannel()
        if (!canNotify()) return false
        val openDiary = Intent(context, MainActivity::class.java).setAction(WIDGET_OPEN_ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val content = PendingIntent.getActivity(context, 0, openDiary, PendingIntent.FLAG_IMMUTABLE)
        notifications.notify(49, Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle("Скоро время сна")
            .setContentText("По вашему плану пора готовиться ко сну.")
            .setContentIntent(content)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build())
        return true
    }

    @SuppressLint("MissingPermission")
    private fun showNotification(kind: ReminderKind, message: String = "Откройте дневник, чтобы добавить запись.") {
        ensureChannel()
        if (!canNotify()) return
        val openDiary = Intent(context, MainActivity::class.java).setAction(WIDGET_OPEN_ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        kind.meal?.let { openDiary.putExtra(WIDGET_KIND_EXTRA, SOLIDS).putExtra(MEAL_EXTRA, it.name) }
        val content = PendingIntent.getActivity(context, notificationId(kind), openDiary,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(kind.title)
            .setContentText(message)
            .setContentIntent(content)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
        if (kind.meal == null) {
            notification.addAction(Notification.Action.Builder(null, "Отложить на $SNOOZE_MINUTES мин", receiverIntent(kind, SNOOZE_ACTION)).build())
        } else notification.setTimeoutAfter(60 * 60_000L)
        notifications.notify(notificationId(kind), notification.build())
    }

    private fun notificationId(kind: ReminderKind) = 40 + kind.ordinal

    private fun receiverIntent(kind: ReminderKind, action: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(KIND_EXTRA, kind.name)
        return PendingIntent.getBroadcast(context, kind.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = context.diaryReminders
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, WAKE_ACTION, PLANNER_ALARM_ACTION -> {
                val restore = intent.action != WAKE_ACTION && intent.action != PLANNER_ALARM_ACTION
                if (restore) reminders.restoreAlarms(
                    clockChanged = intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED,
                )
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        if (restore || intent.action == WAKE_ACTION) reminders.refreshWakeAlarm(deliver = intent.action == WAKE_ACTION)
                        if (restore || intent.action == PLANNER_ALARM_ACTION) {
                            context.plannerNotifications.refresh(deliver = intent.action == PLANNER_ALARM_ACTION)
                        }
                    } finally { pending.finish() }
                }
            }
            ALARM_ACTION, SNOOZE_ACTION -> {
                val kind = ReminderKind.entries.firstOrNull { it.name == intent.getStringExtra(KIND_EXTRA) } ?: return
                if (intent.action == SNOOZE_ACTION) {
                    if (kind.meal == null) reminders.snooze(kind)
                    return
                }
                val target = reminders.onAlarm(kind) ?: return
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        reminders.deliverMeal(kind, target)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        Log.w("DiaryReminders", "Could not check meal reminder")
                    } finally { pending.finish() }
                }
            }
        }
    }
}
