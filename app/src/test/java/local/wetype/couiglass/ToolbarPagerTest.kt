package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarPagerTest {
    private val steps = ToolbarPageSteps()

    @Test fun fastDragWaitsForEveryWholePage() {
        steps.aim(0, adjacent = true)
        steps.dragTo(5f, count = 4)
        assertEquals(1, next(0))
        assertEquals(-1, next(0))
        assertEquals(-1, next(1, centered = false))
        assertEquals(2, next(1))
        assertEquals(3, next(2))
        assertEquals(-1, next(3))
        assertFalse(steps.active)
    }

    @Test fun reversingDuringASnapWaitsForThatSnapBeforeReturning() {
        steps.aim(0, adjacent = true)
        steps.dragTo(3f, count = 4)
        assertEquals(1, next(0))
        steps.dragTo(-1f, count = 4)
        assertEquals(-1, next(0))
        assertEquals(0, next(1))
        assertEquals(-1, next(0))
    }

    @Test fun hysteresisAndTapDestinationStayDistinct() {
        steps.aim(1, adjacent = true)
        steps.dragTo(1.55f, count = 4)
        assertEquals(-1, next(1, dragging = true))
        assertTrue(steps.active)
        steps.dragTo(1.65f, count = 4)
        steps.dragTo(1.50f, count = 4)
        assertEquals(2, next(1, dragging = true))
        steps.clear()
        steps.aim(3, adjacent = false)
        assertEquals(1, next(1, centered = false))
        assertEquals(3, next(1))
    }

    @Test fun editorRowsFillWholeViewportsEvenWithOddWidths() {
        val stride = 1009
        val inset = 28
        val grid = ToolbarEditorGrid(stride, 2 * inset, columns = 16)
        assertEquals(4, grid.count)
        assertEquals(4 * stride, grid.rowWidth + 2 * inset)
        assertEquals(grid.start(2), grid.cardWidth(0, 2)) // wide card ends at the third column
        for (page in 0 until grid.count) {
            val slot = 4 * page
            assertEquals(page * stride, grid.start(slot))
            val right = inset + grid.start(slot + 3) + grid.cardWidth(slot + 3, 1)
            assertEquals(grid.offset(page) + stride - inset, right)
        }
        assertEquals(2.5f, grid.position(grid.offset(2) + stride / 2), .001f)
        assertEquals(3f, grid.position(grid.offset(3)), .001f)
    }

    @Test fun editorCentersSparseTailWithoutChangingCardSizeOrBorrowingFromPreviousPage() {
        val stride = 1008
        val inset = 28
        for (tail in 1..3) {
            val grid = ToolbarEditorGrid(stride, 2 * inset, columns = 12 + tail)
            val last = grid.offset(3)
            val left = inset + grid.start(12) - last
            val right = inset + grid.start(11 + tail) + grid.cardWidth(11 + tail, 1) - last
            assertEquals(4, grid.count)
            assertEquals(grid.rowWidth + 2 * inset - stride, last)
            assertEquals(left, stride - right)
            assertEquals(grid.cardWidth(4, 1), grid.cardWidth(12, 1))
            assertTrue(inset + grid.start(11) + grid.cardWidth(11, 1) < last)
        }
    }

    @Test fun editorShowsOnlyWholeCardsThroughoutTheSwipe() {
        val stride = 1009
        val left = 27
        val right = 29
        val gutter = minOf(left, right)
        for (columns in 13..16) {
            val grid = ToolbarEditorGrid(stride, left + right, columns)
            for (x in -gutter..(grid.offset(grid.count - 1) + gutter)) {
                val page = ((x + stride / 2) / stride).coerceIn(0, grid.count - 1)
                val visibleLeft = grid.visibleOffset(x, gutter)
                val visibleRight = visibleLeft + stride
                if (x == grid.offset(page)) assertEquals(x.toFloat(), visibleLeft, 0f)
                for (slot in 0 until columns) {
                    if (slot == 1) continue // The wide first card already covers this slot.
                    val start = left + grid.start(slot)
                    val end = start + grid.cardWidth(slot, if (slot == 0) 2 else 1)
                    val valid = if (slot / 4 == page) start >= visibleLeft && end <= visibleRight
                        else end <= visibleLeft || start >= visibleRight
                    assertTrue("Scroll $x, slot $slot of $columns", valid)
                }
            }
        }
    }

    private fun next(page: Int, centered: Boolean = true, dragging: Boolean = false) =
        steps.next(page, centered, dragging)
}
