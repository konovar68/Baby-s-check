package ru.babycheck

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

private val careDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private fun displayCareDay(day: String) = LocalDate.parse(day).format(careDate)

private enum class CareSection(val label: String) {
    VACCINES("Прививки"), QUESTIONS("Педиатру"), PLANNER("Планер"), KIT("Аптечка")
}

@Composable
internal fun CareView(
    records: List<CareItem>,
    today: LocalDate,
    profile: Profile,
    busy: Boolean,
    save: (CareItem) -> Unit,
    delete: (CareItem) -> Unit,
    medicineKit: @Composable (Modifier) -> Unit,
    openPlannerDay: String?,
    clearPlannerDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { context.plannerNotifications.refresh() }
    }
    var section by rememberSaveable { mutableStateOf(CareSection.VACCINES) }
    var editing by remember { mutableStateOf<CareItem?>(null) }
    var removing by remember { mutableStateOf<CareItem?>(null) }
    var plannedDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    LaunchedEffect(openPlannerDay) {
        openPlannerDay?.let {
            section = CareSection.PLANNER
            plannedDay = LocalDate.parse(it).toEpochDay()
            clearPlannerDay()
        }
    }
    val newItem: (String, String, String) -> Unit = { kind, title, day ->
        editing = CareItem(UUID.randomUUID().toString(), kind, title, day)
    }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CareSection.entries.forEach { option ->
                FilterChip(section == option, { section = option }, label = { Text(option.label) })
            }
        }
        when (section) {
            CareSection.VACCINES -> VaccinesView(records, profile, today, busy, edit = { editing = it },
                add = { newItem(CARE_VACCINE, it, today.toString()) }, modifier = Modifier.weight(1f))
            CareSection.QUESTIONS -> {
                val questions = remember(records) {
                    records.filter { it.kind == CARE_QUESTION }.sortedWith(compareBy(CareItem::done, CareItem::title))
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("Вопросы педиатру", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = { newItem(CARE_QUESTION, "", "") }, enabled = !busy) { Text("Добавить вопрос") }
                        if (questions.isEmpty()) Text("Здесь можно собрать вопросы к следующему приёму.")
                    }
                    items(questions, key = CareItem::id) { record ->
                        CheckableCareCard(record, busy, { save(record.copy(done = it)) }, { editing = record })
                    }
                }
            }
            CareSection.PLANNER -> {
                val day = LocalDate.ofEpochDay(plannedDay)
                val appointments = remember(records) {
                    records.filter { it.kind == CARE_APPOINTMENT }.groupBy(CareItem::day)
                }
                val dayRecords = appointments[day.toString()].orEmpty()
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    item {
                        MarkedMonthCalendar(day, count = { appointments[it.toString()].orEmpty().size }) {
                            plannedDay = it.toEpochDay()
                        }
                    }
                    item {
                        Text(day.format(careDate), style = MaterialTheme.typography.titleMedium)
                        if (dayRecords.isEmpty()) Text("На этот день планов нет")
                        Button(onClick = { newItem(CARE_APPOINTMENT, "", day.toString()) }, enabled = !busy) {
                            Text("Добавить дело")
                        }
                    }
                    items(dayRecords, key = CareItem::id) { record ->
                        CheckableCareCard(record, busy, { save(record.copy(done = it)) }, { editing = record })
                    }
                }
            }
            CareSection.KIT -> medicineKit(Modifier.weight(1f))
        }
    }
    editing?.let { item ->
        key(item.id) {
            CareEditor(item, today, exists = records.any { it.id == item.id },
                dismiss = { editing = null }, remove = { removing = item; editing = null },
                save = {
                    save(it)
                    editing = null
                    if (it.remindBeforeMinutes != null && Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
        }
    }
    removing?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text("Удалить запись?") }, text = { Text(item.title) },
            confirmButton = { TextButton(onClick = { delete(item); removing = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun VaccinesView(
    records: List<CareItem>,
    profile: Profile,
    today: LocalDate,
    busy: Boolean,
    edit: (CareItem) -> Unit,
    add: (String) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val birth = remember(profile.birthday) { profile.birthday.takeIf(String::isNotBlank)?.let(LocalDate::parse) }
    var optional by rememberSaveable { mutableStateOf(false) }
    var allAges by rememberSaveable { mutableStateOf(false) }
    var hepatitisRiskGroup by rememberSaveable { mutableStateOf(false) }
    val vaccines = remember(records) { records.filter { it.kind == CARE_VACCINE }.associateBy(CareItem::id) }
    val known = remember { (nationalVaccineDoses + optionalVaccineDoses).mapTo(HashSet(), VaccineDose::recordId) }
    val extra = remember(vaccines) { vaccines.values.filter { it.id !in known }.sortedByDescending(CareItem::day) }
    val pendingDoses = if (optional) optionalVaccineDoses else nationalVaccineDoses.filter { dose ->
        val date = dose.plannedDate(birth)
        val applicable = dose.hepatitisRiskGroup == null || dose.hepatitisRiskGroup == hepatitisRiskGroup
        dose.recordId in vaccines || (applicable && (allAges || date == null || date <= today.plusMonths(3)))
    }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!optional, { optional = false }, label = { Text("Нацкалендарь РФ") })
                FilterChip(optional, { optional = true }, label = { Text("Обсудить с врачом") })
            }
            if (optional) {
                Text("Ротавирусную вакцинацию обсудите заранее. Число доз, интервалы и возрастные пределы зависят от препарата.")
            } else {
                Text("Памятка по приказу Минздрава России № 1122н от 06.12.2021. Индивидуальную схему и сроки уточняйте у педиатра.")
                TextButton(onClick = {
                    val url = Uri.parse("https://publication.pravo.gov.ru/")
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                    catch (_: android.content.ActivityNotFoundException) { }
                }) { Text("Официальный портал правовых актов") }
                if (birth == null) Text("Укажите дату рождения в профиле, чтобы увидеть даты по возрасту.")
                else FilterChip(allAges, { allAges = !allAges }, label = { Text("Все возрасты") })
                FilterChip(hepatitisRiskGroup, { hepatitisRiskGroup = !hepatitisRiskGroup },
                    label = { Text("Схема гепатита B для групп риска") })
                Text("Грипп · ежегодно с 6 месяцев")
                TextButton(onClick = { add("Грипп") }, enabled = !busy) { Text("Записать прививку от гриппа") }
            }
            OutlinedButton(onClick = { add("") }, enabled = !busy) { Text("Добавить свою прививку") }
        }
        items(pendingDoses, key = VaccineDose::key) { dose ->
            val saved = vaccines[dose.recordId]
            val date = dose.plannedDate(birth)?.format(careDate)
            val subtitle = if (date == null) dose.age else "${dose.age} · с $date"
            val record = saved ?: CareItem(dose.recordId, CARE_VACCINE, dose.title, today.toString())
            VaccineCard(record, subtitle, busy) { edit(record) }
        }
        if (extra.isNotEmpty()) item { Text("Мои записи", style = MaterialTheme.typography.titleMedium) }
        items(extra, key = CareItem::id) { record -> VaccineCard(record, null, busy) { edit(record) } }
    }
}

@Composable
private fun VaccineCard(record: CareItem, subtitle: String?, busy: Boolean, edit: () -> Unit) {
    Card(onClick = edit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Checkbox(record.done, onCheckedChange = null, enabled = !busy)
            Column(Modifier.weight(1f)) {
                Text(record.title, style = MaterialTheme.typography.titleMedium)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (record.done) Text("${displayCareDay(record.day)} · ${record.note}")
            }
        }
    }
}

