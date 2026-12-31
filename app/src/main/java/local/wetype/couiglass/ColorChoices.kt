package local.wetype.couiglass

/** Dynamic color sources are independent of the system's three tone families.
 * Only RGB swatches and their selections go into preferences and appearance slots. */
internal data class ColorChoices(
    val source: Int = SYSTEM,
    val image: List<Int> = emptyList(),
    val imageIndex: Int = 0,
    val saved: List<Int> = emptyList(),
    val swatch: Int? = null,
) {
    val selectedColor: Int get() = swatch ?: presets.first().second
    val seed: Int? get() = when (source) {
        IMAGE -> image.getOrNull(imageIndex)
        PALETTE -> selectedColor
        else -> null
    }

    fun fromImage(colors: List<Int>): ColorChoices {
        val next = colors.map(::opaque).distinct().take(IMAGE_COUNT)
        require(next.isNotEmpty())
        return copy(source = IMAGE, image = next, imageIndex = 0)
    }

    fun selectColor(rgb: Int): ColorChoices {
        val color = opaque(rgb)
        require(color in saved || presets.any { it.second == color })
        return copy(source = PALETTE, swatch = color.takeUnless { it == presets.first().second })
    }

    fun add(rgb: Int): ColorChoices? {
        val color = opaque(rgb)
        if (color in saved || presets.any { it.second == color }) return selectColor(color)
        if (saved.size >= SAVED_COUNT) return null
        return copy(saved = saved + color).selectColor(color)
    }

    fun remove(rgb: Int): ColorChoices {
        if (rgb !in saved) return this
        return copy(saved = saved - rgb, swatch = swatch?.takeUnless { it == rgb })
    }

    companion object {
        const val SYSTEM = 0
        const val IMAGE = 1
        const val PALETTE = 2
        const val IMAGE_COUNT = 5
        const val SAVED_COUNT = 15
        private const val PREFIX = "${BoardAppearance.PREFIX}colors."
        private fun opaque(rgb: Int) = rgb or 0xff000000.toInt()
        val presets = listOf(
            "晴蓝" to 0x3478E5, "靛青" to 0x5357C6, "鸢尾" to 0x8F54C9,
            "玫瑰" to 0xCA477B, "珊瑚" to 0xDB5350, "琥珀" to 0xEB852D,
            "柠黄" to 0xD0AD24, "草木" to 0x699736, "青竹" to 0x239C79, "湖水" to 0x158CA4,
        ).map { it.first to opaque(it.second) }
        val DEFAULT = ColorChoices()

        fun read(values: Map<String, *>): ColorChoices {
            if (values.keys.none { it.startsWith(PREFIX) }) return DEFAULT
            fun number(key: String) = values[PREFIX + key] as? Int
            fun list(key: String, limit: Int) = buildList {
                for (i in 0 until limit) {
                    val color = number("$key.$i")?.let(::opaque) ?: break
                    if (color !in this) add(color)
                }
            }
            val image = list("image", IMAGE_COUNT)
            val saved = list("saved", SAVED_COUNT).filterNot { color -> presets.any { it.second == color } }
            val source = when (number("source")) {
                IMAGE -> if (image.isEmpty()) SYSTEM else IMAGE
                PALETTE -> PALETTE
                else -> SYSTEM
            }
            val selected = number("swatch")?.let(::opaque)?.takeIf { rgb ->
                rgb != presets.first().second && (rgb in saved || presets.any { it.second == rgb })
            }
            return ColorChoices(source, image, number("index")?.takeIf { it in image.indices } ?: 0, saved, selected)
        }

        fun changes(before: ColorChoices, after: ColorChoices, emit: (String, Any?) -> Unit) {
            if (before == after) return
            fun field(name: String, old: Int?, next: Int?) {
                if (old != next) emit(PREFIX + name, next)
            }
            fun list(name: String, old: List<Int>, next: List<Int>) {
                if (old === next) return
                for (i in 0 until maxOf(old.size, next.size)) field("$name.$i", old.getOrNull(i), next.getOrNull(i))
            }
            field("source", before.source.takeUnless { it == SYSTEM }, after.source.takeUnless { it == SYSTEM })
            field("index", before.imageIndex.takeUnless { it == 0 }, after.imageIndex.takeUnless { it == 0 })
            field("swatch", before.swatch, after.swatch)
            list("image", before.image, after.image)
            list("saved", before.saved, after.saved)
        }
    }
}
