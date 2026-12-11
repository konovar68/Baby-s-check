package ru.babycheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun DiarySearchView(
    events: List<Event>,
    busy: Boolean,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    close: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var matches by remember(events, query) { mutableStateOf<List<Event>?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(events, query) {
        val searchQuery = query
        if (searchQuery.isNotBlank()) {
            delay(180)
            matches = withContext(Dispatchers.Default) { searchDiaryEvents(events, searchQuery) }
        }
    }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Поиск по истории", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = close) { Text("Закрыть") }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Тип события, продукт или заметка") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        val results = matches
        when {
            query.isBlank() -> Text("Поиск по записям за все даты", Modifier.padding(vertical = 12.dp))
            results == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            results.isEmpty() -> Text("Записи не найдены", Modifier.padding(vertical = 12.dp))
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(results, key = Event::id) { event ->
                    DiaryEntryCard(event, busy, edit, delete)
                }
            }
        }
    }
}

@Composable
internal fun DiaryEntryCard(event: Event, busy: Boolean, edit: (Event) -> Unit, delete: (Event) -> Unit) {
    val reaction = event.foodObservation?.reaction == true
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
        if (reaction) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Column(Modifier.padding(12.dp)) {
            Text(eventKindLabel(event.kind), style = MaterialTheme.typography.titleMedium)
            val interval = event.end?.let { " → ${diaryTimestamp(it)} · ${diaryDuration(it - event.start)}" }.orEmpty()
            Text(diaryTimestamp(event.start) + interval, style = MaterialTheme.typography.bodySmall)
            if (event.detail.isNotBlank()) Text(if (event.kind == DIAPER) diaperTypeLabel(event.detail) else event.detail)
            FoodObservationSummary(event)
            event.value?.let { value ->
                val unit = when (event.kind) {
                    "Рост" -> "см"
                    "Вес" -> "кг"
                    FORMULA -> "мл"
                    TEMPERATURE -> "°C"
                    else -> "г"
                }
                val shownValue = if (event.kind == TEMPERATURE) value.toString().replace('.', ',') else value.toString()
                Text("$shownValue $unit")
            }
            if (event.dose.isNotBlank()) Text("Дано · ${event.dose}")
            if (event.note.isNotBlank()) Text(event.note)
            Row {
                TextButton(onClick = { edit(event) }, enabled = !busy) { Text("Изменить") }
                TextButton(onClick = { delete(event) }, enabled = !busy) { Text("Удалить") }
            }
        }
    }
}
