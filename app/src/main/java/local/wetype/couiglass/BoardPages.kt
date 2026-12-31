package local.wetype.couiglass

import kotlin.math.roundToInt

/** Coordinates are measured inside the 998 × 814 floating panel, never on the input hit map. */
internal data class PreviewSlot(
    val id: String, val label: String, val left: Int, val top: Int,
    val width: Int, val height: Int, val icon: String? = null,
    val hint: String? = null, val destination: String? = null,
) {
    // WeType keeps the accent action keys' white ink in the light palette.
    val accentAction get() = icon == "back" || label == "完成" || label == "发送"
}

/**
 * 60201 uses S12 ids on both number/symbol keyboards, S1 ids on double-pinyin T9,
 * and a separate View for the variable symbol grid. Match the owner AND its raw key id.
 * The editor and the IME use the same table; nothing is derived from typed text.
 */
internal object BoardPages {
    const val HOME = "home"
    private const val HLD = "com.tencent.wetype.plugin.hld."
    private const val SELF = HLD + "keyboard.selfdraw."
    private const val SYMBOL_GRID = HLD + "symbol.ImeSymbolKeyboardView"

    private data class Card(val id: String, val label: String, val icon: String, val to: String? = null)
    private val picker = listOf(
        Card("choose_t9", "九宫格拼音", "nine", "t9"), Card("choose_full", "全键盘拼音", "keyboard", HOME),
        Card("choose_hand", "手写键盘", "写", "hand"), Card("choose_stroke", "笔画键盘", "ㄥ", "stroke"),
        Card("choose_wubi", "五笔键盘", "五", "wubi"), Card("choose_double", "双拼键盘", "双", "double"),
        Card("choose_manage", "键盘管理", "manage"),
    )
    private val tools = listOf(
        Card("tool_voice", "语音转文字", "mic"), Card("tool_emoji", "表情", "emoji", "emoji"),
        Card("tool_keyboard", "键盘选择", "keyboard", "picker"), Card("tool_edit", "定制工具栏", "edit", "edit"),
        Card("tool_clipboard", "剪贴板", "clipboard", "clip"), Card("tool_phrase", "常用语", "cube", "phrase"),
        Card("tool_hand", "手写找字", "hand", "find"), Card("tool_record", "AI录音笔", "wave"),
        Card("tool_translate", "边写边译", "文A"), Card("tool_image", "排版成图", "photo"),
        Card("tool_traditional", "繁体输入", "繁"), Card("tool_resize", "键盘调节", "resize"),
        Card("tool_tidy", "文字整理", "sparkle"), Card("tool_express", "灵动表达", "rays"),
        Card("tool_ai", "问 AI", "AI"), Card("tool_float", "悬浮键盘", "window"),
        Card("tool_onehand", "单手模式", "onehand"), Card("tool_mini", "小程序", "mini"),
        Card("tool_font", "字体滤镜", "𝐴"),
    )
    private val extraTools = listOf(
        Card("tool_recent", "常用功能", "clock"), Card("tool_mic", "语音按钮", "mic"),
        Card("tool_sticker", "定制表情", "emoji"),
        Card("tool_correct", "拼写检查", "✓"),
    )

    private val cardIds = buildMap {
        for (card in picker + tools + extraTools) put(card.label.replace(" ", ""), card.id)
        put("英文花体", "tool_font")
        put("简体输入", "tool_traditional")
        put("隐藏键盘", "tool_hide")
        put("收起键盘", "tool_hide")
        put("隔空传送", "air_send")
        put("文件传输", "air_send")
    }

    // Only called for a verified S10SettingItemView. A selected keyboard may show its scheme.
    @JvmStatic
    fun cardId(label: CharSequence?): String? {
        val title = label?.toString()?.replace(" ", "") ?: return null
        return cardIds[title] ?: when {
            !title.endsWith("[arrow]") -> null
            "五笔" in title -> "choose_wubi"
            "双拼" in title || "小鹤" in title || "自然码" in title -> "choose_double"
            else -> null
        }
    }

    private class Page(val id: String, val title: String, val host: String? = null, val keyGroup: String = id) {
        val slots = mutableListOf<PreviewSlot>()
        val keys = mutableMapOf<String, String>()

