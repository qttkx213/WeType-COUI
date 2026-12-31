package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarPagerTest {
    private val steps = ToolbarPageSteps()

    @Test fun upwardDragDoesNotPageOrBecomeATapOnReturn() {
        val gesture = IndicatorGesture(12f)
        gesture.begin(540f, 2210f)
        assertTrue(gesture.tap)
        assertFalse(gesture.move(540f, 320f))
        assertFalse(gesture.paging)
        assertFalse(gesture.tap)
        assertFalse(gesture.move(549f, 2211f))
        assertFalse(gesture.tap)
        assertFalse(gesture.paging)
    }

    @Test fun verticalFirstCanBecomeAHorizontallyControlledDrag() {
        val gesture = IndicatorGesture(12f)
        gesture.begin(540f, 2210f)
        assertFalse(gesture.move(544f, 1200f))
        assertTrue(gesture.move(580f, 800f))
        assertTrue(gesture.paging)
        steps.aim(1, adjacent = true)
        steps.dragTo(1 + gesture.dx / 36f, 3)
        assertEquals(2, next(1, dragging = gesture.paging))
        assertFalse(gesture.move(492f, 2250f))
        steps.dragTo(1 + gesture.dx / 36f, 3)
        assertEquals(1, next(2, dragging = gesture.paging))
        assertEquals(0, next(1, dragging = gesture.paging))
    }

    @Test fun draggingHorizontallyThenUpKeepsOneGestureUntilRelease() {
        val gesture = IndicatorGesture(12f)
        gesture.begin(540f, 2210f)
        assertTrue(gesture.move(760f, 2210f))
        assertFalse(gesture.move(760f, 260f))
        assertTrue(gesture.paging)
        assertEquals(220f, gesture.dx, 0f)
        assertFalse(gesture.tap)
        gesture.reset()
        assertFalse(gesture.tap)
        assertFalse(gesture.paging)
        gesture.begin(504f, 2210f)
        assertFalse(gesture.move(504f, 2212f))
        assertTrue(gesture.tap)
    }

    @Test fun capsuleCanLeaveItsOldHitBoxAndStopsOnlyAtKeyboardEdge() {
        // A 48 dp hit area at 3x ends 72 px above the resting center.
        // An 84 px capsule moved by 52 px crosses that edge but remains inside the IME.
        assertEquals(0f, indicatorCorrection(730f - 52f - 42f, 730f - 52f + 42f, 920), 0f)
        assertEquals(0f, indicatorCorrection(490f, 695f, 1080), 0f)
        assertEquals(9.5f, indicatorCorrection(-9.5f, 80.5f, 920), 0f)
        assertEquals(-12f, indicatorCorrection(827f, 932f, 920), 0f)
    }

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

    @Test fun snapTimingMatchesTheFunctionPagerAt480Dpi() {
        // Half-page idle correction, short/long PagerSnapHelper flings and a one-dot tap.
        assertEquals(450, ToolbarSnap.DRAG.duration(540, 1080, 480))
        assertEquals(149, ToolbarSnap.FLING.duration(-240, 1080, 480))
        assertEquals(298, ToolbarSnap.FLING.duration(960, 1080, 480))
        assertEquals(170, ToolbarSnap.INDICATOR.duration(1080, 1080, 480))
        assertEquals(170, ToolbarSnap.INDICATOR.duration(-720, 720, 320))
        for (snap in ToolbarSnap.entries) assertEquals(0, snap.duration(0, 1080, 480))
    }

    @Test fun idleCorrectionIsQuinticWhileFlingAndDotsDecelerate() {
        assertEquals(.96875f, ToolbarSnap.DRAG.getInterpolation(.5f), 0f)
        assertEquals(.75f, ToolbarSnap.FLING.getInterpolation(.5f), 0f)
        assertEquals(.75f, ToolbarSnap.INDICATOR.getInterpolation(.5f), 0f)
        for (snap in ToolbarSnap.entries) {
            assertEquals(0f, snap.getInterpolation(0f), 0f)
            assertEquals(1f, snap.getInterpolation(1f), 0f)
        }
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
