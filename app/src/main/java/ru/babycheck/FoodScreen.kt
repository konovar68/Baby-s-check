package ru.babycheck

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class FoodTab(val label: String) {
    PRODUCTS("Продукты"), ALLERGENS("Аллергены"), CALENDAR("Календарь"), HISTORY("История"), APPETITE("Аппетит")
}

private val foodDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodScreen(
    events: List<Event>,
    today: LocalDate,
    busy: Boolean,
    customFoods: List<String>,
    saveCustomFoods: (List<String>) -> Unit,
    add: (LocalDate, String) -> Unit,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
    recordMeal: (Meal) -> Unit = { add(today, "") },
    reminders: () -> Unit = {},
) {
    var meal by rememberSaveable { mutableStateOf(Meal.LUNCH) }
    val foods = remember(events) { events.filter { it.kind == SOLIDS } }
    val traces = remember(foods, customFoods) { productObservations(foods, customFoods) }
    val checklist = remember(traces, customFoods) { FoodChecklist(traces, customFoods) }
    var selected by rememberSaveable { mutableStateOf(FoodTab.PRODUCTS) }
    var calendarDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val day = minOf(LocalDate.ofEpochDay(calendarDay), today)

    Column(modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FoodTab.entries.forEach { tab ->
                FilterChip(selected == tab, { selected = tab }, label = { Text(tab.label) })
            }
        }
        Button(
            onClick = {
                if (selected == FoodTab.APPETITE) recordMeal(meal)
                else add(if (selected == FoodTab.CALENDAR) day else today, "")
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        ) { Text(if (selected == FoodTab.APPETITE) "＋ Записать · ${meal.title}" else "＋ Записать прикорм") }
        when (selected) {
            FoodTab.PRODUCTS -> ProductChecklist(
                checklist, traces, busy, open = { opened = it }, mark = { add(today, it) },
                saveProduct = { saveCustomFoods(customFoods + it) }, modifier = Modifier.weight(1f).imePadding(),
            )
            FoodTab.ALLERGENS -> AllergenChecklist(checklist, traces, busy, { opened = it }, Modifier.weight(1f).imePadding())
            FoodTab.CALENDAR -> FoodCalendar(foods, day, today, busy, { calendarDay = it.toEpochDay() }, edit, delete, Modifier.weight(1f))
            FoodTab.APPETITE -> AppetiteView(events, now, busy, edit, delete, meal, { meal = it }, reminders, Modifier.weight(1f))
            FoodTab.HISTORY -> FoodHistoryView(foods, busy, edit, delete, Modifier.weight(1f).imePadding())
        }
    }

    opened?.let { name ->
        val product = matchingProduct(name) ?: FoodProduct(name, "🥣")
        FoodProductDialog(
            product, traces[foodProductKey(name)], busy,
            add = { opened = null; add(today, name) },
            edit = { opened = null; edit(it) },
            delete = { opened = null; delete(it) },
            removeProduct = if (name in customFoods && foodProductKey(name) !in traces) {
                { saveCustomFoods(customFoods - name); opened = null }
            } else null,
            dismiss = { opened = null },
        )
    }
}

