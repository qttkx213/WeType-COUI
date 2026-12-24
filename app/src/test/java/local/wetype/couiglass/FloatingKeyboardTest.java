package local.wetype.couiglass;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FloatingKeyboardTest {
    @Test public void outerFacesMatchTheBottomGapAfterResizing() {
        // Panel widths and visible gaps from the light popup and the cropped reference.
        assertGaps(703, 20, 8, 10);
        assertGaps(865, 25, 10, 11);
        assertGaps(560, 20, 7, 6.5f);
    }

    private static void assertGaps(int width, int margin, int side, float bottom) {
        float scale = FloatingKeyInsets.scale(width, margin, side, bottom);
        float inset = (width - (width - 2f * side) * scale) / 2f;
        assertEquals(margin + bottom, inset, .001f);
    }

    @Test public void unavailableOrStaleFacesUseOnlyTheHostResizeStrip() {
        assertEquals(.94f, FloatingKeyInsets.scale(700, 21, 0, 0), .0001f);
        assertEquals(.94f, FloatingKeyInsets.scale(700, 21, -50, 9), .0001f);
        assertEquals(.94f, FloatingKeyInsets.scale(700, 21, 8, 240), .0001f);
        assertEquals(1f, FloatingKeyInsets.scale(0, 21, 8, 9), 0f);
        assertEquals(1f, FloatingKeyInsets.scale(60, 21, 8, 9), 0f);
    }

    @Test public void allCornersFollowTheHostOutlineEvenAwayFromTheScreenEdge() {
        assertEquals(41f, FloatingKeyboard.radius(41f, 60f, 240f), 0f);
        assertEquals(25f, FloatingKeyboard.radius(41f, 60f, 25f), 0f);
        assertEquals(60f, FloatingKeyboard.radius(-1f, 60f, 240f), 0f);
    }

    @Test public void raisedFaceClearsTheArcButNotTheStraightEdges() {
        assertEquals(30, FloatingKeyboard.edgeInset(42f, 12f, 0f, 200f));
        assertEquals(6, FloatingKeyboard.edgeInset(42f, 12f, 12f, 200f));
        assertEquals(0, FloatingKeyboard.edgeInset(42f, 12f, 30f, 200f));
        assertEquals(0, FloatingKeyboard.edgeInset(42f, 42f, 0f, 200f));
    }

    @Test public void nearlyFullWidthFacesNeverCrossTheOppositeEdge() {
        assertEquals(4, FloatingKeyboard.edgeInset(42f, 12f, 0f, 9f));
        assertEquals(0, FloatingKeyboard.edgeInset(42f, 12f, 0f, -1f));
    }
}
