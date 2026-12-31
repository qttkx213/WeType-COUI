package local.wetype.couiglass

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.AtomicFile
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Stable
internal class PreviewPhoto(
    private val image: MutableState<ImageBitmap?>,
    private val file: AtomicFile,
    private val choose: () -> Unit,
    private val reset: () -> Unit,
) {
    val bitmap: ImageBitmap? by image
    fun pick() = choose()
    fun clear() = reset()

    suspend fun backupBytes(): ByteArray? = photoLock.withLock {
        withContext(Dispatchers.IO) { file.previewBytes() }
    }

    // The preview belongs to this app. Only publish the board to the IME after both local
    // writes have succeeded. If the remote store disconnects, put the old preview back.
    suspend fun restore(
        backup: KeyboardBackup, decoded: ImageBitmap?, prefs: SharedPreferences, saveBoard: () -> Boolean,
    ) = photoLock.withLock {
        withContext(NonCancellable) {
            val oldScene = prefs.getInt("scene", 2)
            val oldBytes = withContext(Dispatchers.IO) { file.previewBytes() }
            val replace = !backup.photo.contentEquals(oldBytes)
            try {
                withContext(Dispatchers.IO) {
                    if (replace) file.replacePreview(backup.photo)
                    check(prefs.edit().putInt("scene", backup.scene).commit())
                }
                check(saveBoard())
            } catch (failure: Throwable) {
                withContext(Dispatchers.IO) {
                    prefs.edit().putInt("scene", oldScene).commit()
                    if (replace) file.replacePreview(oldBytes)
                }
                throw failure
            }
            image.value = decoded
        }
    }
}

private fun AtomicFile.previewBytes() = if (baseFile.isFile) readFully() else null

private fun AtomicFile.replacePreview(bytes: ByteArray?) {
    if (bytes == null) {
        delete()
        check(!baseFile.exists())
        return
    }
    writePreview { it.write(bytes) }
    check(readFully().contentEquals(bytes))
}

private inline fun AtomicFile.writePreview(write: (FileOutputStream) -> Unit) {
    val output = startWrite()
    try {
        write(output)
        finishWrite(output)
    } catch (failure: Throwable) {
        failWrite(output)
        throw failure
    }
}

internal fun decodeBackupPhoto(bytes: ByteArray): ImageBitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        require(info.mimeType == "image/webp" && !info.isAnimated)
        require(info.size.width in 1..1440 && info.size.height in 1..1440)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }.asImageBitmap()

// An activity can be recreated while the previous instance is still finishing an import.
private val photoLock = Mutex()

@Composable
internal fun rememberPreviewPhoto(): PreviewPhoto {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val image = remember { mutableStateOf<ImageBitmap?>(null) }
    val file = remember(app) { AtomicFile(File(app.noBackupFilesDir, "keyboard-preview.webp")) }
    fun message(text: String) = Toast.makeText(app, text, Toast.LENGTH_SHORT).show()

    fun update(operation: (AtomicFile) -> Bitmap?) {
        scope.launch {
            try {
                photoLock.withLock {
                    image.value = withContext(Dispatchers.IO) {
                        operation(file)?.asImageBitmap()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message("无法更新预览图，请重试")
            } catch (_: OutOfMemoryError) {
                message("图片过大，请选择其他图片")
            }
        }
    }

    LaunchedEffect(Unit) {
        update { file ->
            if (file.baseFile.isFile) decodePreview(ImageDecoder.createSource(file.baseFile)) else null
        }
    }
    // Never take a persistent URI grant. Only the re-encoded thumbnail survives in the settings app.
    val launcher = rememberLauncherForActivityResult(remember { PickVisualMedia() }) { uri ->
        if (uri != null) update { file ->
            val bitmap = decodePreview(ImageDecoder.createSource(app.contentResolver, uri))
            file.writePreview { output ->
                check(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, output))
            }
            bitmap
        }
    }
    return remember(launcher, scope) {
        PreviewPhoto(image, file, choose = {
            try {
                launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            } catch (_: RuntimeException) {
                message("无法打开系统图片选择器")
            }
        }, reset = {
            update { file ->
                file.replacePreview(null)
                null
            }
        })
    }
}

// ImageDecoder applies EXIF orientation before we save the first frame without source metadata.
private fun decodePreview(source: ImageDecoder.Source): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val scale = 1440f / maxOf(size.width, size.height)
        if (scale < 1f) decoder.setTargetSize(
            (size.width * scale).roundToInt().coerceAtLeast(1),
            (size.height * scale).roundToInt().coerceAtLeast(1),
        )
    }
