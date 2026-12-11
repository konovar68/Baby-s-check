package ru.babycheck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WellbeingView(
    events: List<Event>,
    busy: Boolean,
    add: (String) -> Unit,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    val records = remember(events) { events.filter { it.kind in wellbeingKinds } }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            Text("Дневник самочувствия", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { add(TEMPERATURE) }, enabled = !busy) { Text(TEMPERATURE) }
                OutlinedButton(onClick = { add(SYMPTOM) }, enabled = !busy) { Text(SYMPTOM) }
                OutlinedButton(onClick = { add(MEDICINE_GIVEN) }, enabled = !busy) { Text("Записать лекарство") }
            }
            if (records.isEmpty()) Text("Записей пока нет")
        }
        items(records, key = Event::id) { DiaryEntryCard(it, busy, edit, delete) }
    }
}

@Composable
internal fun MedicineNamePicker(medicines: List<MedicineItem>, select: (String) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { choosing = true }) { Text("Выбрать из аптечки") }
        DropdownMenu(choosing, onDismissRequest = { choosing = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            medicines.forEach { item ->
                val label = listOf(item.name, item.form).filter(String::isNotBlank).joinToString(" · ")
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    select(label)
                    choosing = false
                })
            }
        }
    }
}
