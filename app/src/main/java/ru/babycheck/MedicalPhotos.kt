package ru.babycheck

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File

private const val PHOTO_EDGE = 2200
private val ocrFilesLock = Mutex()

internal fun prepareMedicalPhoto(context: Context, uri: Uri): ByteArray = preparePhoto(context, uri, PHOTO_EDGE)

internal fun preparePhoto(context: Context, uri: Uri, maxEdge: Int): ByteArray {
    val resolver = context.contentResolver
    val original = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > maxEdge) {
                val ratio = maxEdge.toDouble() / largest
                decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1),
                    (info.size.height * ratio).toInt().coerceAtLeast(1))
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = sampleSize(bounds, maxEdge)
        val decoded = requireNotNull(resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        })
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        }.getOrNull()
        val matrix = Matrix().apply {
            when (rotation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
            }
        }
        if (matrix.isIdentity) decoded
        else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
            if (it !== decoded) decoded.recycle()
        }
    }
    var bitmap = original
    try {
        repeat(5) {
            val bytes = ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 84, output))
                output.toByteArray()
            }
            if (validJpeg(bytes)) return bytes
            val smaller = Bitmap.createScaledBitmap(bitmap, (bitmap.width * 0.81).toInt().coerceAtLeast(1),
                (bitmap.height * 0.81).toInt().coerceAtLeast(1), true)
            if (smaller !== bitmap) bitmap.recycle()
            bitmap = smaller
        }
        error("Не удалось подготовить фото")
    } finally {
        bitmap.recycle()
    }
}

internal fun decodeMedicalBitmap(bytes: ByteArray, edge: Int): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inSampleSize = sampleSize(options, edge)
    options.inJustDecodeBounds = false
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private fun sampleSize(options: BitmapFactory.Options, edge: Int): Int {
    val largest = maxOf(options.outWidth, options.outHeight)
    var sample = 1
    while (largest / sample > edge) sample *= 2
    return sample
}

internal suspend fun recognizeMedicalPhotos(context: Context, photos: List<ByteArray>): String {
    val root = File(context.noBackupFilesDir, "medical-ocr")
    ocrFilesLock.withLock {
        val trained = File(root, "tessdata").apply { mkdirs() }
        for (language in listOf("rus", "eng")) {
            val file = File(trained, "$language.traineddata")
            if (file.exists() && file.length() > 0) continue
            val temporary = File(trained, "$language.tmp")
            try {
                context.assets.open("tessdata/$language.traineddata").use { input ->
                    temporary.outputStream().use { input.copyTo(it) }
                }
                check(temporary.renameTo(file))
            } finally {
                temporary.delete()
            }
        }
    }
    val api = TessBaseAPI()
    return try {
        check(api.init(root.absolutePath, "rus+eng", TessBaseAPI.OEM_LSTM_ONLY))
        api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        photos.mapNotNull { bytes ->
            val bitmap = decodeMedicalBitmap(bytes, PHOTO_EDGE) ?: return@mapNotNull null
            try {
                api.setImage(bitmap)
                api.getUTF8Text()?.trim()?.takeIf(String::isNotEmpty)
            } finally {
                api.clear()
                bitmap.recycle()
            }
        }.joinToString("\n\n").take(16000)
    } finally {
        api.recycle()
    }
}
