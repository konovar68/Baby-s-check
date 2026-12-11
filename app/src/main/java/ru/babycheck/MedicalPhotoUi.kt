package ru.babycheck

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MedicalCameraFileProvider : FileProvider()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MedicalPhotoEditor(edit: MedicalEdit, saving: Boolean, working: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var captureName by rememberSaveable { mutableStateOf<String?>(null) }
    var showScan by rememberSaveable { mutableStateOf(false) }
    val cameraDir = remember(context) { File(context.cacheDir, "medical-camera") }
    val canAdd = !busy && !saving && edit.photos.size < MAX_MEDICAL_PAGES

    fun process(uris: List<Uri>, temporary: File? = null) {
        if (uris.isEmpty()) {
            temporary?.delete()
            return
        }
        val additional = MAX_MEDICAL_PAGES - edit.photos.size
        if (additional <= 0) {
            temporary?.delete()
            return
        }
        busy = true
        working(true)
        message = null
        scope.launch {
            try {
                val pages = withContext(Dispatchers.IO) {
                    uris.take(additional).mapNotNull { uri ->
                        try { prepareMedicalPhoto(context, uri) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    }
                }
                edit.photos = edit.photos + pages
                message = when {
                    pages.isEmpty() -> "Не удалось открыть выбранное фото."
                    pages.size < minOf(uris.size, additional) -> "Некоторые фото не удалось открыть."
                    uris.size > additional -> "К записи можно приложить до $MAX_MEDICAL_PAGES фото."
                    else -> null
                }
            } finally {
                temporary?.delete()
                busy = false
                working(false)
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { process(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = captureName?.let { File(cameraDir, it) }
        captureName = null
        if (file != null && success && file.length() > 0) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.medical-camera", file)
            process(listOf(uri), file)
        } else file?.delete()
    }

    Text("Фото документов", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { gallery.launch("image/*") }, enabled = canAdd) { Text("Выбрать фото") }
        OutlinedButton(onClick = {
            try {
                cameraDir.mkdirs()
                val file = File.createTempFile("capture-", ".jpg", cameraDir)
                captureName = file.name
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.medical-camera", file))
            } catch (_: Exception) {
                captureName?.let { File(cameraDir, it).delete() }
                captureName = null
                message = "Камера недоступна. Можно выбрать готовое фото."
            }
        }, enabled = canAdd) { Text("Снять страницу") }
    }
    val removePage: ((Int) -> Unit)? = if (!busy && !saving) {
        { index -> edit.photos = edit.photos.filterIndexed { current, _ -> current != index } }
    } else null
    MedicalPhotoButtons(edit.photos, remove = removePage)
    if (edit.photos.isNotEmpty()) TextButton(
        enabled = !busy && !saving,
        onClick = {
            busy = true
            working(true)
            message = null
            val pages = edit.photos
            scope.launch {
                try {
                    val raw = withContext(Dispatchers.Default) { recognizeMedicalPhotos(context, pages) }
                    if (raw.isBlank()) {
                        message = "Текст не распознан. Попробуйте более чёткое фото."
                    } else {
                        val record = edit.record
                        val found = medicalScanDraft(raw, record.kind)
                        val existingNames = record.values.map { it.name.lowercase() }.toSet()
                        val foundValues = found.values.associateBy { it.name.lowercase() }
                        val updated = record.values.map { value ->
                            if (value.result.isBlank()) foundValues[value.name.lowercase()] ?: value else value
                        } + found.values.filter { it.name.lowercase() !in existingNames }
                        edit.record = record.copy(
                            title = record.title.ifBlank { found.specialist.orEmpty() },
                            conclusion = record.conclusion.ifBlank { found.conclusion },
                            recommendations = record.recommendations.ifBlank { found.recommendations },
                            values = updated.take(40),
                            scanText = raw,
                        )
                        showScan = true
                        message = "Сверьте распознанный текст, показатели и дозировки с фото."
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    message = "Не удалось распознать текст. Фото можно сохранить с записью."
                } catch (_: LinkageError) {
                    message = "На этом устройстве распознавание недоступно. Фото можно сохранить с записью."
                } finally {
                    busy = false
                    working(false)
                }
            }
        },
    ) { Text("Распознать текст") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (message != null) Text(message.orEmpty(), style = MaterialTheme.typography.bodySmall)
    if (edit.record.scanText.isNotBlank()) {
        TextButton(onClick = { showScan = !showScan }) { Text(if (showScan) "Скрыть текст скана" else "Показать текст скана") }
        if (showScan) OutlinedTextField(edit.record.scanText, { edit.record = edit.record.copy(scanText = it.take(16000)) },
            label = { Text("Текст с фото") }, modifier = Modifier.fillMaxWidth(), maxLines = 6, enabled = !busy && !saving)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MedicalPhotoButtons(photos: List<ByteArray>, remove: ((Int) -> Unit)? = null) {
    var viewed by remember { mutableIntStateOf(-1) }
    if (photos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        photos.indices.forEach { index ->
            OutlinedButton(onClick = { viewed = index }) { Text("Страница ${index + 1}") }
        }
    }
    photos.getOrNull(viewed)?.let { bytes ->
        MedicalPhotoPreview(bytes, viewed + 1, remove?.let { action -> { action(viewed); viewed = -1 } }) { viewed = -1 }
    }
}

@Composable
private fun MedicalPhotoPreview(bytes: ByteArray, page: Int, remove: (() -> Unit)?, dismiss: () -> Unit) {
    var photo by remember(bytes) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var finished by remember(bytes) { mutableStateOf(false) }
    LaunchedEffect(bytes) {
        photo = withContext(Dispatchers.Default) { decodeMedicalBitmap(bytes, 1800) }
        finished = true
    }
    var zoom by remember(bytes) { mutableFloatStateOf(1f) }
    var pan by remember(bytes) { mutableStateOf(Offset.Zero) }
    val gestures = rememberTransformableState { scale, delta, _ ->
        zoom = (zoom * scale).coerceIn(1f, 4f)
        pan = if (zoom == 1f) Offset.Zero else pan + delta
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Страница $page") }, text = {
        Box(Modifier.fillMaxWidth().height(360.dp).clipToBounds().transformable(gestures), contentAlignment = Alignment.Center) {
            photo?.let { bitmap ->
                Image(bitmap.asImageBitmap(), "Фото страницы $page", Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                }, contentScale = ContentScale.Fit)
            }
            if (photo == null && finished) Text("Не удалось открыть фото.")
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Закрыть") } }, dismissButton = {
        if (remove != null) TextButton(onClick = remove) { Text("Убрать фото") }
    })
}
