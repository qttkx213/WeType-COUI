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

    @Test fun editorUsesFourEqualCardsPerRow() {
        val grid = editorGrid(23)
        assertEquals(3, grid.count)
        assertEquals(200, grid.size)
        assertEquals(48, grid.rowGap)
        assertEquals(3 * grid.stride, grid.rowWidth + 56)
        for (page in 0 until grid.count) {
            for (column in 0..3) {
                val top = 8 * page + column
                val bottom = top + 4
                assertEquals(0, grid.row(top))
                assertEquals(1, grid.row(bottom))
                assertEquals(40 + 248 * column, grid.start(top) - grid.offset(page))
                assertEquals(grid.start(top), grid.start(bottom))
            }
        }
    }

    @Test fun editorSingleItemTailStartsInTheTopLeft() {
        for (fullPages in 1..3) {
            val last = fullPages * 8
            val grid = editorGrid(last + 1, stride = 1081)
            assertEquals(fullPages + 1, grid.count)
            assertEquals(0, grid.row(last))
            assertEquals(grid.start(0), grid.start(last) - grid.offset(fullPages))
            assertEquals(grid.offset(fullPages), grid.rowWidth + 56 - grid.stride)
        }
    }

    @Test fun editorPagePositionAndCardsUseTheSameContinuousOffset() {
        val grid = editorGrid(23)
        val middle = grid.stride / 2
        assertEquals(0.5f, grid.position(middle), 0f)
        assertEquals(2f, grid.position(grid.offset(2)), 0f)
        // At this drag offset, both pages have a card crossing a viewport edge.
        val scroll = 348
        val outgoing = 28 + grid.start(1) - scroll
        val incoming = 28 + grid.start(9) - scroll
        assertTrue(outgoing < 0 && outgoing + grid.size > 0)
        assertTrue(incoming < grid.stride && incoming + grid.size > grid.stride)
        assertEquals(scroll.toFloat() / grid.stride, grid.position(scroll), 0f)
        assertTrue(grid.position(middle - 1) < 0.5f)
        assertTrue(grid.position(middle + 1) > 0.5f)
    }

    @Test fun editorSnapsToTheNearestCenterOrInTheFlingDirection() {
        val grid = editorGrid(23)
        val center = grid.offset(1)
        assertEquals(1, grid.snapPage(center + 200, velocityX = 0))
        assertEquals(2, grid.snapPage(center + 600, velocityX = 0))
        assertEquals(2, grid.snapPage(center + 200, velocityX = 1))
        assertEquals(1, grid.snapPage(center + 600, velocityX = -1))
        assertEquals(1, grid.snapPage(center, velocityX = 1))
        assertEquals(0, grid.snapPage(-1, velocityX = -1))
        assertEquals(2, grid.snapPage(grid.offset(2) + 1, velocityX = 1))
    }

    private fun editorGrid(items: Int, stride: Int = 1080) = ToolbarEditorGrid(stride, 56, items, 200, 48, 456, 48)

    private fun next(page: Int, centered: Boolean = true, dragging: Boolean = false) =
        steps.next(page, centered, dragging)
}
