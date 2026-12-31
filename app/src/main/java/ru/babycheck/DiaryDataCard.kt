package ru.babycheck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal const val IMPORT_RECEIPT = "lastImportReceipt"

internal data class ImportCounts(val total: Int, val added: Int, val changed: Int) {
    val skipped get() = total - added - changed
    operator fun plus(other: ImportCounts) =
        ImportCounts(total + other.total, added + other.added, changed + other.changed)
}

internal fun importReceipt(at: LocalDateTime, counts: ImportCounts, profileRestored: Boolean): String {
    val time = at.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
    val profile = if (profileRestored) "Профиль восстановлен" else "Профиль оставлен без изменений"
    return "Последний импорт · $time\nДобавлено ${counts.added} · Обновлено ${counts.changed} · Пропущено ${counts.skipped}\n$profile"
}

@Composable
internal fun DiaryDataCard(
    profile: Profile, events: List<Event>, care: List<CareItem>, medicines: Int,
    medical: Int, ready: Boolean, receipt: String?,
) {
    var showChanges by rememberSaveable { mutableStateOf(false) }
    val version = stringResource(R.string.diary_launcher_name) + " · " + BuildConfig.VERSION_NAME
    Surface(color = Mint.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(version, style = MaterialTheme.typography.titleMedium, color = Mint.ink)
            if (ready) {
                val teeth = remember(care) { toothRecords(care).size }
                val plans = remember(care) { care.count { it.kind in setOf(CARE_QUESTION, CARE_VACCINE, CARE_APPOINTMENT) } }
                val lastEvent = remember(events) { events.maxOfOrNull(Event::start)?.let { diaryTimestamp(it) } }
                Text("Профиль · ${profile.name}", style = MaterialTheme.typography.titleSmall)
                Text("События · ${events.size}    Зубы · $teeth из ${babyTeeth.size}")
                Text("Умелки · ${care.count { it.kind == CARE_SKILL }}    Размеры · ${care.count { it.kind == CARE_SIZE }}")
                Text("Планы · $plans    Аптечка · $medicines    Медкарта · $medical")
                if (lastEvent != null) {
                    Text("Последнее событие · $lastEvent", style = MaterialTheme.typography.bodySmall)
                } else if (care.isEmpty() && medicines == 0 && medical == 0) {
                    Text("Переносите дневник? Выберите «Восстановить из копии» ниже и проверьте профиль перед импортом.")
                }
                if (receipt != null) {
                    HorizontalDivider()
                    Text(receipt, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Text("Загружаем записи…")
            }
            TextButton(onClick = { showChanges = true }) { Text("Что нового") }
        }
    }
    if (showChanges) {
        AlertDialog(
            onDismissRequest = { showChanges = false },
            title = { Text("Что нового в дневнике") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("0.3.26 · Прогноз сна", style = MaterialTheme.typography.titleMedium)
                    Text("Отсчёт начинается с последнего пробуждения, даже если утренний подъём пропущен. После расчётного времени видно, сколько уже прошло. Интервал можно настроить на главной.")
                    Text("0.3.25 · Прогулки", style = MaterialTheme.typography.titleMedium)
                    Text("На экране «Сегодня» запустите прогулку. Если малыш уснёт, включите таймер сна отдельно. Завершайте их в любом порядке. В сводке видно, сколько времени на улице малыш спал.")
                    Text("0.3.24 · Компактные виджеты сна", style = MaterialTheme.typography.titleMedium)
                    Text("«Сон» занимает 2×2 ячейки. Карандаш открывает ручную запись. «Таймер сна» помещается в один ряд 2×1. Если старый виджет остался большим, зажмите его и потяните за края или добавьте заново.")
                    Text("0.3.23 · Прикорм и аппетит", style = MaterialTheme.typography.titleMedium)
                    Text("Отмечайте завтрак, обед, ужин и перекусы, как поели и было ли молоко после сна. В разделе «Прикорм → Аппетит» можно сравнить попытки и настроить напоминания. Отказ не засчитывается как проба продукта.")
                    Text("0.3.22 · Как растёт малыш", style = MaterialTheme.typography.titleMedium)
                    Text("Прогноз сна учитывает номер бодрствования. В меню появились «Умелки» и «Размеры». В профиле можно добавить фото и выбрать таблицы ВОЗ для графиков роста и веса.")
                    Text("0.3.21 · Чек-лист прикорма", style = MaterialTheme.typography.titleMedium)
                    Text("При записи прикорма видно, какие продукты получат галочки. В «Продуктах» можно показать только отмеченные позиции.")
                    Text("0.3.20 · Свои продукты", style = MaterialTheme.typography.titleMedium)
                    Text("В разделе «Прикорм» добавьте свой продукт заранее или сразу запишите пробу. Название можно перенести из поиска.")
                    Text("0.3.19 · Дневной режим", style = MaterialTheme.typography.titleMedium)
                    Text("На экранах «Сегодня» и «Графики» дневные сны и бодрствование считаются с подъёма. С экрана «Сегодня» можно добавить таймер сна на рабочий стол.")
                    Text("0.3.18 · Данные", style = MaterialTheme.typography.titleMedium)
                    Text("Сверьте число записей и дату последнего события. После следующего импорта здесь появится отчёт по всем разделам. Повторно переносить записи не нужно.")
                    Text("0.3.17 · Прикорм", style = MaterialTheme.typography.titleMedium)
                    Text("В каталоге появились новые продукты. Во вкладке «Аллергены» можно искать продукты по названию.")
                    Text("0.3.16 · Зубы", style = MaterialTheme.typography.titleMedium)
                    Text("Нажмите на зуб в разделе «Зубы», чтобы отметить дату. Укажите дату рождения в профиле для подсказок по возрасту.")
                }
            },
            confirmButton = { TextButton(onClick = { showChanges = false }) { Text("Понятно") } },
        )
    }
}
