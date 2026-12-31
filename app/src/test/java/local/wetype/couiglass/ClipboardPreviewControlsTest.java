package local.wetype.couiglass;

import org.junit.Test;

import static local.wetype.couiglass.ClipboardPreviewControls.beyondSlop;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ClipboardPreviewControlsTest {
    @Test public void scrollingTextAllowsTapJitterButReleasesInAnyDirection() {
        assertFalse(beyondSlop(3, -4, 5, true));
        assertTrue(beyondSlop(-6, 0, 5, true));
        assertTrue(beyondSlop(0, 6, 5, true));
        assertTrue(beyondSlop(4, -4, 5, true));
    }

    @Test public void draggableButtonsKeepTheirPerAxisThreshold() {
        assertFalse(beyondSlop(4, -4, 5, false));
        assertTrue(beyondSlop(-6, 0, 5, false));
    }
}
