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
internal const val WALK = "Прогулка"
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
internal val timedKinds = setOf(SLEEP, BREASTFEEDING, WALK)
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

    private val sessions = TimerSessions(::readTimer, ::writeTimer, { db.events().putTimer(it) })
    val timer = sessions.timer
    val walk = sessions.walk

    // Keep the original timer keys for the sleep/feeding widgets and existing installs.
    private fun readTimer(prefix: String): DiaryTimer? {
        val start = prefs.getLong("${prefix}Start", 0)
        if (start == 0L) return null
        val kind = if (prefix == "walk") WALK else prefs.getString("timerKind", SLEEP) ?: SLEEP
        val side = if (kind == WALK) "" else prefs.getString("timerSide", LEFT) ?: LEFT
        val id = prefs.getString("${prefix}Id", null)
            ?: UUID.nameUUIDFromBytes("$start/$kind/$side".toByteArray()).toString()
        return DiaryTimer(id, kind, start, side)
    }

    @SuppressLint("ApplySharedPref")
    private fun writeTimer(prefix: String, current: DiaryTimer?) {
        val update = prefs.edit()
        if (current == null) {
            update.remove("${prefix}Start").remove("${prefix}Id")
        } else {
            update.putLong("${prefix}Start", current.start).putString("${prefix}Id", current.id)
            if (current.kind != WALK) update.putString("timerKind", current.kind).putString("timerSide", current.side)
        }
        check(update.commit()) { "Не удалось обновить таймер" }
    }

    suspend fun startTimer(kind: String, side: String) = changeTimer { sessions.start(kind, side) }

    suspend fun finishTimer(id: String) = changeTimer { sessions.finish(id) }

    private suspend fun changeTimer(change: suspend () -> Unit) = withContext(Dispatchers.IO + NonCancellable) {
        // Finish a requested change and refresh the launcher even if the activity is recreated.
        try {
            change()
        } finally {
            refreshDiaryOutputs()
        }
    }

    suspend fun refreshDiaryOutputs() {
        context.diaryReminders.refreshWakeAlarm()
        refreshDiaryWidgets(context)
    }
}

// Walking can overlap either kind of care. Sleep and breastfeeding still share one timer.
internal class TimerSessions(
    read: (String) -> DiaryTimer?,
    private val write: (String, DiaryTimer?) -> Unit,
    private val save: suspend (Event) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private inner class Slot(val key: String, val state: MutableStateFlow<DiaryTimer?>) {
        fun set(value: DiaryTimer?) {
            write(key, value)
            state.value = value
        }
    }

    private val care = Slot("timer", MutableStateFlow(read("timer")))
    private val outing = Slot("walk", MutableStateFlow(read("walk")))
    val timer = care.state.asStateFlow()
    val walk = outing.state.asStateFlow()

    suspend fun start(kind: String, side: String) = mutex.withLock {
        require(kind in timedKinds)
        val slot = if (kind == WALK) outing else care
        if (slot.state.value != null) return@withLock
        slot.set(DiaryTimer(UUID.randomUUID().toString(), kind, clock(), if (kind == WALK) "" else side))
    }

    suspend fun finish(id: String) = mutex.withLock {
        val slot = if (walk.value?.id == id) outing else care
        val current = slot.state.value?.takeIf { it.id == id } ?: return@withLock
        // Room ignores a retry with this ID if a previous save was interrupted before clearing the slot.
        save(Event(current.id, current.kind, current.start, end = clock().coerceAtLeast(current.start),
            detail = if (current.kind == BREASTFEEDING) current.side else ""))
        slot.set(null)
    }
}
