package ru.babycheck

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.crypto.BadPaddingException

private val stamp = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
internal fun diaryDate(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
internal fun diaryTimestamp(ms: Long): String = diaryDate(ms).format(stamp)
internal fun diaryDuration(ms: Long): String {
    val minutes = ms.coerceAtLeast(0) / 60_000
    return if (minutes < 60) "$minutes мин" else "${minutes / 60} ч ${minutes % 60} мин"
}

class MainActivity : ComponentActivity() {
    private var widgetRequest by mutableStateOf<WidgetRequest?>(null)
    private val transferDraft by viewModels<TransferDraft>()
    private val medicalDraft by viewModels<MedicalDraft>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lightBars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
        diaryReminders.restoreAlarms()
        lifecycleScope.launch { diaryReminders.refreshWakeAlarm() }
        if (savedInstanceState == null) readOpenRequest(intent)
        setContent {
            BabyDiaryTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Diary(diaryStore, transferDraft, medicalDraft, widgetRequest, minimize = { moveTaskToBack(true) }) {
                        widgetRequest = null
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenRequest(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { plannerNotifications.refresh() }
    }

    private fun readOpenRequest(intent: Intent) {
        when (intent.action) {
            WIDGET_OPEN_ACTION -> {
                val kind = intent.getStringExtra(WIDGET_KIND_EXTRA)?.takeIf { it in listOf(SLEEP, FORMULA, SOLIDS) }
                val meal = Meal.entries.firstOrNull { it.name == intent.getStringExtra(MEAL_EXTRA) }
                widgetRequest = WidgetRequest(kind, meal = meal)
            }
            PLANNER_OPEN_ACTION -> {
                val day = intent.getStringExtra(PLANNER_DAY_EXTRA)?.let {
                    runCatching { LocalDate.parse(it) }.getOrNull()
                }?.takeIf { it.year in 1..9999 }
                if (day != null) widgetRequest = WidgetRequest(null, day.toString())
            }
        }
    }
}

private class WidgetRequest(val kind: String?, val plannerDay: String? = null, val meal: Meal? = null)

@android.annotation.SuppressLint("ApplySharedPref")
@Composable
private fun Diary(
    store: DiaryStore,
    draft: TransferDraft,
    medicalDraft: MedicalDraft,
    widgetRequest: WidgetRequest?,
    minimize: () -> Unit,
    clearWidgetRequest: () -> Unit,
) {
    val context = LocalContext.current
    val db = store.db
    val prefs = store.prefs
    var profile by remember { mutableStateOf(prefs.readProfile()) }
    val eventFlow = remember(db) { db.events().observe() }
    val loadedEvents by eventFlow.collectAsState(initial = null)
    val all = loadedEvents.orEmpty()
    val careFlow = remember(db) { db.care().observe() }
    val loadedCare by careFlow.collectAsState(initial = null)
    val careItems = loadedCare.orEmpty()
    val medicineFlow = remember(db) { db.medicines().observe() }
    val loadedMedicines by medicineFlow.collectAsState(initial = null)
    val medicines = loadedMedicines.orEmpty()
    val medicalFlow = remember(db) { db.medical().observe() }
    val loadedMedical by medicalFlow.collectAsState(initial = null)
    val medicalRecords = loadedMedical.orEmpty()
    val scope = rememberCoroutineScope()
    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var tab by rememberSaveable { mutableStateOf(DiaryScreen.TODAY) }
    var openPlannerDay by rememberSaveable { mutableStateOf<String?>(null) }
    var diaryKind by rememberSaveable { mutableStateOf<String?>(null) }
    var showHistorySearch by rememberSaveable { mutableStateOf(false) }
    var showStoolCalendar by rememberSaveable { mutableStateOf(false) }
    var showFeedingTypes by rememberSaveable { mutableStateOf(false) }
    var showReminders by rememberSaveable { mutableStateOf(false) }
    var showReportPeriod by rememberSaveable { mutableStateOf(false) }
    var pendingReport by rememberSaveable { mutableStateOf<ReportPeriod?>(null) }
    var quickTimedKind by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<Event?>(null) }
    var editorKind by remember { mutableStateOf(SLEEP) }
    var editorMeal by remember { mutableStateOf<Meal?>(null) }
    var editorDetail by remember { mutableStateOf("") }
    var editorDay by remember { mutableStateOf(day) }
    var editorVersion by remember { mutableIntStateOf(0) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Event?>(null) }
    var showProfile by remember { mutableStateOf(false) }
    var update by rememberSaveable { mutableStateOf(false) }
    var customFoods by remember(prefs) {
        mutableStateOf(customFoodNames(prefs.getStringSet("customFoods", emptySet()).orEmpty()))
    }
    fun saveCustomFoods(names: List<String>) {
        customFoods = customFoodNames(names)
        prefs.edit().putStringSet("customFoods", customFoods.toSet()).apply()
    }
    var lastImport by remember(prefs) { mutableStateOf(prefs.getString(IMPORT_RECEIPT, null)) }
    var restoreProfile by rememberSaveable { mutableStateOf(false) }
    var showBackupPassword by rememberSaveable { mutableStateOf(false) }
    var backupPasswordError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val today by remember { derivedStateOf { diaryDate(now).toLocalDate() } }
    val activeTimer by store.timer.collectAsState()
    val activeWalk by store.walk.collectAsState()
    val reminderSettings by context.diaryReminders.settings.collectAsState()
    var timerKind by remember { mutableStateOf(prefs.getString("timerKind", SLEEP) ?: SLEEP) }
    var timerSide by remember { mutableStateOf(prefs.getString("timerSide", LEFT) ?: LEFT) }
    var error by remember { mutableStateOf<String?>(null) }
    val backNavigation = remember { DiaryBackNavigation() }
    var backHint by remember { mutableStateOf<Toast?>(null) }
    fun cancelBackHint() {
        backHint?.cancel()
        backHint = null
    }
    fun resetBackNavigation() {
        backNavigation.reset()
        cancelBackHint()
    }
    fun selectScreen(screen: DiaryScreen) {
        resetBackNavigation()
        tab = screen
    }
    LifecycleStartEffect(Unit) {
        now = System.currentTimeMillis()
        onStopOrDispose { resetBackNavigation() }
    }
    fun openProfileEditor() {
        resetBackNavigation()
        showProfile = true
    }
    fun saveCareItem(item: CareItem) {
        scope.launch {
            try {
                db.care().put(item)
                if (item.kind == CARE_APPOINTMENT) context.plannerNotifications.changed(item.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Не удалось сохранить запись"
            }
        }
    }
    fun deleteCareItem(item: CareItem) {
        scope.launch {
            try {
                db.care().delete(item.id)
                if (item.kind == CARE_APPOINTMENT) context.plannerNotifications.changed(item.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Не удалось удалить запись"
            }
        }
    }
    fun notify(message: String) { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    fun openNewEvent(kind: String, onDay: LocalDate, detail: String = "", meal: Meal? = null) {
        resetBackNavigation()
        editor = null
        editorKind = kind
        editorMeal = meal
        editorDetail = detail
        editorDay = onDay
        editorVersion++
        showEditor = true
    }
    fun editEvent(event: Event) {
        resetBackNavigation()
        editor = event
        editorVersion++
        showEditor = true
    }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(activeTimer) {
        activeTimer?.let { timer ->
            timerKind = timer.kind
            timerSide = timer.side
        }
    }
    LaunchedEffect(widgetRequest) {
        if (widgetRequest != null) {
            openPlannerDay = widgetRequest.plannerDay
            selectScreen(if (widgetRequest.plannerDay == null) DiaryScreen.TODAY else DiaryScreen.PLANS)
            showReminders = false
            showStoolCalendar = false
            widgetRequest.kind?.let { openNewEvent(it, LocalDate.now(), meal = widgetRequest.meal) }
            clearWidgetRequest()
        }
    }
    fun saveExport(uri: android.net.Uri?) {
        val payload = draft.pendingExport
        draft.pendingExport = null
        if (uri == null) return
        if (payload == null) {
            error = "Выгрузка прервана. Создайте её заново."
            return
        }
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Не удалось открыть файл")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(payload) }
                }
                notify("Выгрузка сохранена")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = "Не удалось сохранить файл: ${e.localizedMessage}"
            } finally { busy = false }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), ::saveExport)
    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), ::saveExport)
    val pdfExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val period = pendingReport
        pendingReport = null
        if (uri != null && period != null) {
            val savedProfile = profile
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val report = diaryReport(db.events().all(), savedProfile, period)
                        val temporary = File.createTempFile("diary-report-", ".pdf", context.cacheDir)
                        try {
                            temporary.outputStream().use { writeReportPdf(report, it) }
                            val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Не удалось открыть файл")
                            output.use { destination -> temporary.inputStream().use { it.copyTo(destination) } }
                        } finally {
                            temporary.delete()
                        }
                    }
                    notify("PDF-отчёт сохранён")
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    error = "Не удалось сохранить PDF: ${e.localizedMessage}"
                } finally { busy = false }
            }
        } else if (uri != null) {
            error = "Создание PDF прервано. Выберите период заново."
        }
    }
    fun showRestorePreview(transfer: Transfer) {
        update = false
        restoreProfile = false
        draft.lockedBackup = null
        draft.preview = transfer
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val document = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri) ?: error("Не удалось открыть файл")
                    stream.use(::readBackup)
                }
                when (document) {
                    is BackupDocument.Plain -> showRestorePreview(document.transfer)
                    is BackupDocument.Encrypted -> {
                        backupPasswordError = null
                        draft.lockedBackup = document
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = "Импорт отменён. ${e.localizedMessage?.take(160) ?: "Неверный файл"}"
            }
            finally { busy = false }
        }
    }
    val entries = remember(all, day) { all.filter { diaryDate(it.start).toLocalDate() == day } }
    fun export(onlyDay: Boolean, csv: Boolean = false) {
        val selectedDay = day
        val savedProfile = profile
        busy = true
        scope.launch {
            try {
                draft.pendingExport = withContext(Dispatchers.IO) {
                    db.withTransaction {
                        val events = db.events().all()
                        val selected = if (onlyDay) events.filter { diaryDate(it.start).toLocalDate() == selectedDay } else events
                        if (csv) TransferCsv.encode(selected, savedProfile)
                        else if (onlyDay) TransferJson.encode(selected, savedProfile.copy(avatar = ""))
                        else TransferJson.encode(selected, savedProfile, db.care().all(), db.medicines().all(), db.medicalBackup(), customFoods)
                            .also { require(it.toByteArray(Charsets.UTF_8).size <= JSON_LIMIT) { "Копия превышает 20 МБ" } }
                    }
                }
                val name = "baby-check-${if (onlyDay) selectedDay.toString() else "all"}"
                if (csv) csvExporter.launch("$name.csv") else exporter.launch("$name.json")
            } catch (e: Exception) {
                draft.pendingExport = null
                if (e is CancellationException) throw e
                error = "Не удалось подготовить выгрузку: ${e.localizedMessage}"
            } finally { busy = false }
        }
    }
    fun runTimerAction(message: String, action: suspend () -> Unit) {
        busy = true
        scope.launch {
            try { action() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                error = "$message: ${e.localizedMessage}"
            } finally { busy = false }
        }
    }
    fun startDiaryTimer(kind: String, side: String) = runTimerAction("Не удалось запустить таймер") {
        store.startTimer(kind, side)
    }
    fun finishDiaryTimer(id: String) = runTimerAction("Не удалось сохранить таймер") { store.finishTimer(id) }
    val timerCard: @Composable () -> Unit = {
        DiaryTimerCard(activeTimer, now, timerKind, timerSide, busy,
            selectKind = { timerKind = it }, selectSide = { timerSide = it },
            start = { startDiaryTimer(timerKind, timerSide) }, finish = ::finishDiaryTimer)
    }
    val walkCard: @Composable () -> Unit = {
        val zone = ZoneId.systemDefault()
        val totals = remember(all, today, zone, activeWalk, activeTimer, now / MINUTE_MS) {
            walkDay(all, today, zone, now, activeWalk, activeTimer)
        }
        WalkCard(activeWalk, totals, now, busy,
            start = { resetBackNavigation(); startDiaryTimer(WALK, "") },
            finish = ::finishDiaryTimer, manual = { openNewEvent(WALK, today) })
    }
    val profileAge = remember(profile.birthday, today) {
        profile.birthday.takeIf(String::isNotBlank)?.let {
            val age = Period.between(LocalDate.parse(it), today)
            buildList {
                if (age.years > 0) add("${age.years} г.")
                if (age.months > 0) add("${age.months} мес.")
                if (age.days > 0 || isEmpty()) add("${age.days.coerceAtLeast(0)} дн.")
            }.joinToString(" ")
        }
    }
    BackHandler {
        if (tab == DiaryScreen.TODAY && showStoolCalendar) {
            resetBackNavigation()
            showStoolCalendar = false
        } else if (tab == DiaryScreen.DIARY && showHistorySearch) {
            resetBackNavigation()
            showHistorySearch = false
        } else {
            when (backNavigation.press(tab == DiaryScreen.TODAY, SystemClock.elapsedRealtime())) {
                DiaryBackAction.TODAY -> tab = DiaryScreen.TODAY
                DiaryBackAction.SHOW_HINT -> {
                    cancelBackHint()
                    backHint = Toast.makeText(context, "Нажмите «Назад» ещё раз, чтобы свернуть приложение", Toast.LENGTH_SHORT)
                        .also { it.show() }
                }
                DiaryBackAction.MINIMIZE -> {
                    cancelBackHint()
                    minimize()
                }
            }
        }
    }
    DiaryChrome(
        tab, profile.name, profileAge, busy, select = ::selectScreen, onMenuOpened = ::resetBackNavigation,
        openProfile = ::openProfileEditor,
        openReminders = if (tab == DiaryScreen.TODAY && !showStoolCalendar) {
            { resetBackNavigation(); showReminders = true }
        } else null,
    ) {
        when (tab) {
            DiaryScreen.TODAY -> {
                val zone = ZoneId.systemDefault()
                val stoolHistory = remember(all) { stoolEntries(all) }
                val firstRecorded = stoolHistory.indexOfFirst { it.start <= now }
                val recorded = remember(stoolHistory, firstRecorded) {
                    if (firstRecorded < 0) emptyList() else stoolHistory.subList(firstRecorded, stoolHistory.size)
                }
                val lastStool = remember(recorded, today, zone) { lastStoolLabel(recorded.firstOrNull(), today, zone) }
                if (showStoolCalendar) {
                    StoolCalendar(
                        recorded, today, zone, lastStool, busy,
                        close = { showStoolCalendar = false },
                        add = { openNewEvent(DIAPER, it, DIAPER_STOOL) },
                        edit = ::editEvent, delete = { deleting = it },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    val summary = remember(all, now / 60_000, today, zone) { todaySummary(all, System.currentTimeMillis(), zone) }
                    val sleeping = activeTimer?.kind == SLEEP
                    val liveSleep = activeTimer?.takeIf { it.kind == SLEEP }?.start
                    val intervals = remember(all, now / MINUTE_MS) {
                        val cutoff = System.currentTimeMillis()
                        sleepIntervals(all.filter { it.end != null && it.end <= cutoff }, Long.MIN_VALUE, Long.MAX_VALUE)
                    }
                    val rhythm = remember(intervals, today, zone, liveSleep, now / MINUTE_MS, liveSleep != null && liveSleep < now) {
                        // A just-saved event can be newer than the last one-second UI tick.
                        dayRhythm(intervals, today, System.currentTimeMillis(), zone, liveSleep)
                    }
                    val dayChanges by store.dayChanges.collectAsState()
                    val wake = remember(all, now / MINUTE_MS, sleeping, reminderSettings.wake, dayChanges, zone) {
                        predictWake(all, System.currentTimeMillis(), sleeping, reminderSettings.wake, zone, store::dayBounds)
                    }
                    val nextPlan = remember(careItems, now / MINUTE_MS, zone) { nextPlannerItem(careItems, Instant.ofEpochMilli(now), zone) }
                    val latestMedicine = remember(all, now / MINUTE_MS) {
                        all.firstOrNull { it.kind == MEDICINE_GIVEN && it.start <= now }
                    }
                    TodayView(summary, rhythm, zone, now, busy, profile, ::openProfileEditor, profileAge, activeTimer != null,
                        addEvent = { openNewEvent(it, today) }, editEvent = ::editEvent,
                        quickSleep = { resetBackNavigation(); quickTimedKind = SLEEP },
                        quickFeeding = { resetBackNavigation(); showFeedingTypes = true },
                        lastStool = lastStool, openStoolCalendar = { resetBackNavigation(); showStoolCalendar = true },
                        wake = wake, sleeping = sleeping,
                        nextPlan = nextPlan, openPlanner = {
                            openPlannerDay = nextPlan?.day ?: today.toString()
                            selectScreen(DiaryScreen.PLANS)
                        },
                        latestMedicine = latestMedicine, openWellbeing = { selectScreen(DiaryScreen.WELLBEING) }, timerCard = timerCard, walkCard = walkCard)
                }
            }
            DiaryScreen.DIARY -> if (showHistorySearch) {
                DiarySearchView(
                    all, busy, edit = ::editEvent, delete = { deleting = it },
                    close = { showHistorySearch = false }, modifier = Modifier.weight(1f).imePadding(),
                )
            } else {
                TextButton(onClick = { showHistorySearch = true }) { Text("Поиск по истории") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { day = day.minusDays(1) }) { Text("‹ День") }
                    TextButton(onClick = { val d = day; DatePickerDialog(context, { _, y, m, n -> day = LocalDate.of(y,m+1,n) },d.year,d.monthValue-1,d.dayOfMonth).show() }) { Text(day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))) }
                    TextButton(onClick = { day = day.plusDays(1) }) { Text("День ›") }
                }
                val sleep = remember(all, day) { sleepDay(all, day).totalMs }
                val walkTotals = remember(all, day, ZoneId.systemDefault()) { walkDay(all, day, ZoneId.systemDefault()) }
                val visibleEntries = remember(entries, diaryKind) {
                    diaryKind?.let { kind -> entries.filter { it.kind == kind } } ?: entries
                }
                Text("Сон за сутки: ${diaryDuration(sleep)} · Кормлений: ${entries.count { it.kind in feedingKinds && !it.refused }} · Подгузников: ${entries.count { it.kind == DIAPER }}", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f).testTag("diary-timeline"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    if (walkTotals.outside > 0) item {
                        Text(walkTotals.label(), style = MaterialTheme.typography.bodyMedium, color = Sky.ink)
                    }
                    item { timerCard() }
                    if (activeWalk != null) item { walkCard() }
                    item {
                        Button(onClick = { openNewEvent(SLEEP, day) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("+ Добавить событие") }
                    }
                    item { DiaryEventFilter(diaryKind, onSelect = { diaryKind = it }) }
                    if (visibleEntries.isEmpty()) item {
                        val message = if (entries.isEmpty()) "За этот день записей пока нет. Добавьте первое событие."
                        else "За этот день нет записей выбранного типа."
                        Text(message, Modifier.padding(16.dp))
                    }
                    items(visibleEntries, key = { it.id }) { e ->
                        DiaryEntryCard(e, busy, edit = ::editEvent, delete = { deleting = it })
                    }
                }
            }
            DiaryScreen.CHARTS -> ChartsPage(
                all, now, activeTimer?.takeIf { it.kind == SLEEP }?.start, profile, ::openProfileEditor,
            ) { openNewEvent(it, today) }
            DiaryScreen.FOOD -> FoodScreen(
                all, today, busy, customFoods = customFoods, saveCustomFoods = ::saveCustomFoods,
                add = { foodDay, product -> openNewEvent(SOLIDS, foodDay, product) },
                now = now, recordMeal = { openNewEvent(SOLIDS, today, meal = it) },
                reminders = { showReminders = true },
                edit = ::editEvent, delete = { deleting = it }, modifier = Modifier.weight(1f),
            )
            DiaryScreen.WELLBEING -> WellbeingView(
                all, busy, add = { openNewEvent(it, today) }, edit = ::editEvent, delete = { deleting = it },
                modifier = Modifier.weight(1f),
            )
            DiaryScreen.MEDICAL -> MedicalHistory(
                medicalRecords, db, medicalDraft, today, busy || loadedMedical == null, modifier = Modifier.weight(1f),
            )
            DiaryScreen.SKILLS -> SkillsScreen(
                careItems, profile, today, busy || loadedCare == null,
                ::saveCareItem, ::deleteCareItem, ::openProfileEditor, Modifier.weight(1f),
            )
            DiaryScreen.SIZES -> SizesScreen(
                careItems, profile, today, busy || loadedCare == null,
                ::saveCareItem, ::deleteCareItem, Modifier.weight(1f),
            )
            DiaryScreen.TEETH -> TeethScreen(
                careItems, profile, today, busy || loadedCare == null,
                save = ::saveCareItem, delete = ::deleteCareItem, openProfile = ::openProfileEditor,
                modifier = Modifier.weight(1f),
            )
            DiaryScreen.PLANS -> CareView(
                careItems, today, profile, busy || loadedCare == null,
                save = ::saveCareItem,
                delete = ::deleteCareItem,
                medicineKit = { modifier ->
                    val weight = remember(all, now / MINUTE_MS) { latestRecordedWeight(all, System.currentTimeMillis()) }
                    MedicineKit(
                        medicines, weight, profile, today, busy || loadedMedicines == null,
                        addWeight = { openNewEvent("Вес", today) },
                        save = { item -> scope.launch {
                            try { db.medicines().put(item) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = "Не удалось сохранить препарат" }
                        } },
                        delete = { item -> scope.launch {
                            try { db.medicines().delete(item.id) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = "Не удалось удалить препарат" }
                        } },
                        modifier = modifier,
                    )
                },
                openPlannerDay = openPlannerDay, clearPlannerDay = { openPlannerDay = null },
                modifier = Modifier.weight(1f),
            )
            DiaryScreen.ADVICE -> AgeAdviceView(profile, today, editProfile = { showProfile = true })
            DiaryScreen.DATA -> Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DiaryDataCard(
                    profile, all, careItems, medicines.size, medicalRecords.size,
                    ready = loadedEvents != null && loadedCare != null && loadedMedicines != null && loadedMedical != null,
                    receipt = lastImport,
                )
                Text("Резервная копия", style = MaterialTheme.typography.titleLarge)
                Text("Сохраните копию перед переносом на другой телефон или удалением приложения.")
                if (activeTimer != null || activeWalk != null) Text("В копию попадут только завершённые записи. Сначала остановите активные таймеры.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { backupPasswordError = null; showBackupPassword = true }, enabled = !busy) { Text("Создать копию с паролем") }
                OutlinedButton(onClick = { export(false) }, enabled = !busy) { Text("Создать обычную копию JSON") }
                OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, enabled = !busy) { Text("Восстановить из копии") }
                OutlinedButton(onClick = { scope.launch {
                    busy = true
                    try {
                        draft.pendingExport = withContext(Dispatchers.IO) { File(context.filesDir, "before-import.json").readText() }
                        exporter.launch("baby-check-before-import.json")
                    } catch (e: Exception) {
                        draft.pendingExport = null
                        if (e is CancellationException) throw e
                        error = "Не удалось выгрузить копию. Она создаётся перед заменой записей или профиля при импорте."
                    } finally { busy = false }
                } }, enabled = !busy) { Text("Выгрузить копию до импорта") }
                Text("Выгрузки", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
                OutlinedButton(onClick = { showReportPeriod = true }, enabled = !busy) { Text("PDF-отчёт для педиатра") }
                Text("Дата, выбранная в дневнике · ${day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}")
                OutlinedButton(onClick = { export(true) }, enabled = !busy) { Text("JSON за выбранный день") }
                OutlinedButton(onClick = { export(false, csv = true) }, enabled = !busy) { Text("CSV за всё время") }
                OutlinedButton(onClick = { export(true, csv = true) }, enabled = !busy) { Text("CSV за выбранный день") }
                Text("PDF, обычный JSON и CSV содержат личные данные ребёнка. Храните их в защищённом месте.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showReportPeriod) ReportPeriodDialog(today, dismiss = { showReportPeriod = false }) { period ->
        pendingReport = period
        try {
            pdfExporter.launch("baby-check-report-${period.first}-${period.last}.pdf")
            showReportPeriod = false
        } catch (_: android.content.ActivityNotFoundException) {
            pendingReport = null
            error = "Не удалось открыть выбор файла для PDF."
        }
    }
    if (showReminders) ReminderDialog(context.diaryReminders, dismiss = { showReminders = false })
    if (showFeedingTypes) FeedingTypeDialog(onSelect = { kind ->
        showFeedingTypes = false
        if (kind == BREASTFEEDING) quickTimedKind = kind else openNewEvent(kind, today)
    }, dismiss = { showFeedingTypes = false })
    quickTimedKind?.let { kind ->
        QuickTimedEntryDialog(kind, activeTimer,
            start = { side ->
                quickTimedKind = null
                startDiaryTimer(kind, side)
            },
            finish = { id ->
                quickTimedKind = null
                finishDiaryTimer(id)
            },
            addManually = {
                quickTimedKind = null
                openNewEvent(kind, today)
            },
            dismiss = { quickTimedKind = null },
        )
    }
    if (showEditor) key(editorVersion) {
        EventEditor(editor, editorDay, editorKind, editorDetail, medicines, customFoods, all, editorMeal, onDismiss = { showEditor = false }) { e -> scope.launch {
            try {
                db.events().put(e)
                showEditor = false
                store.refreshDiaryOutputs()
            } catch(ex: Exception) { error = "Не удалось сохранить: ${ex.localizedMessage}" }
        } }
    }
    deleting?.let { e -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Удалить запись?") }, text = { Text("${eventKindLabel(e.kind)}, ${diaryTimestamp(e.start)}. Действие нельзя отменить без резервной копии.") }, confirmButton = { TextButton(onClick = { scope.launch { try { db.events().delete(e.id); deleting = null; store.refreshDiaryOutputs() } catch(ex: Exception) { error = "Не удалось удалить запись" } } }) { Text("Удалить") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } }) }
    if (showProfile) ProfileEditor(profile, { showProfile = false }) { p -> profile = p; prefs.writeProfile(p); showProfile = false }
    if (showBackupPassword) {
        BackupPasswordDialog(creating = true, busy, backupPasswordError, dismiss = { showBackupPassword = false }) { password ->
            busy = true
            backupPasswordError = null
            val savedProfile = profile
            scope.launch {
                try {
                    draft.pendingExport = withContext(Dispatchers.IO) {
                        val backup = db.withTransaction {
                            Transfer(db.events().all(), savedProfile, db.care().all(), db.medicines().all(), db.medicalBackup(), customFoods)
                        }
                        encryptBackup(backup.events, savedProfile, password, backup.care, backup.medicines, backup.medical, backup.customFoods)
                    }
                    exporter.launch("baby-check-protected-${LocalDate.now()}.json")
                    showBackupPassword = false
                } catch (e: Exception) {
                    draft.pendingExport = null
                    if (e is CancellationException) throw e
                    backupPasswordError = e.localizedMessage ?: "Не удалось создать защищённую копию"
                } finally {
                    password.fill('\u0000')
                    busy = false
                }
            }
        }
    }
    draft.lockedBackup?.let { locked ->
        BackupPasswordDialog(creating = false, busy, backupPasswordError, dismiss = { draft.lockedBackup = null }) { password ->
            busy = true
            backupPasswordError = null
            scope.launch {
                try {
                    val decoded = withContext(Dispatchers.Default) { locked.unlock(password) }
                    showRestorePreview(decoded)
                } catch (_: BadPaddingException) {
                    backupPasswordError = "Пароль не подходит или файл повреждён."
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    backupPasswordError = "Не удалось открыть защищённую копию."
                } finally {
                    password.fill('\u0000')
                    busy = false
                }
            }
        }
    }
    draft.preview?.let { incoming ->
        val plan = remember(all, incoming, update) { planImport(all, incoming.events, update) }
        val carePlan = remember(careItems, incoming, update) { planItemImport(careItems, incoming.care, update, CareItem::id) }
        val medicinePlan = remember(medicines, incoming, update) { planItemImport(medicines, incoming.medicines, update, MedicineItem::id) }
        var medicalPlan by remember(incoming, update, medicalRecords) { mutableStateOf<ItemImport<MedicalBackupRecord>?>(null) }
        LaunchedEffect(incoming, update, medicalRecords) {
            try {
                medicalPlan = db.withTransaction { db.planMedicalImport(incoming.medical, update) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                draft.preview = null
                error = "Не удалось проверить записи медкарты в копии."
            }
        }
        val mergedFoods = remember(customFoods, incoming) { customFoodNames(customFoods + incoming.customFoods) }
        val addedFoods = mergedFoods.size - customFoods.size
        RestorePreviewDialog(incoming, plan, carePlan, medicinePlan, medicalPlan, update, restoreProfile,
            busy || loadedEvents == null || loadedCare == null || loadedMedicines == null || medicalPlan == null,
            addedFoods = addedFoods, onUpdate = { update = it }, onRestoreProfile = { restoreProfile = it }, dismiss = { draft.preview = null }) {
            busy = true
            val applyUpdate = update
            val applyProfile = restoreProfile
            val previousProfile = profile
            val expectedMedical = medicalPlan
            scope.launch {
                try {
                    val counts = db.withTransaction {
                        val current = db.events().all()
                        val currentCare = db.care().all()
                        val currentMedicines = db.medicines().all()
                        val freshPlan = planImport(current, incoming.events, applyUpdate)
                        val freshCare = planItemImport(currentCare, incoming.care, applyUpdate, CareItem::id)
                        val freshMedicines = planItemImport(currentMedicines, incoming.medicines, applyUpdate, MedicineItem::id)
                        val freshMedical = db.planMedicalImport(incoming.medical, applyUpdate)
                        check(freshPlan == plan && freshCare == carePlan && freshMedicines == medicinePlan && freshMedical == expectedMedical) {
                            "Дневник изменился. Проверьте обновлённый предпросмотр."
                        }
                        if (freshPlan.changed.isNotEmpty() || freshCare.changed > 0 || freshMedicines.changed > 0 ||
                            freshMedical.changed > 0 || applyProfile
                        ) withContext(Dispatchers.IO) {
                            val temp = File(context.filesDir, "before-import.tmp")
                            try {
                                val previous = TransferJson.encode(current, previousProfile, currentCare, currentMedicines, db.medicalBackup(), customFoods)
                                require(previous.toByteArray(Charsets.UTF_8).size <= JSON_LIMIT) { "Копия до импорта превышает 20 МБ" }
                                temp.writeText(previous)
                                check(temp.renameTo(File(context.filesDir, "before-import.json"))) { "Не удалось сохранить резервную копию" }
                            } finally {
                                temp.delete()
                            }
                        }
                        freshPlan.added.forEach { db.events().put(it) }
                        freshPlan.changed.forEach { db.events().put(it) }
                        freshCare.writes.forEach { db.care().put(it) }
                        freshMedicines.writes.forEach { db.medicines().put(it) }
                        freshMedical.writes.forEach { entry ->
                            db.saveMedical(entry.record, entry.photos.map(::decodeMedicalPhoto))
                        }
                        ImportCounts(incoming.events.size, freshPlan.added.size, freshPlan.changed.size) +
                            ImportCounts(incoming.care.size, freshCare.added, freshCare.changed) +
                            ImportCounts(incoming.medicines.size, freshMedicines.added, freshMedicines.changed) +
                            ImportCounts(incoming.medical.size, freshMedical.added, freshMedical.changed) +
                            ImportCounts(incoming.customFoods.size, addedFoods, 0)
                    }
                    if (addedFoods > 0) saveCustomFoods(mergedFoods)
                    if (applyProfile) {
                        val restored = incoming.profile
                        prefs.writeProfile(restored)
                        profile = restored
                    }
                    draft.preview = null
                    val receipt = importReceipt(LocalDateTime.now(), counts, applyProfile)
                    prefs.edit().putString(IMPORT_RECEIPT, receipt).apply()
                    lastImport = receipt
                    notify("Импорт завершён. Добавлено ${counts.added}, обновлено ${counts.changed}, пропущено ${counts.skipped}.")
                    store.refreshDiaryOutputs()
                    context.plannerNotifications.refresh()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    error = "Импорт не выполнен: ${e.localizedMessage}"
                } finally { busy = false }
            }
        }
    }
    error?.let { message -> AlertDialog(onDismissRequest = { error = null }, title = { Text("Сообщение") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { error = null }) { Text("Понятно") } }) }
}

@Composable
private fun DiaryEventFilter(selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(selected?.let(::eventKindLabel) ?: "Все события") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + kinds).forEach { kind ->
                val label = kind?.let(::eventKindLabel) ?: "Все события"
                DropdownMenuItem(
                    text = { Text(label) },
                    modifier = Modifier.testTag("diary-filter-$label"),
                    onClick = {
                        expanded = false
                        onSelect(kind)
                    },
                )
            }
        }
    }
}