        fun view(id: String, label: String, x: Int, y: Int, w: Int, h: Int = 120,
                 icon: String? = null, to: String? = null, hint: String? = null) {
            slots += PreviewSlot(id, label, x, y, w, h, icon, hint, to)
        }

        fun key(raw: String, label: String, x: Int, y: Int, w: Int, h: Int = 120,
                icon: String? = null, to: String? = null, hint: String? = null,
                setting: String = "${keyGroup}_$raw") {
            keys[raw] = setting
            view(setting, label, x, y, w, h, icon, to, hint)
        }

        fun bar() {
            view("logo", "功能菜单", 58, 101, 79, 83, "logo", "tools")
            view("dock", "退出悬浮", 425, 101, 79, 83, "dock")
            view("keyboard", "切换键盘", 534, 101, 79, 83, "keyboard", "picker")
            view("clipboard", "剪贴板", 643, 101, 79, 83, "clipboard", "clip")
            view("traditional", "繁简切换", 752, 101, 79, 83, "traditional")
            view("hide", "收起键盘", 861, 101, 79, 83, "hide")
        }

        fun close() = view("candidate_close", "关闭候选", if (id.startsWith("symbols")) 858 else 861,
            119, 79, 83, "close", HOME)

        fun back() = view("panel_back", "返回键盘", 56, 101, 79, 83, "up", HOME)

        fun expand() = view("candidate_expand", "展开候选词", 861, 119, 79, 83, "hide", "words")

        fun grid(cards: List<Card>, positions: List<Int> = cards.indices.toList()) {
            for ((index, item) in cards.withIndex()) {
                val position = positions[index]
                view(item.id, item.label, 85 + 217 * (position % 4), 258 + 227 * (position / 4),
                    175, 183, "card:" + item.icon, item.to)
            }
        }
    }

    private fun qwerty(id: String, title: String, owner: String): Page = Page(id, title, SELF + owner).apply {
        val english = id == "english" || id == "mail"
        val mail = id == "mail"
        val composing = id == "composing"
        if (composing) expand() else bar()
        fun letters(x: Int, y: Int, row: String, hints: String) {
            row.forEachIndexed { i, c ->
                val raw = if (english) "S3_key_$c" else "S2_key_$c"
                key(raw, c.uppercase(), x + (93.4f * i).roundToInt(), y, 80,
                    hint = hints[i].toString(), setting = c.toString())
            }
        }
        letters(38, 221, "qwertyuiop", "1234567890")
        letters(84, 366, "asdfghjkl", if (english) "-/:;()~'\"" else "-/:;()～“”")
        if (id == "wubi") key("pinyin", "拼音", 38, 511, 113, to = HOME)
        else if (composing) key("shift", "'词", 38, 511, 113, setting = "shift")
        else key("shift", "Shift", 38, 511, 113, icon = "shift", setting = "shift")
        letters(176, 511, "zxcvbnm", if (english) "@_#&?!…" else "@.#、?!…")
        key("delete", "删除", 846, 511, 113, icon = "delete", setting = "delete")
        key("num", "123", 38, 656, 127, to = if (english) "en123" else "zh123", setting = "num")
        key("emoji", "表情", 176, 656, 81, icon = "emoji", to = "emoji", setting = "emoji")
        key("dot", "逗号和句号", 269, 656, 81, icon = if (english) "enDot" else "dot", setting = "dot")
        if (mail) key("at", "@", 363, 656, 80, setting = "at")
        key("space", "空格", if (mail) 456 else 363, 656, if (mail) 202 else 295,
            icon = "space", setting = "space")
        key(if (english) "enSwitch" else "chSwitch", "中英切换", 670, 656, 91,
            icon = if (english) "enSwitch" else "switch", to = if (english) HOME else "english", setting = "switch")
        key("enter", if (composing) "确定" else "换行", 774, 656, 185, setting = "enter")
    }

    private fun Page.row10(y: Int, chars: String, raw: (Int, Char) -> String) {
        val symbols = id.startsWith("symbols")
        val left = if (symbols) 35 else 38
        val stride = if (symbols) 94.2f else 93.4f
        chars.forEachIndexed { i, c ->
            key(raw(i, c), c.toString(), left + (stride * i).roundToInt(), y, 80)
        }
    }

