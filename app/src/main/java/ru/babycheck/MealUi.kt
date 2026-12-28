package ru.babycheck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val mealClock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun rememberHistory(events: List<Event>): MealHistory {
    val store = LocalContext.current.diaryStore
    val change by store.dayChanges.collectAsState()
    val zone = ZoneId.systemDefault()
    return remember(events, change, zone) { MealHistory(events, zone, store::dayBounds) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, choose: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            FilterChip(selected == option, { choose(option) }, label = { Text(label(option)) })
        }
    }
}

private fun MealContext.description(at: Long): String {
    val time = wake?.let { "Подъём в ${diaryDate(it).format(mealClock)} · ${minutes(at)} мин назад" }
        ?: "Нет записи о пробуждении"
    val last = lastMilk?.let { " в ${diaryDate(it).format(mealClock)}" }.orEmpty()
    return "$time · ${milk?.title ?: "нет данных о молоке"}$last"
}

@Composable
internal fun MealFields(
    events: List<Event>, at: Long, id: String, meal: Meal?, appetite: Appetite?, milk: Milk?,
    selectMeal: (Meal?) -> Unit, selectAppetite: (Appetite?) -> Unit, selectMilk: (Milk?) -> Unit,
) {
    val history = rememberHistory(events)
    val context = remember(history, at, milk, id) { history.context(at, milk, id) }
    val automatic = remember(history, at, id) { history.context(at, excludeId = id) }
    Text("Приём пищи", style = MaterialTheme.typography.titleSmall)
    if (appetite != null && meal == null) Text("Выберите приём пищи для сравнения", color = MaterialTheme.colorScheme.primary)
    Choices(Meal.entries, meal, { it?.title.orEmpty() }) { selectMeal(if (meal == it) null else it) }
    Text("Как поели?", style = MaterialTheme.typography.titleSmall)
    Choices(Appetite.entries, appetite, { it?.title.orEmpty() }) { selectAppetite(if (appetite == it) null else it) }
    if (appetite == Appetite.REFUSED) Text(
        "Сохраним попытку. Продукты останутся без новых галочек, порцию и граммы не учитываем.",
        style = MaterialTheme.typography.bodySmall)
    Surface(color = Sky.surface, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text("После сна давали грудь или смесь?", style = MaterialTheme.typography.titleSmall)
            Text(automatic.description(at), style = MaterialTheme.typography.bodySmall)
            Choices(listOf(null) + Milk.entries, milk, { it?.title ?: "По дневнику" }, selectMilk)
            if (milk != null) Text("Уточнение только для этой попытки.", style = MaterialTheme.typography.bodySmall)
            if (meal != null) {
                val hint = remember(meal, history, at, id, milk) {
                    mealHint(mealWindows(history.attempts(meal, at, id)), context, at)
                }
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun AppetiteView(
    events: List<Event>, now: Long, busy: Boolean, edit: (Event) -> Unit, delete: (Event) -> Unit,
    meal: Meal, select: (Meal) -> Unit, reminders: () -> Unit, modifier: Modifier,
) {
    val history = rememberHistory(events)
    val timer by LocalContext.current.diaryStore.timer.collectAsState()
    val attempts = remember(history, meal, now / MINUTE_MS) { history.attempts(meal, now) }
    val windows = remember(attempts) { mealWindows(attempts) }
    val current = remember(history, now / MINUTE_MS) { history.context(now) }
    val sleeping = timer?.kind == SLEEP
    val hint = if (sleeping) null else mealHint(windows, current, now)
    val estimate = if (sleeping) null else typicalMealTime(windows, current)
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Choices(Meal.entries, meal, { it.title }, select) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Lilac.surface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${meal.title} · за 21 день", style = MaterialTheme.typography.titleLarge)
                    Text(if (sleeping) "Сейчас идёт сон" else current.description(now))
                    if (hint != null) Text(hint, style = MaterialTheme.typography.titleMedium)
                    else if (!sleeping) Text("Для подсказки нужна повторяющаяся картина минимум в 3 разных дня в похожих условиях.")
                    if (estimate != null && estimate >= now && diaryDate(estimate).toLocalDate() == diaryDate(now).toLocalDate()) {
                        Text("От сегодняшнего пробуждения это около ${diaryDate(estimate).format(mealClock)}.",
                            style = MaterialTheme.typography.titleMedium, color = Lilac.ink)
                    }
                    Text("Время — ориентир. Предлагайте еду, когда малыш бодр и проявляет интерес. Если отворачивается или закрывает рот, сделайте паузу.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = reminders) { Text("Настроить напоминания") }
                }
            }
        }
        item {
            Text("После пробуждения", style = MaterialTheme.typography.titleMedium)
            Text("Сравниваем один приём пищи и одинаковые отметки о молоке. Это наблюдения, по ним нельзя установить причину отказа.", style = MaterialTheme.typography.bodySmall)
            if (attempts.isEmpty()) Text("При записи выберите «${meal.title}» и отметьте, как поели. Здесь появятся результаты.")
        }
        items(windows) { window ->
            val tint = when {
                window.frequent(Appetite.WELL) -> Mint
                window.frequent(Appetite.REFUSED) -> Peach
                else -> Sky
            }
            Surface(color = tint.surface, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(window.label, style = MaterialTheme.typography.titleMedium)
                    Text("${window.milk?.title ?: "Молоко не указано"} · ${window.days} дн.", color = tint.ink)
                    Text(window.totals, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (attempts.isNotEmpty()) item {
            val missing = attempts.count { it.context.wake == null }
            Text("Все попытки · ${attempts.size}", style = MaterialTheme.typography.titleMedium)
            if (missing > 0) Text("Без времени подъёма · $missing. Эти записи не участвуют в сравнении.")
        }
        items(attempts, key = { it.event.id }) { row ->
            Column {
                Text(row.context.description(row.event.start), style = MaterialTheme.typography.bodySmall)
                DiaryEntryCard(row.event, busy, edit, delete)
            }
        }
    }
}
