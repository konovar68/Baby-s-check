package ru.babycheck

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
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

private enum class DiaryScreen(val label: String) {
    TODAY("Сегодня"), DIARY("Дневник"), CHARTS("Графики"), FOOD("Прикорм"), ADVICE("Советы"), DATA("Данные")
}

class MainActivity : ComponentActivity() {
    private var widgetRequest by mutableStateOf<WidgetRequest?>(null)
    private val transferDraft by viewModels<TransferDraft>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readWidgetRequest(intent)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF426B62), secondaryContainer = Color(0xFFE3EFE9), background = Color(0xFFFAFAF6))) {
                Surface(Modifier.fillMaxSize()) { Diary(diaryStore, transferDraft, widgetRequest) { widgetRequest = null } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readWidgetRequest(intent)
    }

    private fun readWidgetRequest(intent: Intent) {
        if (intent.action != WIDGET_OPEN_ACTION) return
        val kind = intent.getStringExtra(WIDGET_KIND_EXTRA)?.takeIf { it in listOf(SLEEP, FORMULA, SOLIDS) }
        widgetRequest = WidgetRequest(kind)
    }
}

private class WidgetRequest(val kind: String?)

@android.annotation.SuppressLint("ApplySharedPref")
@Composable
private fun Diary(store: DiaryStore, draft: TransferDraft, widgetRequest: WidgetRequest?, clearWidgetRequest: () -> Unit) {
    val context = LocalContext.current
    val db = store.db
    val prefs = store.prefs
    var profile by remember { mutableStateOf(Profile(prefs.getString("name", "Малыш")!!, prefs.getString("birthday", "")!!)) }
    val eventFlow = remember(db) { db.events().observe() }
    val loadedEvents by eventFlow.collectAsState(initial = null)
    val all = loadedEvents.orEmpty()
    val scope = rememberCoroutineScope()
    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var tab by rememberSaveable { mutableStateOf(DiaryScreen.TODAY) }
    var diaryKind by rememberSaveable { mutableStateOf<String?>(null) }
    var showFeedingTypes by rememberSaveable { mutableStateOf(false) }
    var quickTimedKind by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<Event?>(null) }
    var editorKind by remember { mutableStateOf(SLEEP) }
    var editorDay by remember { mutableStateOf(day) }
    var editorVersion by remember { mutableIntStateOf(0) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Event?>(null) }
    var showProfile by remember { mutableStateOf(false) }
    var update by rememberSaveable { mutableStateOf(false) }
    var restoreProfile by rememberSaveable { mutableStateOf(false) }
    var showBackupPassword by rememberSaveable { mutableStateOf(false) }
    var backupPasswordError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val today by remember { derivedStateOf { diaryDate(now).toLocalDate() } }
    val activeTimer by store.timer.collectAsState()
    var timerKind by remember { mutableStateOf(prefs.getString("timerKind", SLEEP) ?: SLEEP) }
    var timerSide by remember { mutableStateOf(prefs.getString("timerSide", LEFT) ?: LEFT) }
    var error by remember { mutableStateOf<String?>(null) }
    fun notify(message: String) { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    fun openNewEvent(kind: String, onDay: LocalDate) {
        editor = null
        editorKind = kind
        editorDay = onDay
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
            tab = DiaryScreen.TODAY
            widgetRequest.kind?.let { openNewEvent(it, LocalDate.now()) }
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
                    val events = db.events().all()
                    val selected = if (onlyDay) events.filter { diaryDate(it.start).toLocalDate() == selectedDay } else events
                    if (csv) TransferCsv.encode(selected, savedProfile) else TransferJson.encode(selected, savedProfile)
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
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Дневник малыша", style = MaterialTheme.typography.headlineSmall)
                Text(profile.name + if (profile.birthday.isNotBlank()) " · ${java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(profile.birthday), today)} дн." else "", style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { showProfile = true }, enabled = !busy) { Text("Профиль") }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DiaryScreen.entries.forEach { screen ->
                FilterChip(selected = tab == screen, onClick = { tab = screen }, label = { Text(screen.label) })
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (tab) {
            DiaryScreen.TODAY -> {
                val zone = ZoneId.systemDefault()
                val summary = remember(all, now / 60_000, today, zone) { todaySummary(all, System.currentTimeMillis(), zone) }
                TodayView(summary, now, busy, addEvent = { openNewEvent(it, today) },
                    quickSleep = { quickTimedKind = SLEEP }, quickFeeding = { showFeedingTypes = true }, timerCard = timerCard)
            }
            DiaryScreen.DIARY -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { day = day.minusDays(1) }) { Text("‹ День") }
                    TextButton(onClick = { val d = day; DatePickerDialog(context, { _, y, m, n -> day = LocalDate.of(y,m+1,n) },d.year,d.monthValue-1,d.dayOfMonth).show() }) { Text(day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))) }
                    TextButton(onClick = { day = day.plusDays(1) }) { Text("День ›") }
                }
                val sleep = remember(all, day) { sleepDay(all, day).totalMs }
                val visibleEntries = remember(entries, diaryKind) {
                    diaryKind?.let { kind -> entries.filter { it.kind == kind } } ?: entries
                }
                Text("Сон: ${diaryDuration(sleep)} · Кормлений: ${entries.count { it.kind in feedingKinds }} · Подгузников: ${entries.count { it.kind == DIAPER }}", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f).testTag("diary-timeline"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item { timerCard() }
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
                        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                            Text(e.kind, style = MaterialTheme.typography.titleMedium)
                            Text(diaryTimestamp(e.start) + (e.end?.let { " → ${diaryTimestamp(it)} · ${diaryDuration(it-e.start)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
                            if (e.detail.isNotBlank()) Text(e.detail)
                            e.value?.let { Text("$it ${when(e.kind) { "Рост" -> "см"; "Вес" -> "кг"; "Смесь" -> "мл"; else -> "г" }}") }
                            if (e.note.isNotBlank()) Text(e.note)
                            Row { TextButton(onClick = { editor = e; showEditor = true }, enabled = !busy) { Text("Изменить") }; TextButton(onClick = { deleting = e }, enabled = !busy) { Text("Удалить") } }
                        } }
                    }
                }
            }
            DiaryScreen.CHARTS -> Column(Modifier.verticalScroll(rememberScrollState())) {
                SleepChart(all)
                Text("Рост и вес", style = MaterialTheme.typography.titleLarge)
                Text("Ваши измерения по датам; графики не являются медицинской оценкой.", style = MaterialTheme.typography.bodySmall)
                listOf("Рост", "Вес").forEach { kind ->
                    val points = all.filter { it.kind == kind && it.value != null }.sortedBy { it.start }
                    Text("$kind (${if(kind == "Рост") "см" else "кг"})", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium)
                    if(points.isEmpty()) Text("Добавьте измерение в дневнике") else {
                        Canvas(Modifier.fillMaxWidth().height(160.dp).padding(16.dp)) {
                            val min = points.minOf { it.value!! }; val max = points.maxOf { it.value!! }
                            val span = (points.last().start - points.first().start).coerceAtLeast(1)
                            val coords = points.map { Offset(if(points.size == 1) size.width/2 else ((it.start-points.first().start).toDouble()/span*size.width).toFloat(), (size.height - ((it.value!!-min)/(max-min).coerceAtLeast(1.0))*size.height).toFloat().coerceIn(4f,size.height-4)) }
                            coords.zipWithNext().forEach { (a,b) -> drawLine(Color(0xFF426B62),a,b,5f) }
                            coords.forEach { drawCircle(Color(0xFF426B62),6f,it) }
                        }
                        points.takeLast(10).forEach { Text("${diaryDate(it.start).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))} — ${it.value}") }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
            DiaryScreen.FOOD -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoodHistoryView(all)
            }
            DiaryScreen.ADVICE -> AgeAdviceView(profile, today, editProfile = { showProfile = true })
            DiaryScreen.DATA -> Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Резервная копия", style = MaterialTheme.typography.titleLarge)
                Text("Записей на телефоне · ${all.size}. Сохраните копию перед переносом на другой телефон или удалением приложения.")
                if (activeTimer != null) Text("Завершите таймер, чтобы сессия попала в копию.", style = MaterialTheme.typography.bodySmall)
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
                Text("Дата, выбранная в дневнике · ${day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}")
                OutlinedButton(onClick = { export(true) }, enabled = !busy) { Text("JSON за выбранный день") }
                OutlinedButton(onClick = { export(false, csv = true) }, enabled = !busy) { Text("CSV за всё время") }
                OutlinedButton(onClick = { export(true, csv = true) }, enabled = !busy) { Text("CSV за выбранный день") }
                Text("Обычный JSON и CSV содержат личные данные ребёнка. Храните их в защищённом месте.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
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
        EventEditor(editor, editorDay, editorKind, onDismiss = { showEditor = false }) { e -> scope.launch {
            try {
                db.events().put(e)
                showEditor = false
                refreshDiaryWidgets(context)
            } catch(ex: Exception) { error = "Не удалось сохранить: ${ex.localizedMessage}" }
        } }
    }
    deleting?.let { e -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Удалить запись?") }, text = { Text("${e.kind}, ${diaryTimestamp(e.start)}. Действие нельзя отменить без резервной копии.") }, confirmButton = { TextButton(onClick = { scope.launch { try { db.events().delete(e.id); deleting = null; refreshDiaryWidgets(context) } catch(ex: Exception) { error = "Не удалось удалить запись" } } }) { Text("Удалить") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } }) }
    if (showProfile) ProfileEditor(profile, { showProfile = false }) { p -> profile = p; prefs.edit().putString("name",p.name).putString("birthday",p.birthday).commit(); showProfile = false }
    if (showBackupPassword) {
        BackupPasswordDialog(creating = true, busy, backupPasswordError, dismiss = { showBackupPassword = false }) { password ->
            busy = true
            backupPasswordError = null
            val savedProfile = profile
            scope.launch {
                try {
                    draft.pendingExport = withContext(Dispatchers.IO) { encryptBackup(db.events().all(), savedProfile, password) }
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
        RestorePreviewDialog(incoming, plan, update, restoreProfile, busy || loadedEvents == null,
            onUpdate = { update = it }, onRestoreProfile = { restoreProfile = it }, dismiss = { draft.preview = null }) {
            busy = true
            val applyUpdate = update
            val applyProfile = restoreProfile
            val previousProfile = profile
            scope.launch {
                try {
                    db.withTransaction {
                        val current = db.events().all()
                        val freshPlan = planImport(current, incoming.events, applyUpdate)
                        check(freshPlan == plan) { "Дневник изменился. Проверьте обновлённый предпросмотр." }
                        if (freshPlan.changed.isNotEmpty() || applyProfile) withContext(Dispatchers.IO) {
                            val temp = File(context.filesDir, "before-import.tmp")
                            try {
                                temp.writeText(TransferJson.encode(current, previousProfile))
                                check(temp.renameTo(File(context.filesDir, "before-import.json"))) { "Не удалось сохранить резервную копию" }
                            } finally {
                                temp.delete()
                            }
                        }
                        freshPlan.added.forEach { db.events().put(it) }
                        freshPlan.changed.forEach { db.events().put(it) }
                    }
                    if (applyProfile) {
                        val restored = incoming.profile
                        prefs.edit().putString("name", restored.name).putString("birthday", restored.birthday).commit()
                        profile = restored
                    }
                    draft.preview = null
                    notify("Импорт завершён")
                    refreshDiaryWidgets(context)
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
        OutlinedButton(onClick = { expanded = true }) { Text(selected ?: "Все события") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + kinds).forEach { kind ->
                val label = kind ?: "Все события"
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
private fun EventEditor(existing: Event?, day: LocalDate, initialKind: String, onDismiss: () -> Unit, save: (Event) -> Unit) {
    val eventId = remember { existing?.id ?: UUID.randomUUID().toString() }
    var kind by remember { mutableStateOf(existing?.kind ?: initialKind) }
    var start by remember { mutableLongStateOf(existing?.start ?: day.atTime(LocalTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    var end by remember { mutableLongStateOf(existing?.end ?: start) }
    var detail by remember { mutableStateOf(existing?.detail ?: "") }
    var value by remember { mutableStateOf(existing?.value?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var error by remember { mutableStateOf("") }
    var chooseKind by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if(existing == null) "Новое событие" else "Изменить событие") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton(onClick = { chooseKind = true }) { Text("$kind ▾") }
                DropdownMenu(expanded = chooseKind, onDismissRequest = { chooseKind = false }) {
                    kinds.forEach { k -> DropdownMenuItem(text = { Text(k) }, onClick = { kind = k; detail = ""; value = ""; chooseKind = false }) }
                }
            }
            if (kind == DIAPER) Column {
                listOf("Мочеиспускание", "Стул", "Смешанный").forEach { type ->
                    FilterChip(detail == type, { detail = type }, label = { Text(type) })
                }
            }
            MomentPicker("Начало",start) { start = it }
            if(kind in listOf("Сон", "Грудное кормление")) MomentPicker("Окончание",end) { end = it }
            when(kind) {
                "Грудное кормление" -> Row { listOf("Левая", "Правая").forEach { s -> FilterChip(detail == s,{detail = s},label = { Text(s) }) } }
                "Прикорм" -> OutlinedTextField(detail,{detail=it.take(1000)},label = {Text("Продукт / блюдо")},modifier=Modifier.fillMaxWidth())
            }
            if(kind in listOf("Смесь", "Прикорм", "Рост", "Вес")) OutlinedTextField(value,{value=it},label={Text(when(kind){"Смесь"->"Объём, мл";"Прикорм"->"Количество, г (необязательно)";"Рост"->"Рост, см";else->"Вес, кг"})}, keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(note,{note=it.take(10000)},label={Text(if(kind=="Прикорм") "Реакция и заметки" else "Заметки")},modifier=Modifier.fillMaxWidth())
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = {
        val numeric = value.replace(',','.').toDoubleOrNull()
        val timed = kind in listOf("Сон","Грудное кормление")
        error = when {
            timed && end < start -> "Окончание не может быть раньше начала"
            kind in listOf("Смесь","Рост","Вес") && (numeric == null || !numeric.isFinite() || numeric <= 0) -> "Укажите положительное число"
            kind=="Прикорм" && detail.isBlank() -> "Укажите продукт"
            kind=="Прикорм" && value.isNotBlank() && (numeric==null || !numeric.isFinite() || numeric<=0) -> "Количество должно быть положительным"
            kind in listOf("Подгузник","Грудное кормление") && detail.isBlank() -> "Выберите вариант"
            else -> ""
        }
        if(error.isBlank()) save(Event(eventId,kind,start,if(timed) end else null,detail.trim(),if(kind in listOf("Смесь","Рост","Вес","Прикорм")) numeric else null,note.trim()))
    }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick=onDismiss) { Text("Отмена") } })
}
@Composable
private fun ProfileEditor(profile: Profile, dismiss: () -> Unit, save: (Profile) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(profile.name) }
    var birthday by remember { mutableStateOf(profile.birthday) }
    AlertDialog(onDismissRequest=dismiss,title={Text("Профиль ребёнка")},text={Column {
        OutlinedTextField(name,{name=it.take(100)},label={Text("Имя")})
        TextButton(onClick={ val d=if(birthday.isBlank()) LocalDate.now() else LocalDate.parse(birthday); DatePickerDialog(context,{_,y,m,n->birthday=LocalDate.of(y,m+1,n).toString()},d.year,d.monthValue-1,d.dayOfMonth).apply { datePicker.maxDate=System.currentTimeMillis() }.show() }) { Text(if(birthday.isBlank()) "Указать дату рождения" else "Дата рождения: $birthday") }
    }},confirmButton={TextButton(enabled=name.isNotBlank(),onClick={save(Profile(name.trim(),birthday))}){Text("Сохранить")}},dismissButton={TextButton(onClick=dismiss){Text("Отмена")}})
}
