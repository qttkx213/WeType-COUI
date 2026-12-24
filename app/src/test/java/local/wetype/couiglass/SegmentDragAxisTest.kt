package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Test

class SegmentDragAxisTest {
    @Test fun diagonalDragsLockInEitherHorizontalDirection() {
        for (dx in listOf(-48f, 48f)) {
            for (dy in listOf(-72f, 72f)) {
                assertEquals(SegmentDragAxis.HORIZONTAL, segmentDragAxis(dx, dy, 24))
            }
        }
    }

    @Test fun verticalMotionAndTapJitterDoNotLock() {
        assertEquals(SegmentDragAxis.VERTICAL, segmentDragAxis(20f, -42f, 24))
        assertEquals(SegmentDragAxis.VERTICAL, segmentDragAxis(48f, 73f, 24))
        assertEquals(SegmentDragAxis.PENDING, segmentDragAxis(24f, -12f, 24))
    }
}
