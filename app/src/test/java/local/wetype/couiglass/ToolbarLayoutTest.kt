package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class ToolbarLayoutTest {
    private val home = BoardPages.HOME
    private val normal = listOf(64, 512, 4, 32768)
    private fun layout(values: List<Int>, pinned: Boolean = false) =
        checkNotNull(ToolbarLayout.read(ToolbarLayout.ordered(values, pinned)))

    @Test fun reverseAdapterUsesActualOrderAndIncludesTheFixedHideButtonOnce() {
        val row = layout(normal).row(home)!!
        assertEquals(listOf("keyboard", "clipboard", "traditional", "hide"), row.fixed.map { it.id })
        assertEquals(listOf(534, 643, 752, 861), row.fixed.map { it.left })
        assertTrue(row.scrolling.isEmpty())
        assertEquals(row.fixed, layout(normal.drop(1), pinned = true).row(home)!!.fixed)
        assertEquals(row.fixed, layout(normal, pinned = true).row(home)!!.fixed)
        assertEquals(listOf("hide", "keyboard"), layout(listOf(32768, 64)).row(home)!!.fixed.map { it.id })
        val floating = layout(normal + 256)
        assertEquals(BoardPages.slots(home), floating.row(home)!!.merge(home))
        assertEquals(409, floating.row(home)!!.gapEnd)
        assertEquals(StandardKeys.popup, StandardKeys.popup(floating))
    }

    @Test fun unavailableInvalidAndEmptyToolbarsAreDifferent() {
        assertNull(ToolbarLayout.read(null))
        assertNull(ToolbarLayout.read(intArrayOf(123)))
        assertNull(ToolbarLayout.ordered(listOf(null, "4", 0), false))
        assertArrayEquals(intArrayOf(4, 64), ToolbarLayout.ordered(listOf(64, 4, 123, 4), false))
        val empty = layout(emptyList())
        assertEquals(listOf("logo"), empty.row(home)!!.merge(home).filter { it.top < 200 }.map { it.id })
        assertEquals(listOf("logo"), StandardKeys.popup(empty).filter { it.top < 172 }.map { it.id })
        assertEquals(listOf("editor_done"),
            empty.row("edit")!!.merge("edit").filter { it.top < 200 }.map { it.id })
    }

    @Test fun coldStartRetainsOnlyTheLastKnownActionsInOrderIncludingAnEmptyList() {
        val row = layout(listOf(64, 2, 8, 16))
        assertEquals("bar_hand,bar_phrase,bar_emoji,hide", row.cacheIds())
        assertEquals(row, ToolbarLayout.restore(row.cacheIds()))
        assertEquals(layout(emptyList()), ToolbarLayout.restore(""))
        assertNull(ToolbarLayout.restore(null))
        assertNull(ToolbarLayout.restore("unknown,hide"))
        assertNull(ToolbarLayout.restore("hide,hide"))
    }

    @Test fun allMainAndEditorPagesRetainTheirKeysAndLongPressDestinations() {
        val actual = layout(listOf(64, 2, 8, 16))
        for (page in BoardPages.pageTitles.keys) {
            val template = BoardPages.slots(page)
            val row = actual.row(page)
            if (template.first().id !in setOf("logo", "editor_done")) {
                assertNull(page, row)
                continue
            }
            val keys = row!!.merge(page)
            assertEquals(template.first(), keys.first())
            assertEquals(template.filter { it.top >= 205 }, keys.filter { it.top >= 205 })
            assertEquals(listOf("find", "phrase", "emoji"), row.fixed.mapNotNull { it.destination })
            assertEquals(keys.size, keys.distinctBy { it.id }.size)
            assertTrue(row.gapEnd < row.fixed.first().left)
        }
        assertEquals(listOf("logo", "bar_hand", "bar_phrase", "bar_emoji", "hide"),
            StandardKeys.popup(actual).filter { it.top < 172 }.map { it.id })
    }

    @Test fun everyCustomizableBitHasAnIndependentAndRestorableShortcut() {
        val customizable = ((0..31).map { 1 shl it } + 1073741825).filter { PanelKeys.editor(it) != null }
        val ids = mutableSetOf<String>()
        for (bit in customizable) {
            val id = checkNotNull(ToolbarAppearance.function(bit))
            assertTrue(id, ids.add(id))
            assertNotEquals(id, PanelKeys.editor(bit))
            assertTrue(id in BoardAppearance.ids)
            assertEquals(id, layout(listOf(bit)).row(home)!!.fixed.single().id)
            val style = KeyAppearance(icon = 4, highlight = 147)
            val saved = BoardAppearance.DEFAULT.update(id, style).values()
            val restored = BoardAppearance.read(saved)
            assertEquals(style, restored.key(id))
            assertEquals(KeyAppearance.DEFAULT, restored.key(PanelKeys.editor(bit)!!))
        }
        assertTrue(KeyContent.mixed("bar_mic"))
        assertFalse(KeyContent.mixed("bar_voice"))
        assertEquals(220, layout(listOf(1073741825)).row(home)!!.fixed.single().width)
    }

    @Test fun overflowKeepsEveryToolReachableWithoutOverlappingTheLogo() {
        val all = (0..31).map { 1 shl it }.filter { ToolbarAppearance.function(it) != null && it != 64 } +
            1073741825
        val layout = layout(all, pinned = true)
        val main = layout.row(home)!!
        assertEquals(all.reversed().map(ToolbarAppearance::function), main.scrolling.map { it.id })
        assertEquals("hide", main.fixed.single().id)
        assertTrue(main.scrollEnd < main.fixed.single().left)
        assertTrue(main.gapEnd < ToolbarRow.START)
        assertTrue(layout.row("edit")!!.fixed.isEmpty())
        val sample = StandardKeys.popup(layout).filter { it.top < 172 }
        assertEquals("logo", sample.first().id)
        assertEquals("hide", sample.last().id)
        for ((a, b) in sample.zipWithNext()) assertTrue(a.left + a.width < b.left)
    }
}
