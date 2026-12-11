package ru.babycheck

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun ReportPeriodDialog(today: LocalDate, dismiss: () -> Unit, create: (ReportPeriod) -> Unit) {
    val context = LocalContext.current
    var first by rememberSaveable { mutableStateOf(today.minusDays(6)) }
    var last by rememberSaveable { mutableStateOf(today) }
    val valid = first <= last && last <= today

    fun pickDate(value: LocalDate, select: (LocalDate) -> Unit) {
        DatePickerDialog(context, { _, year, month, day -> select(LocalDate.of(year, month + 1, day)) },
            value.year, value.monthValue - 1, value.dayOfMonth).apply {
            datePicker.maxDate = System.currentTimeMillis()
        }.show()
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("PDF-отчёт для педиатра") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (days in listOf(7, 30)) {
                        val start = today.minusDays(days - 1L)
                        FilterChip(selected = first == start && last == today, onClick = {
                            first = start
                            last = today
                        }, label = { Text("$days дней") })
                    }
                }
                TextButton(onClick = { pickDate(first) { first = it } }) { Text("С ${first.format(reportDateFormat)}") }
                TextButton(onClick = { pickDate(last) { last = it } }) { Text("По ${last.format(reportDateFormat)}") }
                if (!valid) Text("Проверьте даты начала и окончания.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = { create(ReportPeriod(first, last)) }, enabled = valid) { Text("Сохранить PDF") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}
