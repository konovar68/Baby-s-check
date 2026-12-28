package ru.babycheck

import android.app.DatePickerDialog
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64

internal fun SharedPreferences.readProfile() = Profile(
    getString("name", "Малыш")!!, getString("birthday", "")!!,
    getString("growthSex", "")!!, getString("avatar", "")!!,
)

internal fun SharedPreferences.writeProfile(profile: Profile) {
    edit().putString("name", profile.name).putString("birthday", profile.birthday)
        .putString("growthSex", profile.growthSex).putString("avatar", profile.avatar).apply()
}

@Composable
internal fun ProfilePhoto(photo: String, modifier: Modifier) {
    val bitmap = remember(photo) {
        runCatching { decodeMedicalBitmap(Base64.getDecoder().decode(photo), 384)?.asImageBitmap() }.getOrNull()
    }
    if (bitmap == null) {
        DiarySticker(DiaryGlyph.PROFILE, Rose, modifier)
    } else {
        Image(bitmap, "Фото малыша", modifier.clip(CircleShape), contentScale = ContentScale.Crop)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileEditor(profile: Profile, dismiss: () -> Unit, save: (Profile) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var birthday by remember { mutableStateOf(profile.birthday) }
    var sex by remember { mutableStateOf(profile.growthSex) }
    var photo by remember { mutableStateOf(profile.avatar) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            error = false
            try {
                photo = withContext(Dispatchers.IO) {
                    Base64.getEncoder().encodeToString(preparePhoto(context, uri, 384)).also { require(it.length <= 512_000) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally { loading = false }
        }
    }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("Профиль ребёнка") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfilePhoto(photo, Modifier.size(72.dp))
                    Column {
                        TextButton(onClick = {
                            try { picker.launch("image/*") } catch (_: android.content.ActivityNotFoundException) { error = true }
                        }, enabled = !loading) { Text(if (photo.isEmpty()) "Добавить фото" else "Заменить фото") }
                        if (photo.isNotEmpty()) TextButton(onClick = { photo = ""; error = false }, enabled = !loading) { Text("Убрать фото") }
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error) Text("Не удалось открыть фото. Попробуйте другое.", color = MaterialTheme.colorScheme.error)
                Text("Миниатюра появится на главной и в полной резервной копии.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it.take(100) }, label = { Text("Имя") }, singleLine = true)
                TextButton(onClick = {
                    val d = if (birthday.isBlank()) LocalDate.now() else LocalDate.parse(birthday)
                    DatePickerDialog(context, { _, y, m, n -> birthday = LocalDate.of(y, m + 1, n).toString() },
                        d.year, d.monthValue - 1, d.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                }) {
                    Text(if (birthday.isBlank()) "Указать дату рождения"
                        else "Дата рождения · " + LocalDate.parse(birthday).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
                }
                Text("Таблицы роста и веса ВОЗ", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("girl" to "Девочки", "boy" to "Мальчики", "" to "Без сравнения").forEach { (key, label) ->
                        FilterChip(sex == key, { sex = key }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !loading, onClick = {
                save(Profile(name.trim(), birthday, sex, photo))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}
