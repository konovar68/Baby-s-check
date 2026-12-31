package ru.babycheck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter

private val historyDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
internal fun FoodHistoryView(
    events: List<Event>,
    busy: Boolean,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    val products = remember(events) { foodHistory(events) }
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val found = remember(products, query) {
        products.filter { product ->
            product.product.contains(query.trim(), ignoreCase = true) ||
                product.events.any { it.foodObservation?.ingredients.orEmpty().any { name -> name.contains(query.trim(), ignoreCase = true) } }
        }
    }

    LazyColumn(modifier.fillMaxWidth().testTag("food-history-list"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Text("История прикорма", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(query, { query = it.take(100) }, label = { Text("Найти продукт") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (found.isEmpty()) item { Text(if (products.isEmpty()) "Записей пока нет" else "Подходящих записей нет") }
        found.forEach { product ->
            item(key = "group:${product.product}") {
                val reaction = product.events.any { it.foodObservation?.reaction == true }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
                    if (reaction) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(product.product, style = MaterialTheme.typography.titleMedium)
                        Text("Первый раз · ${diaryDate(product.first).format(historyDate)}")
                        Text("Последний раз · ${diaryDate(product.latest).format(historyDate)} · Записей ${product.events.size}")
                        if (reaction) Text("Есть запись с реакцией", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { expanded = if (expanded == product.product) null else product.product }) {
                            Text(if (expanded == product.product) "Свернуть" else "Показать кормления и реакции")
                        }
                    }
                }
            }
            if (expanded == product.product) {
                items(product.events, key = Event::id) { DiaryEntryCard(it, busy, edit, delete) }
            }
        }
    }
}

@Composable
internal fun FoodObservationSummary(event: Event) {
    val food = event.foodObservation ?: return
    if (food.mealSummary.isNotBlank()) Text(food.mealSummary, style = MaterialTheme.typography.titleSmall)
    if (food.reaction) Text("Отмечена реакция", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
    if (food.ingredients.isNotEmpty()) Text("Ингредиенты · ${food.ingredients.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
    if (food.portion.isNotBlank()) Text("Порция · ${food.portion}", style = MaterialTheme.typography.bodyMedium)
}
