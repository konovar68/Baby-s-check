package ru.babycheck

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun AgeAdviceView(profile: Profile, today: LocalDate, editProfile: () -> Unit) {
    val months = ageInMonths(profile.birthday, today)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Советы по возрасту", style = MaterialTheme.typography.titleLarge)
        if (months == null) {
            Text("Укажите дату рождения в профиле, чтобы увидеть советы по питанию и сну.")
            Button(onClick = editProfile) { Text("Открыть профиль") }
            return@Column
        }

        val years = months / 12
        val rest = months % 12
        val age = when {
            months == 0L -> "меньше месяца"
            years == 0L -> "$months мес."
            rest == 0L -> "$years г."
            else -> "$years г. $rest мес."
        }
        Text("Возраст ребёнка · $age", style = MaterialTheme.typography.bodyMedium)
        val advice = adviceForAge(months)
        if (advice == null) {
            Text("Советы доступны для детей до 18 лет.")
            return@Column
        }
        AdviceCard("Кормление", advice.feeding, advice.feedingSources)
        val napNote = if (advice.includesNaps) " с учётом дневного сна" else ""
        AdviceCard(
            "Сон",
            advice.sleep,
            listOf(sleepDurationSource, advice.sleepSource).distinct(),
            subtitle = "Ориентир на сутки · ${advice.sleepHours.first}–${advice.sleepHours.last} ч$napNote",
        )
    }
}

@Composable
private fun AdviceCard(title: String, body: String, sources: List<AdviceSource>, subtitle: String? = null) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            Text(body)
            sources.forEach { source ->
                TextButton(onClick = {
                    try {
                        uriHandler.openUri(source.url)
                    } catch (_: IllegalArgumentException) {
                        Toast.makeText(context, "Не удалось открыть источник", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(source.label) }
            }
        }
    }
}
