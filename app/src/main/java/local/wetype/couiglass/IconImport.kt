package local.wetype.couiglass

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Xml
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.caverock.androidsvg.SVG
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Base64
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

internal const val ICON_FORMATS = "支持 SVG、PNG、JPG、WebP"
internal const val ICON_FULL = "图标库已满，请在按键图标面板移除未使用的图标"
private const val MAX_FILE = 8 * 1024 * 1024
private const val MAX_VECTOR = 256 * 1024
private val types = arrayOf("image/svg+xml", "image/png", "image/jpeg", "image/webp")

/** Only the locally selected file is read. Never transfer raw SVG, metadata or document URIs. */
@Composable
internal fun rememberIconImport(onReady: (String) -> Unit): () -> Unit {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val apply by rememberUpdatedState(onReady)
    var busy by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()
    val picker = rememberLauncherForActivityResult(remember { OpenDocument() }) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val thumbnail = withContext(Dispatchers.IO) { readIcon(app.contentResolver, uri) }
                apply(thumbnail)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: OutOfMemoryError) {
                message("图片过大，请换一张较小的图片")
            } catch (_: StackOverflowError) {
                message("SVG 过于复杂，请换一个静态图标")
            } catch (_: Exception) {
                message("无法读取图标，请选择 256 KB 内的静态 SVG 或 8 MB 内的 PNG、JPG、WebP")
            } finally {
                busy = false
            }
        }
    }
    return {
        if (!busy) try { picker.launch(types) }
        catch (_: RuntimeException) { message("无法打开系统文件选择器") }
    }
}

private fun readIcon(resolver: ContentResolver, uri: Uri): String {
    val bytes = checkNotNull(resolver.openInputStream(uri)).use { limitedBytes(it, MAX_FILE) }
    val vector = bytes.size <= MAX_VECTOR && String(bytes, 0, minOf(bytes.size, 1024), Charsets.UTF_8)
        .removePrefix("\uFEFF").trimStart().startsWith('<')
    val bitmap = if (vector) {
        renderVector(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
    } else {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            require(info.mimeType in types && !info.isAnimated)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            require(width.toLong() * height <= 64_000_000)
            val scale = minOf(1f, IconLibrary.EDGE.toFloat() / maxOf(width, height))
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1))
        }
    }
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    require(pixels.any { it ushr 24 != 0 })
    return encodeIcon(bitmap)
}

internal fun limitedBytes(input: InputStream, limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(count <= limit - output.size())
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

private fun renderVector(source: String): Bitmap {
    // Limit complexity before passing static artwork to the renderer. No external or recursive
    // resources, embedded bitmaps, scripting, compressed documents or document type declarations.
    require(!source.contains("<!DOCTYPE", true) && !source.contains("<!ENTITY", true))
    val parser = Xml.newPullParser()
    parser.setInput(source.reader())
    val blocked = setOf("image", "use", "script", "foreignObject", "pattern", "animate", "animateTransform")
    var count = 0
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        if (++count == 1) require(parser.name == "svg")
        require(parser.depth <= 48 && count <= 2048 && parser.name !in blocked)
        for (i in 0 until parser.attributeCount) require(parser.getAttributeName(i) != "href")
    }
    SVG.setInternalEntitiesEnabled(false)
    val svg = SVG.getFromString(source)
    val view = svg.documentViewBox
    val width = view?.width() ?: svg.documentWidth
    val height = view?.height() ?: svg.documentHeight
    require(width.isFinite() && height.isFinite() && width > 0 && height > 0)
    if (view == null) svg.setDocumentViewBox(0f, 0f, width, height)
    svg.setDocumentWidth("100%")
    svg.setDocumentHeight("100%")
    val bitmap = Bitmap.createBitmap(IconLibrary.EDGE, IconLibrary.EDGE, Bitmap.Config.ARGB_8888)
    svg.renderToCanvas(Canvas(bitmap))
    return bitmap
}

private fun encodeIcon(original: Bitmap): String {
    var bitmap = original
    val buffer = ByteArrayOutputStream()
    for (quality in intArrayOf(100, 92, 80, 72)) {
        buffer.reset()
        val format = if (quality == 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        check(bitmap.compress(format, quality, buffer))
        if (buffer.size() * 4 <= IconLibrary.MAX_ENCODED * 3)
            return Base64.getEncoder().encodeToString(buffer.toByteArray())
        if (quality < 100) bitmap = Bitmap.createScaledBitmap(bitmap, maxOf(1, bitmap.width * 2 / 3),
            maxOf(1, bitmap.height * 2 / 3), true)
    }
    error("Thumbnail too large")
}