    private fun Page.punctuation(chars: String, raw: (Int) -> String) {
        chars.forEachIndexed { i, c ->
            val stride = (if (id.startsWith("symbols")) 659f else 650f) / chars.length
            key(raw(i), c.toString(), 174 + (stride * i).roundToInt(), 511, stride.roundToInt() - 13)
        }
    }

    private fun numbers(english: Boolean, done: Boolean = false): Page {
        val group = if (english) "en123" else "zh123"
        val id = if (done) "${group}Done" else group
        val title = if (english) "英文数字符号" else "123 数字符号"
        val owner = if (english) "S12EnglishNumberSymbolKeyboard" else "S13ChineseNumberSymbolKeyboard"
        return Page(id, if (done) "$title · 完成" else title, SELF + owner, keyGroup = group).apply {
            close()
            row10(221, "1234567890") { _, c -> "S12_key_$c" }
            row10(366, if (english) "-/:_()#&@\"" else "-/：～（）…@“”") { i, _ -> "S12_key_symbol_${i + 1}" }
            key("symbol", "符号", 38, 511, 113, to = "symbols")
            punctuation(if (english) ".,?!…'" else "。，、？！.") { "S12_key_symbol_${it + 11}" }
            key("delete", "删除", 846, 511, 113, icon = "delete")
            key("return", "返回", 38, 656, 127, icon = "back", to = if (english) "english" else HOME)
            key("emoji", "表情", 176, 656, 81, icon = "emoji", to = "emoji")
            key("num", "数字键盘", 269, 656, 81, icon = "digits", to = if (done) "padDone" else "pad")
            // S12.p0 hides the auxiliary newline key when Enter already inserts a newline.
            key("space", "空格", 363, 656, if (done) 270 else 398, icon = "blank")
            if (done) key("S12_key_symbol_18", "换行", 646, 656, 115)
            key("enter", if (done) "完成" else "换行", 774, 656, 185)
        }
    }

    private fun symbols(wide: Boolean): Page = Page(if (wide) "symbols8" else "symbols",
        if (wide) "符号 · 八列" else "符号", SELF + "S5SymbolKeyboard", keyGroup = "symbols").apply {
        close()
        row10(221, "_—；#%&^*+=") { i, _ -> "S5_key_${i + 1}" }
        row10(366, "-/：～（）…@“”") { i, _ -> "S5_key_${i + 11}" }
        key("num", "123", 35, 511, 114, to = "zh123", setting = "symbols_num")
        punctuation(if (wide) "「」<>^*[]" else "。，、？！.") { "S5_key_${it + 21}" }
        key("delete", "删除", 850, 511, 114, icon = "delete", setting = "symbols_delete")
        key("return", "返回", 42, 677, 113, 76, "back", HOME, setting = "symbols_return")
        view("seg_symbols", "符号分类", 174, 671, 781, 88, "segment")
    }

    // The host swaps Back and Symbols when moving between QWERTY and nine-key input.
    // All variants use the live S4 action ID, never a separate preference per screen.
    private fun numberPad(id: String, title: String) =
        Page(id, title, SELF + "S4NumberKeyboard", keyGroup = "pad").apply {
            close()
            val rowY = intArrayOf(221, 362, 505, 648)
            for (index in 0..8) {
                val digit = (index + 1).toString()
                key("S4_key_$digit", digit, 211 + 196 * (index % 3), rowY[index / 3], 182, 125)
            }
            view("tray_symbols", "常用符号", 41, 221, 157, 293, "numericTray")
            view("tray_next", "下页", 41, 532, 157, 98)
            key("delete", "删除", 799, rowY[0], 157, 125, "delete")
            key("space", "空格", 799, rowY[1], 157, 125)
            key("emoji", "表情", 799, rowY[2], 157, 125, "emoji", "emoji")
            if (id == "pad9") {
                key("symbol", "符号", 41, rowY[3], 157, 125, to = "symbols")
                key("back", "返回", 211, rowY[3], 182, 125, to = "t9")
            } else {
                key("back", "返回", 41, rowY[3], 157, 125, "back", if (id == "pad") "zh123" else "zh123Done")
                key("symbol", "符号", 211, rowY[3], 182, 125, to = "symbols")
            }
            key("S4_key_0", "0", 407, rowY[3], 182, 125)
            key("dot", ".", 603, rowY[3], 182, 125)
            key("enter", if (id == "pad") "换行" else "完成", 799, rowY[3], 157, 125)
        }

