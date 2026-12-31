package local.wetype.couiglass

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.util.Base64

/**
 * One small, self-contained thumbnail per import. Neither a document permission nor a path
 * in the settings app is usable in the IME. Keep room in Binder for the rest of the board.
 */
internal object IconLibrary {
    const val PREFIX = "${BoardAppearance.PREFIX}images."
    const val EDGE = 128
    const val MAX_ENCODED = 12 * 1024
    private const val BUDGET = 96 * 1024
    private val slots = 1000..1031

    fun read(values: Map<String, *>): Map<Int, String> {
        if (values.keys.none { it.startsWith(PREFIX) }) return emptyMap()
        return buildMap {
            var remaining = BUDGET
            for (id in slots) {
                val data = values[PREFIX + id] as? String ?: continue
                if (data.length !in 1..minOf(remaining, MAX_ENCODED)) continue
                put(id, data)
                remaining -= data.length
            }
        }
    }

    /** A null result lets the picker explain the limit without discarding the previous choice. */
    fun add(icons: Map<Int, String>, data: String): Pair<Map<Int, String>, Int>? {
        icons.entries.firstOrNull { it.value == data }?.let { return icons to it.key }
        if (data.length !in 1..MAX_ENCODED || icons.values.sumOf { it.length } + data.length > BUDGET) return null
        val id = slots.firstOrNull { it !in icons } ?: return null
        return (icons + (id to data)) to id
    }

    // Imports are checked off the main thread, before preferences or the preview photo change.
    fun validate(values: Map<String, *>) {
        val icons = read(values)
        require(icons.size == values.keys.count { it.startsWith(PREFIX) })
        for ((name, value) in values) {
            if (name.startsWith(BoardAppearance.PREFIX) && name.endsWith(".icon")) {
                require(value is Int && (value in 1..KeyContent.MAX_ICON || value in icons))
            }
        }
        for (data in icons.values) requireNotNull(decode(data))
    }

    fun decode(data: String): Bitmap? {
        if (data.length !in 1..MAX_ENCODED) return null
        val bytes = try { Base64.getDecoder().decode(data) } catch (_: IllegalArgumentException) { return null }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outMimeType != "image/webp" || bounds.outWidth !in 1..EDGE || bounds.outHeight !in 1..EDGE)
            return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}
