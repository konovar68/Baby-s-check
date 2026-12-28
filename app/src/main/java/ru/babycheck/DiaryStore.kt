package ru.babycheck

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

internal const val SLEEP = "Сон"
internal const val BREASTFEEDING = "Грудное кормление"
internal const val FORMULA = "Смесь"
internal const val SOLIDS = "Прикорм"
internal const val DIAPER = "Подгузник"
internal const val DIAPER_STOOL = "Стул"
internal const val DIAPER_MIXED = "Смешанный"
internal const val STOOL_LABEL = "Какательные дела"
internal val diaperTypes = listOf("Мочеиспускание", DIAPER_STOOL, DIAPER_MIXED)
internal fun diaperTypeLabel(type: String) = if (type == DIAPER_STOOL) STOOL_LABEL else type
internal const val LEFT = "Левая"
internal const val RIGHT = "Правая"
internal val feedingKinds = setOf(BREASTFEEDING, FORMULA, SOLIDS)

class DiaryApplication : Application() {
    internal val store by lazy { DiaryStore(this) }
    internal val reminders by lazy { DiaryReminders(this) }
    internal val planner by lazy { PlannerNotifications(this) }
}

internal val Context.diaryStore: DiaryStore
    get() = (applicationContext as DiaryApplication).store

internal data class DiaryTimer(val id: String, val kind: String, val start: Long, val side: String)

internal class DiaryStore(private val context: Context) {
    val db = Room.databaseBuilder(context, DiaryDb::class.java, "diary.db")
        .addMigrations(addCareItems, addMedicines, addPlannerRemindersAndWellbeing, addFoodObservations, addMedicalHistory).build()
    val prefs = context.getSharedPreferences("baby", Context.MODE_PRIVATE)

    private val boundsVersion = MutableStateFlow(0)
    val dayChanges = boundsVersion.asStateFlow()

    fun dayBounds(day: java.time.LocalDate) = DayBounds(
        prefs.getLong("daytime.$day.rise", -1L).takeIf { it >= 0 },
        prefs.getLong("daytime.$day.bed", -1L).takeIf { it >= 0 },
    )

    fun dayBoundsChanged() {
        boundsVersion.value++
        context.diaryReminders.rescheduleWake()
    }

    private val timerMutex = Mutex()
    private val active = MutableStateFlow(readTimer())
    val timer = active.asStateFlow()

    private fun readTimer(): DiaryTimer? {
        val start = prefs.getLong("timerStart", 0)
        if (start == 0L) return null
        val kind = prefs.getString("timerKind", SLEEP) ?: SLEEP
        val side = prefs.getString("timerSide", LEFT) ?: LEFT
        val id = prefs.getString("timerId", null)
            ?: UUID.nameUUIDFromBytes("$start/$kind/$side".toByteArray()).toString()
        return DiaryTimer(id, kind, start, side)
    }

    @SuppressLint("ApplySharedPref")
    suspend fun startTimer(kind: String, side: String) = changeTimer {
        if (active.value != null) return@changeTimer
        val newTimer = DiaryTimer(UUID.randomUUID().toString(), kind, System.currentTimeMillis(), side)
        check(prefs.edit().putLong("timerStart", newTimer.start)
            .putString("timerKind", newTimer.kind).putString("timerSide", newTimer.side)
            .putString("timerId", newTimer.id).commit()) { "Не удалось записать начало таймера" }
        active.value = newTimer
    }

    @SuppressLint("ApplySharedPref")
    suspend fun finishTimer(id: String) = changeTimer {
        val current = active.value ?: return@changeTimer
        if (current.id != id) return@changeTimer
        // A retry after saving the event uses the same ID and preserves the original end time.
        db.events().putTimer(Event(current.id, current.kind, current.start,
            end = System.currentTimeMillis().coerceAtLeast(current.start),
            detail = if (current.kind == BREASTFEEDING) current.side else ""))
        check(prefs.edit().remove("timerStart").remove("timerId").commit()) { "Не удалось сбросить таймер" }
        active.value = null
    }

    private suspend fun changeTimer(change: suspend () -> Unit) = withContext(Dispatchers.IO + NonCancellable) {
        // Finish a requested change and refresh the launcher even if the activity is recreated.
        try {
            timerMutex.withLock { change() }
        } finally {
            refreshDiaryOutputs()
        }
    }

    suspend fun refreshDiaryOutputs() {
        context.diaryReminders.refreshWakeAlarm()
        refreshDiaryWidgets(context)
    }
}
