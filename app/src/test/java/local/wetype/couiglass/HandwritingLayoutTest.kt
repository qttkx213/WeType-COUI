package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandwritingLayoutTest {
    @Test fun fitsAllSymbolsOrReservesOneWholePageKeyAndGap() {
        assertEquals(6, handwritingPageSize(720, 120, 12, 6))
        assertEquals(4, handwritingPageSize(720, 120, 12, 9))
        assertEquals(5, handwritingPageSize(732, 120, 12, 9))
        assertEquals(1, handwritingPageSize(252, 120, 12, 3))
        assertNull(handwritingPageSize(251, 120, 12, 3))
        assertNull(handwritingPageSize(720, 0, 12, 9))
    }

    @Test fun symbolFooterDistributesFreeWidthWithoutMovingTheHitBox() {
        val gap = symbolFooterGap(191f, 130, 0, 156, 9f)!!
        val right = 191f - 2 * gap
        assertEquals(130f, right - gap, .001f)
        assertEquals(gap, 191f - gap - right, .001f)
        assertEquals(24f, symbolFooterGap(191f, 130, 0, 143, 9f)!!, 0f)
    }

    @Test fun retainsNativeFooterIfTrackOrReturnWouldOverlap() {
        assertNull(symbolFooterGap(191f, 130, 0, 175, 9f))
        assertNull(symbolFooterGap(191f, 130, 0, 105, 9f))
    }
}
