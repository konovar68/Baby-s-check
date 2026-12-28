package ru.babycheck

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.text.format.DateUtils
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val WIDGET_OPEN_ACTION = "ru.babycheck.widget.OPEN_DIARY"
internal const val WIDGET_KIND_EXTRA = "event_kind"
private const val START_SLEEP = "ru.babycheck.widget.START_SLEEP"
private const val START_LEFT = "ru.babycheck.widget.START_LEFT"
private const val START_RIGHT = "ru.babycheck.widget.START_RIGHT"
private const val FINISH = "ru.babycheck.widget.FINISH"

class FeedingWidget : DiaryWidgetProvider()
class SleepWidget : DiaryWidgetProvider()
class SleepTimerWidget : DiaryWidgetProvider()

abstract class DiaryWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        runWidgetTask(context) { refreshDiaryWidgets(it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in setOf(START_SLEEP, START_LEFT, START_RIGHT, FINISH)) {
            super.onReceive(context, intent)
            return
        }
        runWidgetTask(context) { app ->
            try {
                val store = app.diaryStore
                when (action) {
                    START_SLEEP -> store.startTimer(SLEEP, LEFT)
                    START_LEFT -> store.startTimer(BREASTFEEDING, LEFT)
                    START_RIGHT -> store.startTimer(BREASTFEEDING, RIGHT)
                    FINISH -> intent.data?.lastPathSegment?.let { store.finishTimer(it) }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("DiaryWidgets", "Could not update timer", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(app, R.string.widget_timer_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun runWidgetTask(context: Context, task: suspend (Context) -> Unit) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                task(app)
            } finally {
                pending.finish()
            }
        }
    }
}

private suspend fun EventDao.latestFeeding(now: Long): Event? {
    var offset = 0
    while (true) {
        val batch = feedingPage(now, offset)
        if (batch.isEmpty()) return null
        batch.firstOrNull { !it.refused }?.let { return it }
        offset += batch.size
    }
}

private val widgetUpdates = Mutex()

internal suspend fun refreshDiaryWidgets(context: Context) = withContext(Dispatchers.IO) {
    try {
        widgetUpdates.withLock {
            val manager = AppWidgetManager.getInstance(context)
            val feedingIds = manager.getAppWidgetIds(ComponentName(context, FeedingWidget::class.java))
            val sleepIds = manager.getAppWidgetIds(ComponentName(context, SleepWidget::class.java))
            val compactIds = manager.getAppWidgetIds(ComponentName(context, SleepTimerWidget::class.java))
            if (feedingIds.isEmpty() && sleepIds.isEmpty() && compactIds.isEmpty()) return@withLock

            val store = context.diaryStore
            val timer = store.timer.value
            val now = System.currentTimeMillis()
            if (feedingIds.isNotEmpty()) {
                val latest = if (timer == null) store.db.events().latestFeeding(now) else null
                manager.updateAppWidget(feedingIds, renderWidget(context, true, timer, latest, now))
            }
            if (compactIds.isNotEmpty()) {
                manager.updateAppWidget(compactIds, renderSleepTimer(context, timer, now))
            }
            if (sleepIds.isNotEmpty()) {
                val latest = if (timer == null) store.db.events().latestSleep(now) else null
                manager.updateAppWidget(sleepIds, renderWidget(context, false, timer, latest, now))
            }
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w("DiaryWidgets", "Could not render widgets", e)
    }
}

internal fun renderSleepTimer(context: Context, timer: DiaryTimer?, now: Long): RemoteViews {
    val provider = SleepTimerWidget::class.java
    val sleeping = timer?.kind == SLEEP
    val views = RemoteViews(context.packageName, R.layout.sleep_timer_widget)
    val action = when {
        timer == null -> R.string.widget_start_sleep to timerAction(context, provider, START_SLEEP)
        sleeping -> R.string.widget_stop to timerAction(context, provider, FINISH, timer.id)
        else -> R.string.widget_open to openDiary(context)
    }
    val title = when {
        timer == null -> R.string.widget_timer_title
        sleeping -> R.string.widget_sleep_active
        else -> R.string.widget_sleep_blocked
    }
    views.setTextViewText(R.id.widget_title, context.getString(title))
    views.setViewVisibility(R.id.widget_clock, if (sleeping) View.VISIBLE else View.GONE)
    val elapsed = if (timer != null && sleeping) (now - timer.start).coerceAtLeast(0L) else 0L
    views.setChronometer(R.id.widget_clock, SystemClock.elapsedRealtime() - elapsed, null, sleeping)
    views.setTextViewText(R.id.widget_action, context.getString(action.first))
    views.setOnClickPendingIntent(R.id.widget_action, action.second)
    return views
}

private fun renderWidget(context: Context, feeding: Boolean, timer: DiaryTimer?, latest: Event?, now: Long): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.diary_widget)
    val provider = if (feeding) FeedingWidget::class.java else SleepWidget::class.java
    val widgetKind = if (feeding) BREASTFEEDING else SLEEP
    val matchingTimer = timer?.takeIf { it.kind == widgetKind }
    val openDiary = openDiary(context)
    views.setTextViewText(R.id.widget_title, context.getString(if (feeding) R.string.widget_feeding else R.string.widget_sleep))
    views.setOnClickPendingIntent(R.id.widget_header, openDiary)

    val detail = when {
        matchingTimer != null && feeding -> context.getString(R.string.widget_breast_side, matchingTimer.side)
        matchingTimer != null -> context.getString(R.string.widget_sleep_active)
        timer != null -> context.getString(if (feeding) R.string.widget_feeding_blocked else R.string.widget_sleep_blocked)
        latest != null -> lastEntry(context, latest)
        else -> context.getString(if (feeding) R.string.widget_no_feedings else R.string.widget_no_sleep)
    }
    views.setTextViewText(R.id.widget_detail, detail)

    val hasBreastButtons = feeding && timer == null
    views.setViewVisibility(R.id.widget_breast_actions, if (hasBreastButtons) View.VISIBLE else View.GONE)
    views.setViewVisibility(R.id.widget_action, if (hasBreastButtons) View.GONE else View.VISIBLE)
    when {
        matchingTimer != null -> {
            val base = SystemClock.elapsedRealtime() - (now - matchingTimer.start).coerceAtLeast(0)
            views.setViewVisibility(R.id.widget_clock, View.VISIBLE)
            views.setChronometer(R.id.widget_clock, base, null, true)
            views.setTextViewText(R.id.widget_action, context.getString(R.string.widget_stop))
            views.setOnClickPendingIntent(R.id.widget_action, timerAction(context, provider, FINISH, matchingTimer.id))
        }
        timer != null -> {
            views.setTextViewText(R.id.widget_action, context.getString(R.string.widget_open))
            views.setOnClickPendingIntent(R.id.widget_action, openDiary)
        }
        feeding -> {
            views.setOnClickPendingIntent(R.id.widget_left, timerAction(context, provider, START_LEFT))
            views.setOnClickPendingIntent(R.id.widget_right, timerAction(context, provider, START_RIGHT))
        }
        else -> {
            views.setTextViewText(R.id.widget_action, context.getString(R.string.widget_start_sleep))
            views.setOnClickPendingIntent(R.id.widget_action, timerAction(context, provider, START_SLEEP))
        }
    }
    if (matchingTimer == null) {
        views.setViewVisibility(R.id.widget_clock, View.GONE)
        views.setChronometer(R.id.widget_clock, 0, null, false)
    }

    if (feeding) {
        views.setViewVisibility(R.id.widget_manual_feedings, View.VISIBLE)
        views.setOnClickPendingIntent(R.id.widget_formula, openDiary(context, FORMULA))
        views.setOnClickPendingIntent(R.id.widget_solids, openDiary(context, SOLIDS))
    } else {
        views.setViewVisibility(R.id.widget_manual_sleep, View.VISIBLE)
        views.setOnClickPendingIntent(R.id.widget_manual_sleep, openDiary(context, SLEEP))
    }
    return views
}

private fun lastEntry(context: Context, event: Event): String {
    val time = DateUtils.formatDateTime(context, if (event.kind == SLEEP) event.end ?: event.start else event.start,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME)
    if (event.kind == SLEEP) return context.getString(R.string.widget_woke_up, time)
    val label = if (event.kind == BREASTFEEDING) context.getString(R.string.widget_breast_side, event.detail) else event.kind
    return context.getString(R.string.widget_last_entry, label, time)
}

private fun openDiary(context: Context, kind: String? = null): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        action = WIDGET_OPEN_ACTION
        if (kind != null) {
            data = Uri.fromParts("babycheck", kind, null)
            putExtra(WIDGET_KIND_EXTRA, kind)
        }
    }
    return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
}

private fun timerAction(context: Context, provider: Class<out DiaryWidgetProvider>, action: String, timerId: String? = null): PendingIntent {
    val intent = Intent(context, provider).setAction(action)
    if (timerId != null) intent.data = Uri.Builder().scheme("babycheck").authority("timer").appendPath(timerId).build()
    return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
}