@Composable
private fun CheckableCareCard(record: CareItem, busy: Boolean, toggle: (Boolean) -> Unit, edit: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(record.done, toggle, enabled = !busy)
            Column(Modifier.weight(1f)) {
                Text(listOf(record.time, record.title).filter(String::isNotBlank).joinToString(" · "))
                record.remindBeforeMinutes?.let { minutes ->
                    plannerLeadOptions[minutes]?.let { Text("Напоминание · $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (record.note.isNotBlank()) Text(record.note, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = edit, enabled = !busy) { Text("Изменить") }
        }
    }
}

@Composable
private fun CareEditor(
    item: CareItem,
    today: LocalDate,
    exists: Boolean,
    dismiss: () -> Unit,
    remove: () -> Unit,
    save: (CareItem) -> Unit,
) {
    val context = LocalContext.current
    val vaccine = item.kind == CARE_VACCINE
    val appointment = item.kind == CARE_APPOINTMENT
    val dateRequired = vaccine || appointment
    val builtIn = vaccine && item.id.startsWith(VACCINE_ID_PREFIX)
    var title by rememberSaveable { mutableStateOf(item.title) }
    var day by rememberSaveable { mutableStateOf(item.day.ifBlank { today.toString() }) }
    var time by rememberSaveable { mutableStateOf(item.time) }
    var note by rememberSaveable { mutableStateOf(item.note) }
    var reminder by rememberSaveable { mutableStateOf(item.remindBeforeMinutes) }
    var choosingReminder by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(when (item.kind) {
            CARE_VACCINE -> "Прививка"
            CARE_APPOINTMENT -> "Дело"
            else -> "Вопрос педиатру"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (builtIn) Text(title)
                else OutlinedTextField(title, { title = it.take(500) }, label = { Text(when (item.kind) {
                    CARE_QUESTION -> "Вопрос"
                    CARE_APPOINTMENT -> "Название, например «Бассейн»"
                    else -> "Название прививки"
                }) }, modifier = Modifier.fillMaxWidth())
                if (dateRequired) TextButton(onClick = {
                    val selected = LocalDate.parse(day)
                    DatePickerDialog(context, { _, y, m, d -> day = LocalDate.of(y, m + 1, d).toString() },
                        selected.year, selected.monthValue - 1, selected.dayOfMonth).apply {
                        if (vaccine) datePicker.maxDate = System.currentTimeMillis()
                    }.show()
                }) { Text("Дата · ${displayCareDay(day)}") }
                if (appointment) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            val selected = time.takeIf(String::isNotBlank)?.let(LocalTime::parse) ?: LocalTime.of(10, 0)
                            TimePickerDialog(context, { _, h, m -> time = LocalTime.of(h, m).toString() },
                                selected.hour, selected.minute, true).show()
                        }) { Text(time.ifBlank { "Указать время" }) }
                        if (time.isNotBlank()) TextButton(onClick = { time = ""; reminder = null }) { Text("Убрать время") }
                    }
                    if (time.isNotBlank()) {
                        Box {
                            OutlinedButton(onClick = { choosingReminder = true }) {
                                Text(reminder?.let { "Напомнить · ${plannerLeadOptions[it]}" } ?: "Без напоминания")
                            }
                            DropdownMenu(expanded = choosingReminder, onDismissRequest = { choosingReminder = false }) {
                                DropdownMenuItem(text = { Text("Без напоминания") }, onClick = {
                                    reminder = null
                                    choosingReminder = false
                                })
                                plannerLeadOptions.forEach { (minutes, label) ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = {
                                        reminder = minutes
                                        choosingReminder = false
                                    })
                                }
                            }
                        }
                        if (reminder != null && !context.diaryReminders.canNotify()) {
                            TextButton(onClick = {
                                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                            }) { Text("Настройки уведомлений") }
                        }
                    }
                }
                OutlinedTextField(note, { note = it.take(2000) }, label = { Text(if (vaccine) "Препарат" else "Заметка") },
                    modifier = Modifier.fillMaxWidth())
                if (exists) TextButton(onClick = remove) { Text("Удалить запись", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && (!vaccine || (note.isNotBlank() && LocalDate.parse(day) <= today)),
                onClick = {
                    save(item.copy(title = title.trim(), day = if (dateRequired) day else "", time = time,
                        note = note.trim(), done = vaccine || item.done, remindBeforeMinutes = reminder))
                },
            ) { Text(if (vaccine) "Сохранить прививку" else "Сохранить") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}
