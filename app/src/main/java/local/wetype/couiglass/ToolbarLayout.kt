package local.wetype.couiglass

/** A snapshot contains only known toolbar actions, in physical left-to-right order. */
@ConsistentCopyVisibility
internal data class ToolbarLayout private constructor(private val actions: List<PreviewSlot>) {
    private val main = ToolbarRow(actions)
    private val editor = ToolbarRow(actions.filterNot { it.id == "dock" }, editing = true)
    val standard = ToolbarRow(actions.filterNot { it.id == "dock" }, standard = true)

    fun cacheIds() = actions.joinToString(",") { it.id }

    fun row(page: String): ToolbarRow? = when (BoardPages.slots(page).first().id) {
        "logo" -> main
        "editor_done" -> editor
        else -> null
    }

    companion object {
        const val EXTRA = "toolbar.actions"

        // The first five ids were editable before the toolbar became dynamic. Other
        // buttons get their own icon-only settings, independent of the captioned grid.
        private val buttons = buildMap<Int, PreviewSlot> {
            fun add(bit: Int, id: String, title: String, icon: String = id, to: String? = null) {
                val width = if (id == "bar_mic") 220 else 79
                put(bit, PreviewSlot(id, title, 940 - width, 101, width, 83, icon, destination = to))
            }
            add(256, "dock", "退出悬浮")
            add(32768, "keyboard", "切换键盘", to = "picker")
            add(4, "clipboard", "剪贴板", to = "clip")
            add(512, "traditional", "繁简切换")
            add(64, "hide", "收起键盘")
            add(1, "bar_voice", "语音转文字", "mic")
            add(2, "bar_emoji", "表情", "emoji", "emoji")
            add(8, "bar_phrase", "常用语", "cube", "phrase")
            add(16, "bar_hand", "手写找字", "hand", "find")
            add(32, "bar_translate", "边写边译", "文A")
            add(128, "bar_float", "悬浮键盘", "window")
            add(1024, "bar_mini", "小程序", "mini")
            add(2048, "bar_correct", "拼写检查", "✓")
            add(4096, "bar_right", "九宫格靠右", "⇥")
            add(8192, "bar_left", "九宫格靠左", "⇤")
            add(16384, "bar_split", "分离或合并键盘", "◫")
            add(65536, "bar_onehand", "单手模式", "onehand")
            add(131072, "bar_express", "灵动表达", "rays")
            add(1048576, "bar_ai", "问 AI", "AI")
            add(2097152, "bar_font", "字体滤镜", "𝐴")
            add(16777216, "bar_sticker", "定制表情", "sticker")
            add(33554432, "bar_image", "排版成图", "photo")
            add(67108864, "bar_tidy", "文字整理", "sparkle")
            add(536870912, "bar_air", "隔空传送", "airIcon")
            add(1073741824, "bar_recent", "常用功能", "clock")
            add(1073741825, "bar_mic", "语音输入", "voiceInput")
            add(Int.MIN_VALUE, "bar_record", "AI录音笔", "wave")
        }

        val available get() = buttons.values
        @JvmStatic fun function(bit: Int): String? = buttons[bit]?.id

        // ImeCandidateView uses a reversed horizontal LinearLayoutManager. A pinned
        // collapse button is a separate View removed from the adapter's data.
        @JvmStatic fun ordered(values: List<*>, pinned: Boolean): IntArray? {
            val known = linkedSetOf<Int>()
            for (value in values.asReversed()) {
                if (value is Int && value in buttons && !(pinned && value == 64)) known += value
            }
            if (pinned) known += 64
            if (known.isEmpty() && values.isNotEmpty()) return null
            return known.toIntArray()
        }

        fun read(bits: IntArray?): ToolbarLayout? {
            if (bits == null || bits.size > buttons.size) return null
            val actions = bits.distinct().mapNotNull(buttons::get)
            if (actions.isEmpty() && bits.isNotEmpty()) return null
            return ToolbarLayout(actions)
        }

        fun restore(ids: String?): ToolbarLayout? {
            if (ids == null) return null
            if (ids.isEmpty()) return ToolbarLayout(emptyList())
            val saved = ids.split(',')
            if (saved.size > buttons.size || saved.distinct().size != saved.size) return null
            return ToolbarLayout(saved.map { id -> available.firstOrNull { it.id == id } ?: return null })
        }
    }
}

/** Same measured spacing as the original previews. Overflow scrolls at the normal
 * key size. The logo and, when pinned, the collapse button stay outside the rail. */
internal class ToolbarRow(actions: List<PreviewSlot>, standard: Boolean = false, editing: Boolean = false) {
    private val end = if (standard) 1044 else 940
    private val gap = if (standard) 36 else GAP
    private val aligned = buildList {
        var right = end
        for (item in actions.asReversed()) {
            val width = when {
                !standard -> item.width
                item.id == "bar_mic" -> 252
                else -> 90
            }
            right -= width
            add(item.copy(left = right, width = width, top = if (standard) 41 else item.top,
                height = if (standard) 90 else item.height))
            right -= gap
        }
        reverse()
    }
    private val overflow = (aligned.firstOrNull()?.left ?: end) < START
    private val pinned = overflow && !editing && aligned.last().id == "hide"
    val scrolling = when {
        !overflow || standard -> emptyList()
        pinned -> aligned.dropLast(1)
        else -> aligned
    }
    val fixed = when {
        !overflow -> aligned
        standard -> aligned.filter { it.left >= START }
        pinned -> aligned.takeLast(1)
        else -> emptyList()
    }
    val scrollEnd = if (pinned) aligned.last().left - gap else end
    val gapEnd = if (overflow) 0 else (aligned.firstOrNull()?.left ?: end) - 16

    // In the adjustment card reveal an off-screen selected tool while keeping a
    // pinned collapse button on the right. Never change the host's scroll position.
    fun visibleFor(selected: String): List<PreviewSlot> {
        if (!overflow || fixed.any { it.id == selected }) return fixed
        val target = aligned.firstOrNull { it.id == selected } ?: return fixed
        val offset = START - target.left
        return buildList {
            for (slot in aligned) {
                if (pinned && slot.id == "hide") add(slot)
                else if (slot.left + offset >= START && slot.left + offset + slot.width <= scrollEnd)
                    add(slot.copy(left = slot.left + offset))
            }
        }
    }

    fun merge(page: String): List<PreviewSlot> {
        val original = BoardPages.slots(page)
        return buildList {
            add(original.first())
            addAll(fixed)
            addAll(original.dropWhile { it.top < 205 })
        }
    }

    companion object {
        const val START = 157
        const val GAP = 30
    }
}
