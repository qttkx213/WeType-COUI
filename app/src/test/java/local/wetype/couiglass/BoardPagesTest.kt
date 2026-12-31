package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class BoardPagesTest {
    private val host = "com.tencent.wetype.plugin.hld.keyboard.selfdraw."
    private val grid = "com.tencent.wetype.plugin.hld.symbol.ImeSymbolKeyboardView"

    @Test fun everySettingHasAVisibleFaceAndOnlyKnownDestinations() {
        assertEquals(BoardPages.HOME, BoardPages.pageTitles.keys.first())
        val all = mutableSetOf<String>()
        for (page in BoardPages.pageTitles.keys) {
            val slots = BoardPages.slots(page)
            assertTrue(slots.isNotEmpty())
            for ((index, slot) in slots.withIndex()) {
                val description = "$page / ${slot.id}"
                assertTrue(description, slot.id.isNotEmpty() && '.' !in slot.id)
                assertTrue(description, slot.left >= 0 && slot.left + slot.width <= 998)
                assertTrue(description, slot.top >= 60 && slot.top + slot.height <= 814)
                assertTrue(description, slot.width > 0 && slot.height > 0)
                slot.destination?.let { assertTrue(description, it in BoardPages.pageTitles) }
                assertTrue(description, keyName(slot.id).isNotBlank())
                assertTrue(description, BoardAppearance.DEFAULT.radiusPercent(slot.id) in 1..100)
                all += slot.id
                for (previous in slots.take(index)) {
                    assertTrue("$description overlaps ${previous.id}",
                        previous.left + previous.width <= slot.left || previous.top + previous.height <= slot.top ||
                            slot.left + slot.width <= previous.left || slot.top + slot.height <= previous.top)
                }
            }
        }
        for (slot in ToolbarLayout.available) {
            assertNotNull(BoardPages.slot(slot.id))
            assertTrue(BoardPages.canReplace(slot.id))
            assertFalse(BoardPages.isText(slot.id))
            slot.destination?.let { assertTrue(it in BoardPages.pageTitles) }
            all += slot.id
        }
        assertEquals(('a'..'z').map { it.toString() }.toSet(), BoardPages.ids.filter { it.length == 1 }.toSet())
        assertEquals(BoardAppearance.ids, all)
    }

    @Test fun numberPagesMatchOwnerAndRawIdsEvenWhenTheyUseTheSamePrefix() {
        val owner = host + "S13ChineseNumberSymbolKeyboard"
        val english = host + "S12EnglishNumberSymbolKeyboard"
        val digits = host + "S4NumberKeyboard"
        val pure = host + "S26PureNumberKeyboard"
        for (i in 0..9) {
            val ids = listOf(BoardAppearance.keyId(owner, "S12_key_$i"),
                BoardAppearance.keyId(english, "S12_key_$i"),
                BoardAppearance.keyId(digits, "S4_key_$i"),
                BoardAppearance.keyId(pure, "S26_key_$i"))
            assertEquals(4, ids.filterNotNull().distinct().size)
            for (id in ids.filterNotNull()) {
                assertEquals(i.toString(), BoardPages.slot(id)?.label)
                assertTrue(BoardPages.isText(id))
                assertFalse(BoardPages.isLetter(id))
            }
        }
        assertNull(BoardAppearance.keyId(owner, "S13_key_0"))
        assertNull(BoardAppearance.keyId(digits, "S4_key_11"))
        assertNull(BoardAppearance.keyId("other.S4NumberKeyboard", "S4_key_1"))
        assertEquals("换行", BoardPages.slot(BoardAppearance.keyId(owner, "S12_key_symbol_18")!!)?.label)
        assertNotEquals(BoardAppearance.keyId(digits, "back"), BoardAppearance.keyId(digits, "symbol"))
    }

    @Test fun navigationUsesTheStandard123PageAndSeparateSymbolOwner() {
        val digits = BoardPages.slot("num")!!.destination!!
        assertEquals("zh123", digits)
        val shortcuts = BoardPages.slots(digits).mapNotNull { it.destination }.toSet()
        assertTrue(shortcuts.containsAll(listOf("pad", "symbols", "emoji", BoardPages.HOME)))
        assertTrue(BoardAppearance.supports(grid))
        for (index in 1..28) {
            val id = BoardAppearance.keyId(grid, "S5_key_$index")
            assertTrue(id in BoardAppearance.ids)
            assertNull(BoardAppearance.keyId(host + "S5SymbolKeyboard", "S5_key_$index"))
        }
        assertNull(BoardAppearance.keyId(grid, "S5_key_29"))
        assertNull(BoardAppearance.keyId(grid, "delete"))
        assertNotNull(BoardAppearance.keyId(host + "S5SymbolKeyboard", "delete"))
    }

    @Test fun numberPadReflectsTheEntryLayoutButKeepsTheSameKeyPreferences() {
        val keys = BoardPages.slots("pad").map { it.id }.toSet()
        for (page in listOf("pad", "pad9", "padDone")) {
            val slots = BoardPages.slots(page)
            assertEquals(keys, slots.map { it.id }.toSet())
            assertEquals(10, slots.count { it.id.startsWith("pad_S4_key_") })
            val bottom = slots.filter { it.top > 640 }.sortedBy { it.left }
            assertEquals(if (page == "pad9") listOf("pad_symbol", "pad_back") else listOf("pad_back", "pad_symbol"),
                bottom.take(2).map { it.id })
            assertEquals(page == "pad9", BoardPages.isText("pad_back", page))
            assertEquals(if (page == "pad") "换行" else "完成", BoardPages.slot("pad_enter", page)?.label)
            assertEquals(page != "pad", bottom.last().accentAction)
        }
        for (page in listOf("t9", "double9", "stroke", "hand", "fullHand")) {
            val digits = BoardPages.slots(page).single { it.id == "${page}_num" }
            assertEquals("pad9", digits.destination)
        }
    }

    @Test fun multilineNumberPagesHaveOnlyOneNewlineAndAWiderSpace() {
        for (group in listOf("zh123", "en123")) {
            val regular = BoardPages.slots(group)
            val done = BoardPages.slots("${group}Done")
            val newline = "${group}_S12_key_symbol_18"
            assertEquals(regular.map { it.id }, done.map { it.id } - newline)
            assertEquals(1, regular.count { it.label == "换行" })
            assertEquals(1, done.count { it.label == "换行" })
            assertEquals("换行", regular.last().label)
            assertEquals("完成", done.last().label)
            assertEquals("pad", regular.single { it.icon == "digits" }.destination)
            assertEquals("padDone", done.single { it.icon == "digits" }.destination)
            val space = regular.single { it.id == "${group}_space" }
            val extra = done.single { it.id == newline }
            assertEquals(extra.left + extra.width, space.left + space.width)
        }
    }

    @Test fun candidatePagesShareGridAndTabsAndKeepTheKeyboardHomeUnchanged() {
        val controls = setOf("candidate_collapse", "candidate_delete", "candidate_pinyin", "candidate_next",
            "candidate_stroke", "seg_words", "candidate_cells")
        for (page in listOf("words", "single", "firstStroke")) {
            val slots = BoardPages.slots(page)
            assertEquals(if (page == "firstStroke") controls + "seg_strokes" else controls, slots.map { it.id }.toSet())
            assertEquals("composing", slots.single { it.id == "candidate_collapse" }.destination)
            assertEquals(if (page == "firstStroke") "single" else "firstStroke",
                slots.single { it.id == "candidate_stroke" }.destination)
        }
        for (page in listOf("composing", "find", "find9")) {
            val header = BoardPages.slots(page).single { it.top < 210 }
            assertEquals("candidate_expand", header.id)
            assertEquals("words", header.destination)
        }
        assertTrue(BoardPages.hasToolbar(BoardPages.HOME))
        assertFalse(BoardPages.hasToolbar("composing"))
        assertFalse(BoardPages.isText("shift", BoardPages.HOME))
        assertTrue(BoardPages.isText("shift", "composing"))
        assertTrue(BoardPages.canReplace("candidate_stroke"))
        assertFalse(BoardPages.canReplace("candidate_pinyin"))
        assertFalse(BoardPages.canReplace("tray_symbols"))
        assertFalse(BoardPages.canReplace("unknown"))
    }

    @Test fun aliasesStayLocalToTheirLayoutsAndHandwritingMarksAreNotButtons() {
        for (layout in listOf("S9DoublePinQwertyKeyboard", "S17WuBiQwertyKeyboard")) {
            assertEquals("w", BoardAppearance.keyId(host + layout, "S2_key_w"))
            assertNull(BoardAppearance.keyId(host + layout, "S3_key_w"))
        }
        assertNotNull(BoardAppearance.keyId(host + "S8DoublePinT9Keyboard", "S1_key_2"))
        assertNull(BoardAppearance.keyId(host + "S8DoublePinT9Keyboard", "S8_key_2"))
        assertNull(BoardAppearance.keyId(host + "S27HandwriteT9Keyboard", "S1_key_2"))
        assertNull(BoardAppearance.keyId(host + "S28HandwriteT26Keyboard", "S2_key_w"))
        for (page in listOf("S27HandwriteT9Keyboard", "S28HandwriteT26Keyboard")) {
            for (raw in listOf("return", "delete", "enter")) assertNotNull(BoardAppearance.keyId(host + page, raw))
        }
        assertNull(BoardAppearance.keyId(host + "S11EmojiKeyboard", "s11_content_recyclerview"))
        assertTrue(BoardPages.slots("emoji").none { it.top in 200..600 })
    }

    @Test fun emojiHeaderHasNoCustomButtonButToolbarCardRemainsEditable() {
        for (page in listOf("emoji", "emojiSend")) {
            val slots = BoardPages.slots(page)
            assertEquals(listOf("emoji_more"), slots.filter { it.top < 200 }.map { it.id })
            assertTrue(slots.none { it.id == "tool_sticker" || it.label == "定制表情" })
        }
        val card = BoardPages.slots("edit2").single { it.id == "tool_sticker" }
        assertEquals("定制表情", card.label)
        assertEquals(card, BoardPages.slot(card.id))
        assertTrue(card.id in BoardAppearance.ids)
    }

    @Test fun toolBindingsSurviveReorderingAndUnknownLabelsAreIgnored() {
        assertEquals("choose_double", BoardPages.cardId("小鹤双拼[arrow]"))
        assertEquals("tool_ai", BoardPages.cardId("问 AI"))
        assertEquals("tool_clipboard", BoardPages.cardId("剪贴板"))
        assertNull(BoardPages.cardId(null))
        assertNull(BoardPages.cardId("unknown"))
        assertNotEquals(BoardPages.cardId("剪贴板"), "clipboard")
        assertEquals(BoardPages.slots(BoardPages.HOME), BoardPages.slots("retired_page"))
    }
}