    private fun keypad(id: String, title: String, owner: String): Page = Page(id, title, SELF + owner).apply {
        val stroke = id == "stroke"
        bar()
        val labels = when {
            stroke -> listOf("一", "丨", "丿", "丶", "ㄥ", "*", "@#", "，", "ABC")
            else -> listOf(if (id == "double9") "@" else "@#", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ")
        }
        val prefix = if (stroke) "S7" else "S1"
        for ((i, label) in labels.withIndex()) {
            val raw = if (stroke && i == 8) "abc" else "${prefix}_key_${i + 1}"
            key(raw, label, 211 + 196 * (i % 3), 221 + 143 * (i / 3), 182, 123,
                to = if (raw == "abc") "english" else null, hint = (i + 1).toString())
        }
        key("delete", "删除", 801, 221, 157, 123, "delete")
        key("newline_clear", "换行", 801, 364, 157, 123)
        key("emoji", "表情", 801, 507, 157, 123, "emoji", "emoji")
        if (stroke) {
            view("tray_symbols", "常用符号", 41, 221, 157, 293, "strokeTray")
            view("tray_next", "下页", 41, 533, 157, 97)
        } else key("S1_recycleview", "常用符号", 41, 221, 157, 409, "t9Tray", setting = "tray_symbols")
        key("symbol", "符号", 41, 650, 157, 123, to = "symbols")
        key("num", "123", 211, 650, 121, 123, to = "pad9")
        key("space", "空格", 346, 650, 304, 123, "space", hint = "0")
        key(if (stroke) "specialToT26Switch" else "chSwitch", "中英切换", 664, 650, 121, 123,
            if (stroke) "penSwitch" else "switch", "english")
        key("enter", "完成", 801, 650, 157, 123)
    }

    private fun pureNumbers() = Page("pure", "纯数字", SELF + "S26PureNumberKeyboard").apply {
        for (i in 0..8) key("S26_key_${i + 1}", (i + 1).toString(), 41 + 232 * (i % 3), 221 + 143 * (i / 3), 219, 123)
        key("delete", "删除", 737, 221, 219, 123, "delete")
        key("enter", "完成", 737, 364, 219, 409)
        key("return", "返回", 41, 650, 219, 123, to = HOME)
        key("S26_key_0", "0", 273, 650, 219, 123)
        key("dot", ".", 505, 650, 219, 123)
    }

    private fun handwriting(full: Boolean): Page {
        val owner = if (full) "HandWriteFullScreenKeyboard" else "HandWriteKeyboard"
        return Page(if (full) "fullHand" else "hand", if (full) "全屏手写" else "手写", SELF + owner).apply {
            bar()
            if (full) {
                key("hw_exit_fullscreen", "半屏", 40, 510, 115, to = "hand")
                view("tray_symbols", "常用符号", 169, 510, 511, 120, "fullTray")
                view("tray_next", "下页", 694, 510, 130)
                key("delete", "删除", 838, 510, 120, icon = "delete")
            } else {
                key("hw_enter_fullscreen", "全屏", 40, 221, 114, to = "fullHand")
                key("delete", "删除", 801, 221, 157, 98, "delete")
                view("tray_symbols", "常用符号", 801, 331, 157, 185, "handTray")
                view("tray_next", "下页", 801, 531, 157, 99)
            }
            key("symbol", "符号", 40, 656, 96, to = "symbols")
            key("num", "123", 150, 656, 96, to = "pad9")
            key("emoji", "表情", 260, 656, 96, icon = "emoji", to = "emoji")
            key("abc", "ABC", 370, 656, 96, to = "english")
            key("space", "空格", 480, 656, 199, icon = "space")
            key("specialToT26Switch", "中英切换", 693, 656, 94, icon = "handSwitch", to = "english")
            key("enter", "完成", 801, 656, 157)
        }
    }

    private fun findWord(t9: Boolean): Page {
        val owner = if (t9) "S27HandwriteT9Keyboard" else "S28HandwriteT26Keyboard"
        return Page(if (t9) "find9" else "find", if (t9) "九宫格手写找字" else "手写找字", SELF + owner).apply {
            expand()
            // The pale outlines under the ink layer are not buttons. Only these three take input.
            key("return", "返回", 40, 656, if (t9) 157 else 125, icon = "back", to = if (t9) "t9" else HOME)
            if (t9) key("delete", "删除", 664, 656, 121, icon = "delete")
            else key("delete", "删除", 846, 511, 113, icon = "delete")
            key("enter", "完成", if (t9) 801 else 774, 656, if (t9) 157 else 185)
        }
    }

    // One stable style for every S6 result, independent of the words currently shown.
    private fun expanded(id: String, title: String) = Page(id, title).apply {
        view("candidate_collapse", "收起候选词", 861, 119, 79, 83, "up", "composing")
        view("candidate_pinyin", "候选音节", 35, 217, 145, 333, "pinyinTray")
        view("candidate_next", "下页", 35, 561, 145, 104)
        view("candidate_stroke", "首笔画", 35, 676, 145, 103,
            to = if (id == "firstStroke") "single" else "firstStroke")
        view("candidate_delete", "候选删除", 817, 676, 145, 103, "delete")
        view("seg_words", "候选分类", 216, 119, 566, 82, "segment")
        view("candidate_cells", "展开候选词", 191, 217, 771, 448, "cells")
        if (id == "firstStroke") view("seg_strokes", "首笔画分段", 191, 676, 615, 103, "segment")
    }

    private fun emoji(send: Boolean) = Page(if (send) "emojiSend" else "emoji",
        if (send) "表情 · 发送" else "表情", SELF + "S11EmojiKeyboard").apply {
        // The unframed title action is drawn as part of the page, independent of the toolbar card.
        view("emoji_more", "更多", 873, 81, 68, 66, "more")
        view("seg_emoji", "表情分类", 146, 684, if (send) 598 else 704, 93, "segment")
        key("return", "返回", 38, 684, 94, 92, "back", HOME, setting = "emoji_return")
        key("delete", "删除", if (send) 758 else 864, 684, 94, 92, "delete", setting = "emoji_delete")
        if (send) key("enter", "发送", 864, 684, 94, 92, setting = "emoji_enter")
    }

    private fun toolPage(index: Int): Page = Page(if (index == 0) "tools" else "tools${index + 1}",
        "功能菜单 · ${index + 1}").apply {
        back()
        view("air_send", "隔空传送", 571, 101, 259, 83, "air")
        view("tool_settings", "设置", 865, 101, 79, 83, "settings")
        if (index == 2) grid(tools.drop(16), listOf(0, 1, 4)) else grid(tools.drop(index * 8).take(8))
    }

    private fun toolEditor(index: Int): Page = Page(if (index == 0) "edit" else "edit${index + 1}",
        "定制工具栏 · ${index + 1}").apply {
        view("editor_done", "完成", 56, 101, 79, 83, "check", "tools")
        view("keyboard", "切换键盘", 534, 101, 79, 83, "keyboard", "picker")
        view("clipboard", "剪贴板", 643, 101, 79, 83, "clipboard", "clip")
        view("traditional", "繁简切换", 752, 101, 79, 83, "traditional")
        view("hide", "收起键盘", 861, 101, 79, 83, "hide")
        val items = extraTools.take(2) + listOf(tools[5], tools[0], tools[6], tools[1], tools[7], tools[4],
            Card("tool_hide", "隐藏键盘", "hide"), extraTools[2], tools[8], tools[10], tools[12], tools[14],
            Card("air_send", "隔空传送", "air"), tools[2], tools[15], tools[18], tools[13], tools[17],
            extraTools[3], tools[16], tools[9])
        grid(items.drop(index * 8).take(8))
    }

    private fun clipboard(page: String, title: String) = Page(page, title).apply {
        slots += ClipboardPreview.keys(page, docked = false)
    }

    private val pages = listOf(
        qwerty(HOME, "全键盘拼音", "S2ChineseQwertyKeyboard"),
        numbers(false), numberPad("pad", "1234 数字键盘"), symbols(false), emoji(false),
        qwerty("composing", "候选词栏", "S2ChineseQwertyKeyboard"),
        expanded("words", "展开候选词 · 词频"), expanded("single", "展开候选词 · 单字"),
        expanded("firstStroke", "展开候选词 · 首笔画"), findWord(false), findWord(true),
        qwerty("english", "英文", "S3EnglishQwertyKeyboard"), numbers(true),
        numbers(false, done = true), numbers(true, done = true),
        numberPad("padDone", "1234 数字键盘 · 完成"), numberPad("pad9", "数字键盘 · 九宫格"),
        Page("picker", "键盘选择").apply { back(); grid(picker) },
        keypad("t9", "九宫格拼音", "S1ChineseT9Keyboard"), handwriting(false), handwriting(true),
        keypad("stroke", "笔画", "S7StrokeT9Keyboard"), qwerty("wubi", "五笔", "S17WuBiQwertyKeyboard"),
        qwerty("double", "双拼", "S9DoublePinQwertyKeyboard"),
        keypad("double9", "九宫格双拼", "S8DoublePinT9Keyboard"),
        toolPage(0), toolPage(1), toolPage(2), clipboard("clip", "剪贴板"), clipboard("phrase", "常用语"),
        clipboard("clipMore", "剪贴板 · 更多"),
        toolEditor(0), toolEditor(1), toolEditor(2),
        pureNumbers(), qwerty("mail", "英文邮箱", "S3EnglishQwertyKeyboard"), symbols(true), emoji(true),
    ).associateBy { it.id }

    val pageTitles = pages.mapValues { it.value.title }
    private val slotsById = buildMap<String, PreviewSlot> {
        for (page in pages.values) for (slot in page.slots) putIfAbsent(slot.id, slot)
        // A removed shortcut remains editable after being added back, and survives
        // backups made while a different toolbar is active.
        for (slot in ToolbarLayout.available) putIfAbsent(slot.id, slot)
    }
    private val hostKeys = buildMap<String, MutableMap<String, String>> {
        for (page in pages.values) {
            val owner = page.host ?: continue
            for ((raw, id) in page.keys) {
                val target = if (raw.startsWith("S5_key_")) SYMBOL_GRID else owner
                getOrPut(target) { mutableMapOf() }[raw] = id
            }
        }
    }

    // Shared keys retain their original preference names when upgrading an existing installation.
    val ids: Set<String> = slotsById.keys

    fun title(page: String) = pageTitles[page] ?: pageTitles.getValue(HOME)
    fun slots(page: String): List<PreviewSlot> = (pages[page] ?: pages.getValue(HOME)).slots
    fun hasToolbar(page: String) = slots(page).firstOrNull()?.id == "logo"
    fun slot(id: String, page: String? = null) =
        page?.let(::slots)?.firstOrNull { it.id == id } ?: slotsById[id]
    fun canReplace(id: String) = id in ids && id != "tray_symbols" && id != "candidate_pinyin" &&
        !PanelParts.fixedContent(id)
    // The host switches the foreground painter on these keys without changing their action.
    @JvmStatic fun switchesContent(id: String) = id == "shift" || id == "pad_back"
    fun isText(id: String, page: String? = null): Boolean {
        val slot = slot(id, page)
        return id == "tray_symbols" || id == "candidate_pinyin" || PanelParts.fixedContent(id) ||
            slot?.icon.let { it == null || it == "dot" || it == "enDot" }
    }
    fun isLetter(id: String) = id.length == 1 && id[0] in 'a'..'z'

    fun supports(name: String) = name in hostKeys
    fun keyId(name: String, raw: String): String? = hostKeys[name]?.get(raw)
}

/** Measured from the top of the 1080 x 920 standard S15 panel. Each editable role is
 * registered once. Additional local rows show the swipe and confirm states together
 * without duplicating saved keys or reading the clipboard. */
internal object ClipboardPreview {
    const val WIDTH = 1008
    const val ROW = 124
    const val LEFT = 36
    private const val RIGHT = LEFT + WIDTH
    private const val BUTTON = 120
    private const val GAP = 36
    private const val CLIP = 176
    private const val PHRASE = 271
    private const val STEP = ROW + 20
    private const val EXTRA = 100
    private const val CONFIRM = RIGHT - 228
    private const val DELETE = RIGHT - BUTTON
    private const val EDIT = DELETE - GAP - BUTTON
    private const val PIN = EDIT - GAP - BUTTON
    private const val UNPIN = CONFIRM - GAP - BUTTON
    private const val SPLIT = DELETE - GAP - 228
    private const val ADD = SPLIT - GAP - 270

