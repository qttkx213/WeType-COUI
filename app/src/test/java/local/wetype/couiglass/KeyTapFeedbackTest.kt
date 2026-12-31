package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyTapFeedbackTest {
    @Test fun sameFrameUpCompletesTheVisualAttackOnlyOnce() {
        val attack = KeyTapFeedback.holdMillis(1_000L, 1_000L, true)
        assertTrue(attack in 1L..95L)
        assertEquals(attack - 8L, KeyTapFeedback.holdMillis(1_000L, 1_008L, true))
        assertEquals(0L, KeyTapFeedback.holdMillis(1_000L, 1_000L + attack, true))
        assertEquals(0L, KeyTapFeedback.holdMillis(1_000L, 1_650L, true))
    }

    @Test fun cancelScrollAndNonKeyControlsReleaseImmediately() {
        assertEquals(0L, KeyTapFeedback.holdMillis(10L, 11L, false))
        assertEquals(0L, KeyTapFeedback.holdMillis(null, 11L, true))
    }

    @Test fun skippedCandidateLayoutsAllowTheFirstDrawButCannotHoldAnInvisibleKey() {
        assertTrue(KeyTapFeedback.holdMillis(20L, 100L, true, awaitingDraw = true) > 0L)
        assertEquals(0L, KeyTapFeedback.holdMillis(20L, 100L, true, awaitingDraw = false))
        assertEquals(0L, KeyTapFeedback.holdMillis(20L, 100L, false, awaitingDraw = true))
        assertEquals(0L, KeyTapFeedback.holdMillis(20L, 320L, true, awaitingDraw = true))
    }

    @Test fun outgoingToolbarFrameContractsWithoutClippingTheReturnSpring() {
        assertTrue(KeyTapFeedback.scale(1f, true) < 1f)
        assertEquals(.91f, KeyTapFeedback.scale(.91f, true), 0f)
        assertEquals(1.02f, KeyTapFeedback.scale(1.02f, false), 0f)
    }

    @Test fun oppositeEdgeHitsLightTheInsideOfThePaintedFace() {
        // 60201 Q extends to x=0, to the left of the key's 13..105 painted face.
        val q = KeyTapFeedback.lightCenter(59f, 92f, -59f, 0f)
        val p = KeyTapFeedback.lightCenter(1022f, 92f, 58f, 0f)
        assertTrue(q > 13f && q < 59f)
        assertTrue(p > 1022f && p < 1068f)
        assertEquals(59f - q, p - 1022f, .001f)
        // A resized key or the menu's larger touch wrapper can move a hit further outside.
        assertEquals(90f, KeyTapFeedback.lightCenter(90f, 40f, 0f, 0f), .001f)
        assertTrue(KeyTapFeedback.lightCenter(90f, 40f, 80f, 0f) < 110f)
    }

    @Test fun stationaryInteriorAndDraggingRetainTheirTrueOffsets() {
        assertEquals(48f, KeyTapFeedback.lightCenter(59f, 92f, -11f, 0f), .001f)
        assertEquals(150f, KeyTapFeedback.lightCenter(59f, 92f, 91f, 15f), .001f)
    }
}