@Composable
private fun ProductChecklist(
    checklist: FoodChecklist,
    traces: Map<String, ProductObservations>,
    busy: Boolean,
    open: (String) -> Unit,
    mark: (String) -> Unit,
    saveProduct: (String) -> Unit,
    modifier: Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var triedOnly by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var showCategories by remember { mutableStateOf(false) }
    val searching = query.isNotBlank()
    val activeCategory = category?.takeIf { title -> !searching && checklist.categories.any { it.title == title } }
    val visible = remember(checklist, activeCategory, query, triedOnly) {
        checklist.categories.filter { activeCategory == null || it.title == activeCategory }.mapNotNull { group ->
            val found = if (!searching || matchesCatalogueQuery(group.title, query)) group.products
                else group.products.filter { matchesCatalogueQuery(it, query) }
            val shown = if (triedOnly) found.filter { foodProductKey(it.name) in traces } else found
            if (shown.isEmpty()) null else group to shown
        }
    }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "search") {
            FoodCatalogueSearch(query, { query = it }, "Найти продукт")
            FilterChip(
                selected = triedOnly, onClick = { triedOnly = !triedOnly },
                label = { Text("Только отмеченные · ${checklist.overall.tried}") },
            )
            if (!searching || checklist.find(query) == null) {
                OutlinedButton(onClick = { adding = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("＋ Добавить свой продукт")
                }
            }
        }
        if (!searching) {
            item(key = "summary") { ChecklistSummary(checklist) }
            item(key = "filter") {
                Box {
                    TextButton(onClick = { showCategories = true }) { Text(activeCategory ?: "Все категории") }
                    DropdownMenu(showCategories, { showCategories = false }, modifier = Modifier.heightIn(max = 400.dp)) {
                        DropdownMenuItem(text = { Text("Все категории") }, onClick = { category = null; showCategories = false })
                        checklist.categories.forEach { group ->
                            DropdownMenuItem(text = { Text(group.title) }, onClick = { category = group.title; showCategories = false })
                        }
                    }
                }
            }
        }
        if (visible.isEmpty()) item {
            Text(if (triedOnly) "Нет отмеченных продуктов по этому фильтру." else "Такого продукта пока нет. Добавьте его в свой список.")
        }
        visible.forEach { (group, shownProducts) ->
            item(key = "category:${group.title}") {
                FoodProgressLine(group.title, checklist.progress(group.products))
            }
            items(shownProducts, key = { "product:${foodProductKey(it.name)}" }) { product ->
                val trace = traces[foodProductKey(product.name)]
                FoodChecklistRow(product, trace, busy, { open(product.name) },
                    summary = if (trace == null && matchingProduct(product.name) == null) "В списке · проба ещё не записана" else null,
                    mark = { mark(product.name) })
            }
        }
    }
    if (adding) {
        NewFoodDialog(
            initial = query.trim(), checklist = checklist, busy = busy,
            dismiss = { adding = false },
            open = { adding = false; open(it) },
            save = { name, record ->
                saveProduct(name)
                adding = false
                category = null
                triedOnly = false
                query = name
                if (record) mark(name)
            },
        )
    }
}

