package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolMenuTest {
    @Test fun indicatorTintsOnlyTheVisibleInkAndDoesNotMultiplyOpacityTwice() {
        val color = 0xff204d75.toInt()
        assertEquals(null, highlightInk(0x00ff00ff, color))
        assertEquals(null, highlightInk(0x81204d75.toInt(), color))
        assertEquals(null, highlightInk(-1, null))
        for (alpha in 1..255) {
            assertEquals(color, highlightInk((alpha shl 24) or 0xffffff, color))
        }
    }

    @Test fun dynamicMenuKeepsOneBaseColorForTheWholeSlide() {
        for (dark in listOf(true, false)) {
            val tones = BoardTones.fromSeed(0xff426ccf.toInt(), dark)
            val key = tones.extra(Extra.MENU, KeyAppearance(textAlpha = 42))
            val base = popupInk(dark, key)
            assertEquals(107, base ushr 24)
            assertEquals(tones.onContainer and 0xffffff, base and 0xffffff)
            assertEquals(tones.menuSelectionInk, highlightInk(base, tones.menuSelectionInk))
        }
    }

    @Test fun unsetRadiusTracksTheMenuButZeroIsSquare() {
        for (option in listOf(null, KeyAppearance.DEFAULT)) {
            assertEquals(38f, popupRadius(38f, 280f, 125f, option), 0f)
        }
        for (radius in 0..100) {
            val key = KeyAppearance(radius = radius)
            assertEquals(.625f * radius, popupRadius(38f, 280f, 125f, key), .0001f)
            assertEquals(.54f * radius, popupRadius(54f, 108f, 125f, key), .0001f)
        }
    }

    @Test fun textSizeDoesNotTrackThePlateScaleAndFitsLongLabels() {
        for (plate in 70..110) {
            val key = KeyAppearance(size = plate, textSize = 90)
            assertEquals(.9f, popupInkScale(key, 108f, 129f, 48f, 62f) * plate / 100f, .0001f)
        }
        val larger = KeyAppearance(size = 70, textSize = 150)
        assertEquals(1f, popupInkScale(larger, 108f, 129f, 107f, 62f), .0001f)
        assertEquals(1f, popupInkScale(larger, 108f, 129f, 48f, 128f), .0001f)
        assertEquals(150f / 70f, popupInkScale(larger, 108f, 129f, 0f, 0f), .0001f)
    }

    @Test fun changingPopupTextDoesNotChangeThePlateOrDefaultTheme() {
        val ink = KeyAppearance(ink = BoardTint(rgb = 0xff509833.toInt()), textAlpha = 50)
        for (dark in listOf(true, false)) {
            assertEquals(popupInk(dark), popupInk(dark, KeyAppearance.DEFAULT))
            assertEquals(0x80509833.toInt(), popupInk(dark, ink))
            assertEquals(KeyAppearance.DEFAULT.faceColor(dark), ink.faceColor(dark))
            assertEquals(0, popupInk(dark, ink.copy(textAlpha = 0)) ushr 24)
        }
    }

    @Test fun shortFadeUsesPopupTypeAndLeavesTheLongMenuAtFullDuration() {
        assertEquals(301L, symbolDurationMillis(301_800_000L, bubble = false))
        assertEquals(86L, symbolDurationMillis(301_800_000L, bubble = true))
        assertEquals(1L, symbolDurationMillis(0L, bubble = true))
    }

    @Test fun hideAndShowDuringOneUpperSlideNeverDisposeTheBubble() {
        val exit = PopupExit()
        assertTrue(exit.begin(null))
        assertTrue(exit.fading)
        assertTrue(exit.reopen()) // Reversed before the first exit completed.
        assertFalse(exit.fading)
        assertTrue(exit.begin(null))
        exit.finish() // Held below the threshold longer than the exit animation.
        assertFalse(exit.closing)
        assertTrue(exit.reopen())
        var removed = false
        assertTrue(exit.begin { removed = true })
        assertFalse(exit.reopen()) // Host resets visibility in the recycling callback.
        exit.finish()
        assertTrue(removed)
    }

    @Test fun releaseDuringTemporaryExitDisposesExactlyOnceAndDoesNotRestartTheFade() {
        val exit = PopupExit()
        var disposed = 0
        assertTrue(exit.begin(null))
        assertFalse(exit.begin { disposed++ })
        assertTrue(exit.closing)
        assertFalse(exit.begin { error("duplicate close") })
        assertFalse(exit.reopen())
        assertEquals(0, disposed)
        exit.finish()
        exit.finish()
        assertEquals(1, disposed)
    }

    @Test fun popupBlurPreservesTheOldMidpointAndTracksDisplayDensity() {
        assertEquals(21f, popupBlurRadius(null, 3f), 0f)
        assertEquals(21f, popupBlurRadius(KeyAppearance.DEFAULT, 3f), 0f)
        assertEquals(0f, popupBlurRadius(KeyAppearance(popupBlur = 0), 3f), 0f)
        assertEquals(10.5f, popupBlurRadius(KeyAppearance(popupBlur = 25), 3f), 0f)
        assertEquals(35f, popupBlurRadius(KeyAppearance(popupBlur = 100), 2.5f), 0f)
    }

    @Test fun bubbleAndMenuBlurAreIndependentIncludingWhenDisabledOrReset() {
        val bubble = ExtraStyle(true, KeyAppearance(popupBlur = 0))
        val menu = ExtraStyle(false, KeyAppearance(popupBlur = 97))
        val board = BoardAppearance().update(Extra.BUBBLE, bubble).update(Extra.MENU, menu)
        val restored = BoardAppearance.read(board.values())
        assertEquals(board, restored)
        assertEquals(0, restored.extra(Extra.BUBBLE).key.popupBlur)
        assertEquals(97, restored.extra(Extra.MENU).key.popupBlur)
        val changes = mutableMapOf<String, Any?>()
        restored.update(Extra.MENU, ExtraStyle.DEFAULT).changesSince(restored) { name, value -> changes[name] = value }
        assertEquals(mapOf("appearance.menu_style.blur" to null), changes)
        assertEquals(50, BoardAppearance.read(mapOf("appearance.q.blur" to 100)).key("q").popupBlur)
    }

    @Test fun previewLeavesRoomForWideLettersOnDockedAndFloatingKeys() {
        for (width in listOf(90, 81)) {
            val inset = previewInset(162f, width, 1.2f)
            assertEquals(width * 1.2f, (162f - 2 * inset) * LETTER_CONTENT_SCALE, .001f)
        }
        assertEquals(0f, previewInset(80f, 90, 1.2f), 0f)
        assertEquals(.9f, LETTER_CONTENT_SCALE, .001f)
    }

    @Test fun bubbleZoomStaysSmallAndUsesTheSameProgressInBothDirections() {
        assertEquals(.92f, bubblePreviewScale(0f), .0001f)
        assertEquals(.96f, bubblePreviewScale(.5f), .0001f)
        assertEquals(1f, bubblePreviewScale(1f), .0001f)
        assertEquals(1f, bubblePreviewScale(1.02f), .0001f)
    }

    @Test fun unscaledRowsFollowTheMappedKeyAndDeleteKeepsItsRightEdge() {
        // A 700 px body scaled to 90% about its center has a 35 px inset at both ends.
        for (x in listOf(0, 300, 600)) {
            val left = 35 + x * 9 / 10
            val right = left + 90
            assertEquals(left + 45, symbolAnchorLeft(left, right, 100, delete = false) + 50)
            assertEquals(right, symbolAnchorLeft(left, right, 240, delete = true) + 240)
        }
    }

    @Test fun hitsStayInTheSameSlotAfterMovingAndFittingTheWindow() {
        for (windowX in listOf(0f, 387f)) {
            // A 300 px track starting at local x=10 fits into 240 px at the viewport edge.
            for (x in listOf(40f, 120f, 200f)) {
                assertEquals(10f + x / .8f, symbolHitX(windowX + x, windowX, 240f, 10f, 300f), .001f)
            }
        }
    }
}
