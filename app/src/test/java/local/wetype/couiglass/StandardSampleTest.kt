package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StandardSampleTest {
    @Test fun samplesReuseResolvedStylesAndPreserveTheManualDraft() {
        val key = KeyAppearance(textSize = 123, face = BoardTint(0xff542653.toInt()))
        for (part in Extra.entries) {
            val manual = BoardAppearance().update(part, ExtraStyle(false, key))
            assertSame(key, manual.sampleKey(part))
            val tinted = manual.update(part, ExtraStyle(true, key))
                .copy(tones = BoardTones.fromSeed(0xff365951.toInt(), true))
            val resolved = when (part) {
                Extra.WORDS -> tinted.candidates
                Extra.BUBBLE -> tinted.bubble
                Extra.MENU -> tinted.longPress
            }
            assertSame(resolved, tinted.sampleKey(part))
            assertSame(key, tinted.extra(part).key)
        }
    }

    @Test fun standardToolbarProjectionReusesTheSameVisibleToolsAsSamples() {
        assertSame(StandardKeys.popup, StandardKeys.popup(null))
        val toolbar = ToolbarLayout.read(intArrayOf(256, 32, 8, 16, 1073741825, 1024, 4, 2, 32768, 512, 64))!!
        val sample = StandardKeys.popup(toolbar).filter { it.top < 172 }
        val standard = StandardBoard.slots("home", toolbar, "w").filter { it.top < 172 }
        assertEquals(sample, standard)
        for ((expected, actual) in sample.drop(1).zip(standard.drop(1))) assertSame(expected, actual)
    }

    @Test fun popupUsesDockedToolbarAndKeepsTheGAnchorAligned() {
        val slots = StandardKeys.popup
        val tools = slots.filter { it.top < 172 }
        assertEquals(listOf("logo", "keyboard", "clipboard", "traditional", "hide"), tools.map { it.id })
        assertFalse(slots.any { it.id == "dock" })
        val g = slots.single { it.id == "g" }
        assertEquals(540, g.left + g.width / 2)
        assertEquals(395, g.top + g.height / 2)
        assertEquals(26, slots.count { BoardPages.isLetter(it.id) })
        assertEquals(slots.size, slots.distinctBy { it.id }.size)
        for (slot in slots) {
            val original = BoardPages.slot(slot.id)!!
            assertEquals(original.hint, slot.hint)
            assertEquals(original.icon, slot.icon)
            assertTrue(slot.left >= 0 && slot.left + slot.width <= 1080)
        }
    }

    @Test fun candidatesAndPopupsShareTheSameFirstRow() {
        val first = StandardKeys.first
        assertEquals(first, StandardKeys.popup.filter { it.top == 172 })
        assertEquals("qwertyuiop", first.joinToString("") { it.id })
        assertEquals(954, StandardKeys.expand.left)
        assertTrue(StandardKeys.expand.top + StandardKeys.expand.height < first.first().top)
    }
}