@Composable
private fun NewFoodDialog(
    initial: String, checklist: FoodChecklist, busy: Boolean, dismiss: () -> Unit,
    open: (String) -> Unit, save: (String, Boolean) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var record by rememberSaveable { mutableStateOf(false) }
    val trimmed = name.trim()
    val existing = remember(checklist, trimmed) { checklist.find(trimmed) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Свой продукт") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(100) },
                    label = { Text("Название продукта") }, placeholder = { Text("Например, кервель") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (existing != null) {
                    Text("В списке уже есть «${existing.name}».")
                } else {
                    Text("Продукт появится в категории «Свои продукты». Галочка появится после записи пробы.")
                    Row(
                        Modifier.fillMaxWidth().toggleable(record, role = Role.Checkbox) { record = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(record, onCheckedChange = null, modifier = Modifier.size(48.dp))
                        Text("Сразу записать пробу")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && trimmed.isNotEmpty(),
                onClick = { if (existing == null) save(trimmed, record) else open(existing.name) },
            ) { Text(if (existing != null) "Открыть" else if (record) "Добавить и продолжить" else "Добавить") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun FoodCatalogueSearch(query: String, onQuery: (String) -> Unit, label: String) {
    OutlinedTextField(
        query, { onQuery(it.take(100)) }, singleLine = true, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQuery("") }, modifier = Modifier.semantics { contentDescription = "Очистить поиск" }) {
                    DiaryIcon(DiaryGlyph.CLOSE, MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else null,
    )
}

@Composable
private fun AllergenChecklist(
    checklist: FoodChecklist,
    traces: Map<String, ProductObservations>,
    busy: Boolean,
    open: (String) -> Unit,
    modifier: Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf<AllergenGroup?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val searching = query.isNotBlank()
    val visible = remember(checklist, query) {
        AllergenGroup.entries.mapNotNull { group ->
            val products = checklist.allergensByGroup[group].orEmpty()
            val found = if (!searching || matchesCatalogueQuery(group.title, query)) products
                else products.filter { matchesCatalogueQuery(it, query) }
            if (found.isEmpty()) null else group to found
        }
    }
    val zone = ZoneId.systemDefault()
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "search") { FoodCatalogueSearch(query, { query = it }, "Найти аллерген") }
        if (!searching) {
            item(key = "summary") {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Peach.surface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Аллергены", style = MaterialTheme.typography.titleLarge)
                        FoodProgressLine("Продукты с отметками", checklist.allergens, Peach.ink)
                        FoodProgressLine("Группы с отметками", checklist.allergenGroups, Peach.ink)
                    }
                }
            }
            item(key = "instructions") {
                Text("Для каждого продукта есть три отметки о пробах и четвёртая для повторного наблюдения. Шаги заполняются по фактическим датам.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (visible.isEmpty()) item { Text("Подходящих аллергенов нет") }
        visible.forEach { (group, shownProducts) ->
            val showProducts = searching || expanded == group
            item(key = "allergen:${group.name}") {
                val progress = checklist.progress(checklist.allergensByGroup.getValue(group))
                val groupClick = if (searching) Modifier else Modifier.clickable(role = Role.Button) {
                    expanded = if (showProducts) null else group
                }
                Card(modifier = Modifier.fillMaxWidth().then(groupClick),
                    colors = CardDefaults.cardColors(containerColor = if (showProducts) Lilac.surface else MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(group.emoji, style = MaterialTheme.typography.headlineSmall)
                        Column(Modifier.weight(1f)) {
                            Text(group.title, style = MaterialTheme.typography.titleMedium)
                            Text("Попробовали · ${progress.tried} из ${progress.total}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (!searching) DiaryIcon(DiaryGlyph.CHEVRON, Lilac.ink)
                    }
                }
            }
            if (showProducts) {
                items(shownProducts, key = { "allergen-product:${foodProductKey(it.name)}" }) { product ->
                    val trace = traces[foodProductKey(product.name)]
                    val count = trace?.individualDays(zone).orEmpty().size
                    val summary = if (count == 4 && trace?.reaction == false) "🎉 Четыре наблюдения записаны"
                        else "Отметок · $count из 4"
                    FoodChecklistRow(product, trace, busy, { open(product.name) }, summary)
                }
            }
        }
        if (!searching) item(key = "sources") {
            AllergenSource("Девять групп · FDA", "https://www.fda.gov/food/nutrition-food-labeling-and-critical-foods/food-allergies")
            AllergenSource("Моллюски · перечень ЕС", "https://eur-lex.europa.eu/eli/reg/2011/1169/oj/eng")
        }
    }
}

@Composable
private fun AllergenSource(label: String, url: String) {
    val context = LocalContext.current
    TextButton(onClick = {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) { }
    }) { Text(label) }
}

@Composable
private fun ChecklistSummary(checklist: FoodChecklist) {
    val progress = checklist.overall
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Lilac.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Попробовали ${progress.tried} из ${progress.total}", style = MaterialTheme.typography.titleLarge)
            LinearProgressIndicator(
                progress = { progress.fraction }, modifier = Modifier.fillMaxWidth(),
                color = Lilac.ink, trackColor = Lilac.sticker,
            )
            FoodProgressLine("Обычные из списка", checklist.ordinary, Lilac.ink)
            FoodProgressLine("Из списка аллергенов", checklist.allergens, Lilac.ink)
            FoodProgressLine("Свои продукты", checklist.own, Lilac.ink)
            Text("Список для записей о прикорме. Форму подачи подбирают по возрасту.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FoodProgressLine(title: String, progress: FoodProgress, color: Color = MaterialTheme.colorScheme.primary) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("${progress.tried} из ${progress.total}", style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun FoodChecklistRow(
    product: FoodProduct,
    trace: ProductObservations?,
    busy: Boolean,
    open: () -> Unit,
    summary: String? = null,
    mark: (() -> Unit)? = null,
) {
    val tried = trace != null
    val reaction = trace?.reaction == true
    Card(
        onClick = open, enabled = !busy,
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (tried) "Есть запись" else "Пока не отмечено" },
        colors = CardDefaults.cardColors(containerColor = when {
            reaction -> MaterialTheme.colorScheme.errorContainer
            tried -> Mint.surface
            else -> MaterialTheme.colorScheme.surface
        }),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Checkbox(checked = tried, onCheckedChange = if (mark == null) null else {
                { if (tried) open() else mark() }
            }, enabled = !busy)
            Text(product.emoji, style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(product.name, style = MaterialTheme.typography.titleMedium)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall)
                if (reaction) Text("Есть запись с реакцией", color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.labelMedium)
            }
            DiaryIcon(DiaryGlyph.CHEVRON, if (reaction) MaterialTheme.colorScheme.error else Lilac.ink, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun FoodProductDialog(
    product: FoodProduct,
    trace: ProductObservations?,
    busy: Boolean,
    add: () -> Unit,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    removeProduct: (() -> Unit)?,
    dismiss: () -> Unit,
) {
    val days = trace?.individualDays(ZoneId.systemDefault()).orEmpty()
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("${product.emoji}  ${product.name}") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (product.allergen != null) item {
                    Text("Пробы отдельного продукта", style = MaterialTheme.typography.titleMedium)
                    listOf("Проба 1", "Проба 2", "Проба 3", "Повторное наблюдение").forEachIndexed { index, label ->
                        val date = days.getOrNull(index)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Checkbox(date != null, onCheckedChange = null)
                            Text(listOfNotNull(label, date?.format(foodDate)).joinToString(" · "))
                        }
                    }
                    if (days.size == 4 && trace?.reaction == false) {
                        Text("🎉 Отлично, четыре наблюдения записаны!", color = Mint.ink, style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (trace?.reaction == true) item {
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            "Этот продукт был в записи с реакцией. Перед повторной пробой обсудите её с педиатром.",
                            Modifier.padding(10.dp), style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (trace == null && product.allergen == null) item { Text("Пока без записей") }
                if (removeProduct != null) item {
                    TextButton(onClick = removeProduct, enabled = !busy) { Text("Убрать из списка") }
                }
                items(trace?.events.orEmpty(), key = Event::id) { DiaryEntryCard(it, busy, edit, delete) }
            }
        },
        confirmButton = { TextButton(onClick = add, enabled = !busy) { Text("Записать наблюдение") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun FoodCalendar(
    foods: List<Event>,
    day: LocalDate,
    today: LocalDate,
    busy: Boolean,
    select: (LocalDate) -> Unit,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    modifier: Modifier,
) {
    val zone = ZoneId.systemDefault()
    val dated = remember(foods, zone) { foods.groupBy { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() } }
    val marked = remember(dated) { dated.filterValues { entries -> entries.any { it.foodObservation?.reaction == true } }.keys }
    val records = dated[day].orEmpty()
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            MarkedMonthCalendar(day, today, count = { dated[it].orEmpty().size }, reaction = { it in marked }, select = select)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FoodDateLegend("Запись", MaterialTheme.colorScheme.primary)
                FoodDateLegend("Отмечена реакция", MaterialTheme.colorScheme.error)
            }
        }
        item {
            Text(day.format(foodDate), style = MaterialTheme.typography.titleMedium)
            if (records.isEmpty()) Text("За этот день записей нет")
        }
        items(records, key = Event::id) { DiaryEntryCard(it, busy, edit, delete) }
    }
}

@Composable
private fun FoodDateLegend(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.labelSmall)
    }
}