    fun supports(page: String) = page == "clip" || page == "phrase" || page == "clipMore"

    private fun PreviewSlot.inPanel(docked: Boolean): PreviewSlot {
        if (docked) return this
        // Project both edges independently, keeping the same gap at every size.
        fun x(value: Int) = ((value - StandardBoard.LEFT) / StandardBoard.SCALE_X).roundToInt()
        fun y(value: Int) = ((value - StandardBoard.TOP) / StandardBoard.SCALE_Y).roundToInt()
        return copy(left = x(left), top = y(top), width = x(left + width) - x(left), height = y(top + height) - y(top))
    }

    private fun row(phrase: Boolean, y: Int, right: Int, text: String, tall: Boolean = false) =
        PreviewSlot(if (phrase) "phrase_row" else "clip_row", if (phrase) "常用语内容" else "剪贴板内容",
            LEFT, y, right - LEFT, ROW + if (tall) EXTRA else 0, "sample", hint = text)

    private fun action(id: String, label: String, x: Int, y: Int, icon: String, width: Int = BUTTON) =
        PreviewSlot(id, label, x, y + (ROW - BUTTON) / 2, width, BUTTON, icon)

    fun keys(page: String, docked: Boolean): List<PreviewSlot> = buildList {
        val phrase = page == "phrase"
        val more = page == "clipMore"
        add(PreviewSlot("panel_back", "返回键盘", LEFT, 41, 90, 90, "up", destination = BoardPages.HOME))
        add(PreviewSlot(PanelParts.CLIP, "剪贴板与常用语分段", 346, 39, 388, 98, "segment"))
        if (more) add(PreviewSlot("clip_delete", "删除", 828, 41, 90, 90, "trash"))
        add(PreviewSlot("clip_more", if (phrase) "添加" else "更多", 954, 41, 90, 90,
            if (phrase) "plus" else "more", destination = when (page) {
                "clip" -> "clipMore"
                "clipMore" -> "clip"
                else -> null
            }))
        if (phrase) {
            add(row(true, PHRASE + 2 * STEP, RIGHT, "收到，谢谢！"))
            add(action("phrase_pin", "置顶", PIN, PHRASE, "pin"))
            add(action("phrase_edit", "编辑", EDIT, PHRASE, "pencil"))
            add(action("phrase_remove", "删除", DELETE, PHRASE, "trash"))
            add(action("phrase_confirm", "确认删除", CONFIRM, PHRASE + STEP, "action:trash", RIGHT - CONFIRM))
        } else {
            add(row(false, CLIP + EXTRA + STEP, RIGHT, "周六上午，图书馆见。"))
            add(PreviewSlot("clip_keyword", "剪贴板快捷词", if (more) 116 else 78, CLIP + ROW, 181, 72,
                "sample", hint = "图书馆"))
            if (!more) {
                val y = CLIP + EXTRA / 2
                add(action("clip_add", "加常用语", ADD, y, "action:plus", SPLIT - GAP - ADD))
                add(action("clip_split", "选词", SPLIT, y, "action:split", DELETE - GAP - SPLIT))
                add(action("clip_remove", "删除", DELETE, y, "trash"))
                add(action("clip_confirm", "确认删除", CONFIRM, CLIP + EXTRA + 2 * STEP,
                    "action:trash", RIGHT - CONFIRM))
            }
        }
    }.map { it.inPanel(docked) }

    /** Drawn before the keys so the shortcut inside the first card keeps its own hit box. */
    fun examples(page: String, docked: Boolean): List<PreviewSlot> = when (page) {
        "clip" -> listOf(
            row(false, CLIP, ADD - GAP, "图书馆见", tall = true),
            row(false, CLIP + EXTRA + 2 * STEP, CONFIRM - GAP, "明天下午三点一起出发"),
        )
        "clipMore" -> listOf(
            row(false, CLIP, RIGHT, "这周末一起去图书馆。", tall = true),
            row(false, CLIP + EXTRA + 2 * STEP, RIGHT, "明天下午三点一起出发"),
        )
        "phrase" -> listOf(
            row(true, PHRASE, PIN - GAP, "稍后给你回消息"),
            row(true, PHRASE + STEP, UNPIN - GAP, "我已到达约定地点"),
            action("phrase_pin", "取消置顶", UNPIN, PHRASE + STEP, "unpin"),
        )
        else -> emptyList()
    }.map { it.inPanel(docked) }
}