@Composable
private fun MomentPicker(label: String, value: Long, change: (Long) -> Unit) {
    val context = LocalContext.current
    TextButton(onClick = {
        val z = diaryDate(value)
        DatePickerDialog(context, { _, y,m,d -> TimePickerDialog(context, { _,h,min -> change(LocalDateTime.of(y,m+1,d,h,min).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) },z.hour,z.minute,true).show() },z.year,z.monthValue-1,z.dayOfMonth).show()
    }) { Text("$label: ${diaryTimestamp(value)}") }
}
@Composable
private fun EventEditor(
    existing: Event?, day: LocalDate, initialKind: String, initialDetail: String,
    medicines: List<MedicineItem>, customFoods: List<String>, events: List<Event>, initialMeal: Meal?,
    onDismiss: () -> Unit, save: (Event) -> Unit,
) {
    val eventId = remember { existing?.id ?: UUID.randomUUID().toString() }
    var kind by remember { mutableStateOf(existing?.kind ?: initialKind) }
    var start by remember { mutableLongStateOf(existing?.start ?: day.atTime(LocalTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    var end by remember { mutableLongStateOf(existing?.end ?: start) }
    var detail by remember { mutableStateOf(existing?.detail ?: initialDetail) }
    var value by remember { mutableStateOf(existing?.value?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var dose by remember { mutableStateOf(existing?.dose ?: "") }
    val oldFood = existing?.foodObservation
    var meal by remember { mutableStateOf(if (existing == null) initialMeal else oldFood?.meal) }
    var appetite by remember { mutableStateOf(oldFood?.appetite) }
    var milk by remember { mutableStateOf(oldFood?.milk) }
    val refused = kind == SOLIDS && appetite == Appetite.REFUSED
    var ingredients by remember { mutableStateOf(oldFood?.ingredients.orEmpty().joinToString(", ")) }
    var portion by remember { mutableStateOf(oldFood?.portion.orEmpty()) }
    var foodReaction by remember { mutableStateOf(oldFood?.reaction ?: false) }
    var error by remember { mutableStateOf("") }
    var chooseKind by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if(existing == null) "Новое событие" else "Изменить событие") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton(onClick = { chooseKind = true }) { Text("${eventKindLabel(kind)} ▾") }
                DropdownMenu(expanded = chooseKind, onDismissRequest = { chooseKind = false }) {
                    kinds.forEach { k ->
                        DropdownMenuItem(text = { Text(eventKindLabel(k)) }, onClick = {
                            if (k != kind) {
                                kind = k
                                detail = ""
                                value = ""
                                dose = ""
                                ingredients = ""
                                portion = ""
                                foodReaction = false
                                meal = null
                                appetite = null
                                milk = null
                                error = ""
                            }
                            chooseKind = false
                        })
                    }
                }
            }
            if (kind == DIAPER) Column {
                diaperTypes.forEach { type ->
                    FilterChip(detail == type, { detail = type }, label = { Text(diaperTypeLabel(type)) })
                }
            }
            MomentPicker(if (kind in wellbeingKinds) "Дата и время" else "Начало", start) { start = it }
            if (kind in timedKinds) MomentPicker("Окончание",end) { end = it }
            when(kind) {
                "Грудное кормление" -> Row { listOf("Левая", "Правая").forEach { s -> FilterChip(detail == s,{detail = s},label = { Text(s) }) } }
                SOLIDS -> {
                    MealFields(events, start, eventId, meal, appetite, milk, { meal = it }, { appetite = it }, { milk = it })
                    val resolver = remember(customFoods) { ChecklistFoods(customFoods) }
                    val checked = remember(detail, ingredients, resolver) {
                        resolver.resolve(detail, enteredIngredients(ingredients))
                    }
                    OutlinedTextField(detail, { detail = it.take(1000) }, label = { Text(if (refused) "Что предлагали (необязательно)" else "Продукт / блюдо") },
                        supportingText = { Text("Несколько продуктов можно перечислить через запятую") },
                        modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(ingredients, { ingredients = it.take(2200) }, label = { Text("Ингредиенты через запятую") },
                        supportingText = { Text("Для блюда из нескольких продуктов") }, modifier = Modifier.fillMaxWidth())
                    if (!refused && checked.isNotEmpty()) {
                        Surface(color = Mint.surface, shape = MaterialTheme.shapes.medium) {
                            Text("В чек-листе отметим · ${checked.joinToString(", ")}", Modifier.fillMaxWidth().padding(10.dp),
                                color = Mint.ink, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (!refused) OutlinedTextField(portion, { portion = it.take(160) }, label = { Text("Порция (необязательно)") }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(foodReaction, onCheckedChange = { foodReaction = it })
                        Text("Заметили реакцию", color = if (foodReaction) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                }
                SYMPTOM -> OutlinedTextField(detail, { detail = it.take(1000) },
                    label = { Text("Что заметили") }, modifier = Modifier.fillMaxWidth())
                MEDICINE_GIVEN -> {
                    if (medicines.isNotEmpty()) MedicineNamePicker(medicines) { detail = it }
                    OutlinedTextField(detail, { detail = it.take(1000) },
                        label = { Text("Название препарата") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(dose, { dose = it.take(120) },
                        label = { Text("Фактическая доза с единицей") }, modifier = Modifier.fillMaxWidth())
                }
            }
            val measurementLabel = when (kind) {
                FORMULA -> "Объём, мл"
                SOLIDS -> if (refused) null else "Количество, г (необязательно)"
                "Рост" -> "Рост, см"
                "Вес" -> "Вес, кг"
                TEMPERATURE -> "Температура, °C"
                else -> null
            }
            if (measurementLabel != null) OutlinedTextField(
                value, { value = it }, label = { Text(measurementLabel) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(note,{note=it.take(10000)},label={Text(if(kind=="Прикорм") "Реакция и заметки" else "Заметки")},modifier=Modifier.fillMaxWidth())
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = {
        val numeric = if (refused) null else value.replace(',','.').toDoubleOrNull()
        val timed = kind in timedKinds
        val food = if (kind == SOLIDS) FoodObservation(enteredIngredients(ingredients), foodReaction,
            if (refused) "" else portion.trim(), meal, appetite, milk).takeUnless { it == FoodObservation() } else null
        error = when {
            kind == WALK && end > System.currentTimeMillis() -> "Укажите фактическое время окончания прогулки"
            kind == WALK && end == start -> "Укажите, когда закончилась прогулка"
            timed && end < start -> "Окончание не может быть раньше начала"
            (kind in wellbeingKinds || kind == SOLIDS) && start > System.currentTimeMillis() -> "Укажите время фактического события"
            kind == TEMPERATURE && !validTemperature(numeric) -> "Проверьте значение температуры в °C"
            kind == SYMPTOM && detail.isBlank() -> "Укажите, что заметили"
            kind == MEDICINE_GIVEN && (detail.isBlank() || dose.isBlank()) -> "Укажите препарат и фактическую дозу"
            kind in listOf("Смесь","Рост","Вес") && (numeric == null || !numeric.isFinite() || numeric <= 0) -> "Укажите положительное число"
            kind == SOLIDS && appetite != null && meal == null -> "Выберите приём пищи, чтобы сравнить аппетит"
            kind == SOLIDS && !refused && detail.isBlank() -> "Укажите продукт"
            kind == SOLIDS && !refused && value.isNotBlank() && (numeric==null || !numeric.isFinite() || numeric<=0) -> "Количество должно быть положительным"
            food != null && !food.isValid() -> "Укажите до 20 ингредиентов, до 100 символов каждый"
            kind in listOf("Подгузник","Грудное кормление") && detail.isBlank() -> "Выберите вариант"
            else -> ""
        }
        if (error.isBlank()) save(Event(
            id = eventId, kind = kind, start = start, end = if (timed) end else null, detail = detail.trim(),
            value = if (kind in listOf(FORMULA, "Рост", "Вес", SOLIDS, TEMPERATURE)) numeric else null,
            note = note.trim(), dose = if (kind == MEDICINE_GIVEN) dose.trim() else "", foodObservation = food,
        ))
    }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick=onDismiss) { Text("Отмена") } })
}
