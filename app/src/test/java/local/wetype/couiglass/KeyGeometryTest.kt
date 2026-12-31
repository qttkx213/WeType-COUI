package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class KeyGeometryTest {
    private val geometry = KeyGeometry(true, left = 80, right = 120, top = 60, bottom = 110, x = -12, y = 8)

    @Test fun disabledByDefaultAndOlderSizesStillUseTheOriginalCenter() {
        val key = BoardAppearance.read(mapOf("appearance.q.size" to 85)).key("q")
        assertEquals(KeyGeometry.DEFAULT, key.geometry)
        for (g in listOf(key.geometry, geometry.copy(enabled = false))) {
            assertFalse(g.enabled)
            assertFalse(g.movesInk)
            assertEquals(85f, g.width(100f, key.size), .001f)
            assertEquals(170f, g.height(200f, key.size), .001f)
            assertEquals(0f, g.shiftX(100f, key.size), .001f)
            assertEquals(0f, g.shiftY(200f, key.size), .001f)
        }
    }

    @Test fun eachEdgeMovesIndependentlyAndInkFollowsTheNewCenter() {
        val left = KeyGeometry(true, left = 60)
        val top = KeyGeometry(true, top = 120)
        assertEquals(80f, left.width(100f, 100), .001f)
        assertEquals(10f, left.shiftX(100f, 100), .001f)
        assertEquals(50f, left.shiftX(100f, 100) + left.width(100f, 100) / 2, .001f)
        assertEquals(110f, top.height(100f, 100), .001f)
        assertEquals(-5f, top.shiftY(100f, 100), .001f)
        assertEquals(50f, top.shiftY(100f, 100) + top.height(100f, 100) / 2, .001f)
        assertFalse(KeyGeometry(true, top = 75, bottom = 75).movesInk)
        assertEquals(0f, top.shiftX(100f, 100), .001f)
        assertEquals(0f, left.shiftY(100f, 100), .001f)
    }

    @Test fun signedOffsetsUseTheSlotAndComposeWithTheExistingSize() {
        assertEquals(160f, geometry.width(200f, 80), .001f)
        assertEquals(68f, geometry.height(100f, 80), .001f)
        assertEquals(-8f, geometry.shiftX(200f, 80), .001f)
        assertEquals(18f, geometry.shiftY(100f, 80), .001f)
        assertEquals(-4f, geometry.shiftX(100f, 80), .001f)
        assertEquals(36f, geometry.shiftY(200f, 80), .001f)
    }

    @Test fun switchEditsOnlyItsFlagAndRetainsDormantValuesAfterReload() {
        val key = KeyAppearance(geometry = geometry)
        val on = BoardAppearance.DEFAULT.update("q", key)
        assertTrue(on.changesInk)
        assertTrue(on.movesInk)
        assertFalse(on.changesContent)
        val off = on.update("q", key.copy(geometry = geometry.copy(enabled = false)))
        val delta = buildMap<String, Any?> { off.changesSince(on) { name, value -> put(name, value) } }
        assertEquals(mapOf("appearance.q.geometry.enabled" to null), delta)
        val restored = BoardAppearance.read(off.values())
        assertEquals(off, restored)
        assertFalse(restored.movesInk)
        assertFalse(restored.changesInk)
        val hidden = restored.key("q")
        assertEquals(on, restored.update("q", hidden.copy(geometry = hidden.geometry.copy(enabled = true))))
        assertEquals(1, on.values()["appearance.q.geometry.enabled"])
        assertEquals(-12, on.values()["appearance.q.geometry.x"])
    }

    @Test fun copyUndoAndClearKeepTheOriginalGlyphAndInheritedRadius() {
        val source = KeyAppearance(geometry = geometry, size = 86, label = "甲")
        val target = KeyAppearance(icon = 4, radius = 10, geometry = KeyGeometry(x = 2))
        val before = BoardAppearance(globalRadius = 2).update("q", source).update("logo", target)
        val copied = before.copyKey("q", "logo")
        assertEquals(source.copy(icon = 4, label = null), copied.key("logo"))
        assertEquals(72, copied.drawingKey("logo").radius)
        assertEquals(before, copied.update("logo", target))
        val restored = BoardAppearance.read(copied.values())
        assertEquals(copied, restored)
        assertEquals(geometry, restored.drawingKey("logo").geometry)
        val reset = restored.update("logo", KeyAppearance.DEFAULT)
        val stored = restored.values().toMutableMap()
        reset.changesSince(restored) { name, value -> assertNull(value); stored.remove(name) }
        assertFalse(stored.keys.any { it.startsWith("appearance.logo.") })
        assertEquals(reset, BoardAppearance.read(stored))
    }

    @Test fun persistedBoundsAreClampedAndExtrasNeverAcquireKeyOffsets() {
        val board = BoardAppearance.read(mapOf(
            "appearance.space.geometry.enabled" to 1, "appearance.space.geometry.left" to -1,
            "appearance.space.geometry.right" to Int.MAX_VALUE, "appearance.space.geometry.top" to "bad",
            "appearance.space.geometry.x" to Int.MIN_VALUE, "appearance.space.geometry.y" to 210,
            "appearance.menu_style.geometry.enabled" to 1, "appearance.menu_style.geometry.x" to -7,
        ))
        assertEquals(KeyGeometry(true, left = 60, right = 120, x = -20, y = 20), board.key("space").geometry)
        assertTrue(board.extras.isEmpty())
    }

    @Test fun geometryRoundTripsOnEverySupportedSlot() {
        var board = BoardAppearance.DEFAULT
        for (id in BoardAppearance.ids) {
            board = board.update(id, KeyAppearance(geometry = geometry))
            assertEquals(if (PanelParts.fixedContent(id)) KeyGeometry.DEFAULT else geometry, board.key(id).geometry)
        }
        assertEquals(board, BoardAppearance.read(board.values()))
    }

    @Test fun dormantValuesAndPositionOnlyEditsPreserveHandwritingTrack() {
        val key = KeyAppearance(geometry = geometry)
        assertFalse(key.useSegmentTrack)
        assertTrue(key.copy(geometry = geometry.copy(enabled = false)).useSegmentTrack)
        assertTrue(key.copy(geometry = KeyGeometry(true, x = -17)).useSegmentTrack)
        assertFalse(key.copy(geometry = KeyGeometry.DEFAULT, radius = 0).useSegmentTrack)
    }
}
