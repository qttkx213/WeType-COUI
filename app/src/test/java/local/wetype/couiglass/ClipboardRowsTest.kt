package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardRowsTest {
    @Test fun wholeRightThirdIncludesKeywordsButNotTheRestOfTheCard() {
        assertFalse(clipboardHandleHit(671.9f, 20f, 1008, 224, true))
        assertTrue(clipboardHandleHit(672f, 0f, 1008, 224, true))
        assertTrue(clipboardHandleHit(840f, 183f, 1008, 224, true))
        assertTrue(clipboardHandleHit(1007f, 223f, 1008, 224, true))
        assertFalse(clipboardHandleHit(1008f, 20f, 1008, 224, true))
        assertFalse(clipboardHandleHit(840f, 224f, 1008, 224, true))
        assertFalse(clipboardHandleHit(426f, 42f, 640, 88, true))
        assertTrue(clipboardHandleHit(427f, 42f, 640, 88, true))
    }

    @Test fun hiddenButtonKeepsItsOwnTapBounds() {
        assertTrue(clipboardHandleHit(0f, 0f, 86, 110))
        assertTrue(clipboardHandleHit(85.9f, 109.9f, 86, 110))
        assertFalse(clipboardHandleHit(-1f, 50f, 86, 110))
        assertFalse(clipboardHandleHit(86f, 50f, 86, 110))
        assertFalse(clipboardHandleHit(40f, 110f, 86, 110))
        assertFalse(clipboardHandleHit(40f, -1f, 86, 110))
    }

    @Test fun swipeHasPriorityOnlyInTheRightThirdAndOnlyForHorizontalMovement() {
        assertEquals(ClipboardGesture.SWIPE, clipboardGesture(true, false, false, 40f, 3f, true))
        assertEquals(ClipboardGesture.NATIVE, clipboardGesture(false, false, false, 40f, 3f, true))
        assertEquals(ClipboardGesture.NATIVE, clipboardGesture(true, false, false, 10f, 40f, false))
        assertEquals(ClipboardGesture.PULL, clipboardGesture(false, false, false, 40f, 3f, false))
        assertEquals(ClipboardGesture.PULL, clipboardGesture(true, false, false, -40f, 3f, false))
    }

    @Test fun buttonDragsStayIndependentExceptForDeliberateRightSwipe() {
        assertEquals(ClipboardGesture.PULL, clipboardGesture(false, true, true, 60f, 3f, false))
        assertEquals(ClipboardGesture.PULL, clipboardGesture(false, true, true, -30f, 25f, false))
        assertEquals(ClipboardGesture.PULL, clipboardGesture(false, true, true, 1f, 60f, false))
        assertEquals(ClipboardGesture.SWIPE, clipboardGesture(false, true, true, -60f, 5f, false))
        assertEquals(ClipboardGesture.SWIPE, clipboardGesture(false, true, false, -60f, 25f, false))
        assertEquals(ClipboardGesture.NATIVE, clipboardGesture(false, true, false, -60f, 25f, true))
    }
    @Test fun tapsShortDragsAndCancellationNeverClickMore() {
        assertFalse(clipboardToggle(false, 0f, 16, 8f, true))
        assertFalse(clipboardToggle(false, 23f, 16, 8f, true))
        assertTrue(clipboardToggle(false, 24f, 16, 8f, true))
        assertTrue(clipboardToggle(true, -24f, 16, 8f, true))
        assertFalse(clipboardToggle(false, 200f, 16, 8f, false))
        assertFalse(clipboardToggle(true, -200f, 16, 8f, false))
    }

    @Test fun onlyAnOpenRowMayRevealDeleteConfirmation() {
        assertEquals(310, clipboardPreviewWidth(450, false, true, 310))
        assertEquals(0, clipboardPreviewWidth(140, false, true, 0))
        assertEquals(140, clipboardPreviewWidth(140, true, true, 0))
        assertEquals(310, clipboardPreviewWidth(310, false, false, 0))
    }
}
