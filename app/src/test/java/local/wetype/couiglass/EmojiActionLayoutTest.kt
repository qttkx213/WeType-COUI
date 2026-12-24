package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmojiActionLayoutTest {
    @Test fun centersFullWidthKeysAndMirrorsACenteredTrack() {
        val (backLeft, backRight) = span(back = true)!!
        val (deleteLeft, deleteRight) = span(back = false)!!

        assertEquals(120f, backRight - backLeft, 0f)
        assertEquals(backLeft, 160f - backRight, 0f)
        assertEquals(1080f - backRight, deleteLeft, 0f)
        assertEquals(1080f - backLeft, deleteRight, 0f)
    }

    @Test fun usesTheSameWidthEvenWhenTheTrackAndTouchSlotsAreAsymmetric() {
        val (backLeft, backRight) = span(back = true, trackLeft = 152f, trackRight = 910f, deleteLimit = 956f)!!
        val (deleteLeft, deleteRight) = span(back = false, trackLeft = 152f, trackRight = 910f, deleteLimit = 956f)!!

        assertEquals(backLeft, 152f - backRight, 0f)
        assertEquals(1080f - deleteRight, deleteLeft - 910f, 0f)
        assertEquals(956f, deleteLeft, 0f)
        assertEquals(78f, deleteRight - deleteLeft, 0f)
        assertEquals(deleteRight - deleteLeft, backRight - backLeft, 0f)
    }

    @Test fun rejectsCenteringWhenTheNativeSlotWouldPinchAKey() {
        assertNull(span(back = true, backLimit = 112f))
        assertNull(span(back = false, backLimit = 112f))
    }

    @Test fun widensBothSidesWithoutMovingTheRailWhenNativeSlotsAllowIt() {
        val (sideSpace, width) = widerEmojiActionLayout(160f, 12f, 145f, 9f, 86f, 74f, 18f)!!
        assertEquals(160f, sideSpace, 0f)
        assertEquals(104f, width, 0f)
        assertEquals(28f to 132f, centeredEmojiActionSpan(true, 1080, sideSpace, 1080f - sideSpace,
            12f, 145f, 935f, 1068f, width, 74f))
    }

    @Test fun keepsBothWidenedFacesInsideTheirNativeTouchSlotsWithEqualGaps() {
        // Prior 1080 px row: 160 px side spaces, 86 px face, and 37 px gaps.
        val (sideSpace, width) = widerEmojiActionLayout(160f, 12f, 123f, 9f, 120f, 74f, 18f)!!
        val trackRight = 1080f - sideSpace
        val back = centeredEmojiActionSpan(true, 1080, sideSpace, trackRight, 12f, 132f, 957f, 1068f, width, 74f)
        val delete = centeredEmojiActionSpan(false, 1080, sideSpace, trackRight, 12f, 132f, 957f, 1068f, width, 74f)
        assertEquals(104f, width, 0f)
        assertEquals(142f, sideSpace, 0f)
        assertEquals(19f to 123f, back)
        assertEquals(957f to 1061f, delete)
    }

    @Test fun retainsThePreviousLayoutWhenWideningWouldLoseTheSafeGaps() {
        assertNull(widerEmojiActionLayout(112f, 12f, 94f, 9f, 120f, 74f, 18f))
    }

    private fun span(back: Boolean, trackLeft: Float = 160f, trackRight: Float = 920f,
                     backLimit: Float = 148f, deleteLimit: Float = 932f) =
        centeredEmojiActionSpan(back, 1080, trackLeft, trackRight, 12f, backLimit, deleteLimit, 1068f, 120f, 74f)
}
