package local.wetype.couiglass

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Base64
import kotlin.math.roundToInt

/** A single local WebP, split for the framework's preference transport. No document
 * handle or source path is kept. The enabled state can change without resending the image. */
internal data class BoardPicture(val data: String, val enabled: Boolean = true) {
    init { require(data.length in 1..MAX_ENCODED) }
    override fun toString() = "BoardPicture(enabled=$enabled, length=${data.length})"

    fun decode(): Bitmap {
        val bytes = Base64.getDecoder().decode(data)
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            require(info.mimeType == "image/webp" && !info.isAnimated)
            require(info.size.width in 1..EDGE && info.size.height in 1..EDGE)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    // Called during backup validation, including when the stored image is switched off.
    fun validate() { decode().recycle() }

    companion object {
        const val PREFIX = "${BoardAppearance.PREFIX}picture."
        private const val COUNT = "${PREFIX}count"
        private const val ENABLED = "${PREFIX}enabled"
        private const val PART_SIZE = 24 * 1024
        private const val PARTS = 4
        const val MAX_ENCODED = PART_SIZE * PARTS
        private const val EDGE = 1440
        private const val MAX_INPUT = 16 * 1024 * 1024

        fun read(values: Map<String, *>): BoardPicture? {
            val count = values[COUNT] as? Int ?: return null
            if (count !in 1..PARTS) return null
            val data = buildString {
                for (index in 0 until count) {
                    val part = values[PREFIX + index] as? String ?: return null
                    if (part.length !in 1..PART_SIZE || index < count - 1 && part.length != PART_SIZE) return null
                    append(part)
                }
            }
            return BoardPicture(data, values[ENABLED] == 1)
        }

        fun changes(before: BoardPicture?, after: BoardPicture?, emit: (String, Any?) -> Unit) {
            if (before == after) return
            if (before?.enabled != after?.enabled)
                emit(ENABLED, after?.let { if (it.enabled) 1 else 0 })
            if (before?.data == after?.data) return
            val old = before?.data?.chunked(PART_SIZE).orEmpty()
            val next = after?.data?.chunked(PART_SIZE).orEmpty()
            for (i in 0 until maxOf(old.size, next.size)) {
                if (old.getOrNull(i) != next.getOrNull(i)) emit(PREFIX + i, next.getOrNull(i))
            }
            if (old.size != next.size) emit(COUNT, next.size.takeIf { it > 0 })
        }

        // Bound the selected document before decoding. ImageDecoder honors EXIF orientation;
        // only resampled pixels are encoded, with no location, camera or document metadata.
        fun fromStream(input: InputStream): BoardPicture {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(limitedBytes(input, MAX_INPUT)))
            var bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                require(!info.isAnimated)
                val w = info.size.width
                val h = info.size.height
                require(w.toLong() * h <= 100_000_000)
                val scale = minOf(1f, EDGE.toFloat() / maxOf(w, h))
                decoder.setTargetSize(maxOf(1, (w * scale).roundToInt()), maxOf(1, (h * scale).roundToInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            try {
                val bytes = ByteArrayOutputStream()
                // Prefer detail for simple artwork, then downsample noisy photos instead of
                // increasing Binder payload or destroying the image with very low quality.
                while (true) {
                    for (quality in intArrayOf(88, 70)) {
                        bytes.reset()
                        check(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, bytes))
                        if (bytes.size() <= MAX_ENCODED / 4 * 3)
                            return BoardPicture(Base64.getEncoder().encodeToString(bytes.toByteArray()))
                    }
                    require(maxOf(bitmap.width, bitmap.height) > 192)
                    val next = Bitmap.createScaledBitmap(bitmap, maxOf(1, bitmap.width * 3 / 4),
                        maxOf(1, bitmap.height * 3 / 4), true)
                    bitmap.recycle()
                    bitmap = next
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
