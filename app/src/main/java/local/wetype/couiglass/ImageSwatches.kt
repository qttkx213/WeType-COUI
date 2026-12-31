package local.wetype.couiglass

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Called off the UI thread. Neither the selected file nor a thumbnail is retained. */
internal object ImageSwatches {
    private const val EDGE = 144

    fun fromStream(input: InputStream): List<Int> {
        val bytes = limitedBytes(input, 16 * 1024 * 1024)
        val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            require(!info.isAnimated)
            val w = info.size.width
            val h = info.size.height
            require(w.toLong() * h <= 100_000_000)
            val scale = minOf(1f, EDGE.toFloat() / maxOf(w, h))
            decoder.setTargetSize(maxOf(1, (w * scale).roundToInt()), maxOf(1, (h * scale).roundToInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return extract(image)
    }

    fun fromPicture(picture: BoardPicture, preview: Bitmap?): List<Int> {
        val image = preview ?: picture.decode()
        try {
            val scale = minOf(1f, EDGE.toFloat() / maxOf(image.width, image.height))
            val thumbnail = Bitmap.createScaledBitmap(image, maxOf(1, (image.width * scale).roundToInt()),
                maxOf(1, (image.height * scale).roundToInt()), true)
            // createScaledBitmap can return its input unchanged on small pictures.
            return extract(thumbnail, recycle = thumbnail !== image)
        } finally {
            if (preview == null) image.recycle()
        }
    }

    private fun extract(image: Bitmap, recycle: Boolean = true): List<Int> = try {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        rankedColors(pixels)
    } finally {
        if (recycle) image.recycle()
    }

    fun rankedColors(pixels: IntArray): List<Int> {
        val visible = if (pixels.all { it ushr 24 == 255 }) pixels else {
            val result = IntArray(pixels.count { it ushr 24 >= 128 })
            var i = 0
            for (pixel in pixels) if (pixel ushr 24 >= 128) result[i++] = pixel or 0xff000000.toInt()
            result
        }
        require(visible.isNotEmpty())
        val counts = QuantizerCelebi.quantize(visible, 64)
        // Monochrome photos have no vivid colors. Preserve the dominant tone rather
        // than replacing it with Material's generic blue fallback.
        return Score.score(counts, desired = ColorChoices.IMAGE_COUNT,
            fallbackColorArgb = counts.maxBy { it.value }.key).distinct()
    }
}

/** One entry per open editor. Only successful extractions are reused, even when
 * the keyboard picture is temporarily hidden or the user tries a different file. */
internal class KeyboardSwatches {
    private var last: Pair<String, List<Int>>? = null

    fun read(picture: BoardPicture, extract: () -> List<Int>): List<Int> {
        last?.let { if (it.first == picture.data) return it.second }
        return extract().also { last = picture.data to it }
    }
}
