package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class StandardBoardTest {
    @Test fun clipboardActionsMatchTheStandardSwipedAndConfirmedRows() {
        val slots = StandardBoard.slots("clip", null, "clip_add")
        fun bounds(id: String) = slots.single { it.id == id }.run { listOf(left, top, width, height) }
        assertEquals(listOf(346, 39, 388, 98), bounds(PanelParts.CLIP))
        assertEquals(listOf(36, 420, 1008, 124), bounds("clip_row"))
        assertEquals(listOf(354, 228, 270, 120), bounds("clip_add"))
        assertEquals(listOf(660, 228, 228, 120), bounds("clip_split"))
        assertEquals(listOf(924, 228, 120, 120), bounds("clip_remove"))
        assertEquals(listOf(816, 566, 228, 120), bounds("clip_confirm"))
        val examples = ClipboardPreview.examples("clip", docked = true)
        val first = examples.first()
        assertEquals(listOf(36, 176, 282, 224), listOf(first.left, first.top, first.width, first.height))
        val chip = slots.single { it.id == "clip_keyword" }
        assertTrue(chip.left >= first.left && chip.left + chip.width <= first.left + first.width)
        assertTrue(chip.top >= first.top + 124 && chip.top + chip.height <= first.top + first.height)
        assertTrue(examples.all { it.id == "clip_row" })
    }

    @Test fun phraseActionsLeaveRoomForTheTipAndShareThePinSetting() {
        val keys = StandardBoard.slots("phrase", null, "phrase_pin")
        val sample = ClipboardPreview.examples("phrase", docked = true)
        assertEquals(271, sample.first().top)
        val pin = keys.single { it.id == "phrase_pin" }
        val unpin = sample.single { it.id == pin.id }
        assertEquals("pin", pin.icon)
        assertEquals("unpin", unpin.icon)
        assertEquals(listOf(612, 768, 924), keys.filter { it.top == 273 }.map { it.left })
        assertEquals(listOf(660, 816), (sample + keys).filter { it.top == 417 }.map { it.left })
        assertEquals("phrase_confirm", keys.single { it.top == 417 }.id)
        for (page in listOf("clip", "clipMore", "phrase")) {
            val floating = ClipboardPreview.examples(page, false) + BoardPages.slots(page)
            val standard = ClipboardPreview.examples(page, true) + StandardBoard.slots(page, null, "panel_back")
            assertEquals(standard.size, floating.size)
            for ((actual, expected) in floating.zip(standard)) {
                assertNotNull(BoardPages.slot(actual.id, page))
                assertEquals(expected.id, actual.id)
                assertTrue(kotlin.math.abs(StandardBoard.x(actual.left) - expected.left) <= 1)
                assertTrue(kotlin.math.abs(StandardBoard.y(actual.top) - expected.top) <= 1)
                assertTrue(kotlin.math.abs(StandardBoard.x(actual.left + actual.width) - expected.left - expected.width) <= 1)
                assertTrue(kotlin.math.abs(StandardBoard.y(actual.top + actual.height) - expected.top - expected.height) <= 1)
            }
        }
    }

    @Test fun dockedRowsMatchStandardMeasurementAndPreserveActionBounds() {
        val keys = StandardBoard.slots("home", null, "space")
        assertFalse(keys.any { it.id == "dock" })
        for (expected in StandardKeys.popup) assertEquals(expected, keys.single { it.id == expected.id })
        val space = keys.single { it.id == "space" }
        assertEquals(listOf(387, 646, 334, 130), listOf(space.left, space.top, space.width, space.height))
        assertEquals(144, StandardBoard.HEIGHT - space.top - space.height)
        val shape = KeyGeometry(enabled = true, left = 60, right = 110, x = -10, y = 20)
        assertEquals(283.9f, shape.width(space.width.toFloat(), 100), .01f)
        assertEquals(8.35f, shape.shiftX(space.width.toFloat(), 100), .01f)
        assertEquals(26f, shape.shiftY(space.height.toFloat(), 100), .01f)
    }

    @Test fun everyPageRetainsItsOwnLabelsHintsContentKindsAndDestinations() {
        for (page in BoardPages.pageTitles.keys) {
            val source = BoardPages.slots(page)
            val layout = StandardBoard.slots(page, null, source.last().id)
            assertEquals(page, source.filterNot { it.id == "dock" }.map { it.id }, layout.map { it.id })
            layout.forEachIndexed { i, key ->
                val original = source.single { it.id == key.id }
                assertEquals(original.copy(left = key.left, top = key.top, width = key.width, height = key.height), key)
                val name = "$page ${key.id}"
                assertTrue(name, key.left >= 0 && key.left + key.width <= StandardBoard.WIDTH)
                assertTrue(name, key.top >= 0 && key.top + key.height < 820)
                for (other in layout.take(i)) assertTrue("$name overlaps ${other.id}",
                    key.left >= other.left + other.width || key.left + key.width <= other.left ||
                        key.top >= other.top + other.height || key.top + key.height <= other.top)
            }
        }
    }

    @Test fun offscreenToolIsVisibleWithPinnedHideAndDockOnlyWhenEditingIt() {
        val bits = intArrayOf(256, 32, 8, 16, 1073741825, 1024, 4, 2, 32768, 512, 64)
        val toolbar = ToolbarLayout.read(bits)!!
        for (bit in bits) {
            val selected = ToolbarLayout.function(bit)!!
            val bar = StandardBoard.slots("home", toolbar, selected).filter { it.top < 172 }
            assertEquals("logo", bar.first().id)
            assertEquals("hide", bar.last().id)
            assertEquals(selected == "dock", bar.any { it.id == "dock" })
            assertTrue(selected, bar.any { it.id == selected })
            for ((a, b) in bar.zipWithNext()) assertTrue(a.left + a.width < b.left)
        }
    }
}
