package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardRowsTest {
    @Test fun phraseRowBindsItsOwnMenuAndLeavesTheNestedTextScrollerAlone() {
        val symbols = listOf("custom_phrase_scroll_view", "custom_phrase_item_line1", "custom_phrase_content_tv",
            "custom_phrase_action_container", "custom_phrase_action_delete_confirm", "custom_phrase_more_btn")
        val ids = HostResources.bind { type, name ->
            val index = symbols.indexOf(name)
            if (type == "id" && index >= 0) 0x7f090900 + index else 0
        }
        val phrase = ClipboardRowKind.PHRASE
        val references = listOf(phrase.scrollId, phrase.cardId, phrase.textId, phrase.menuId, phrase.confirmId, phrase.moreId)
        references.forEachIndexed { index, id -> assertEquals(0x7f090900 + index, ids.resource(id)) }
        assertEquals(phrase, ClipboardRowKind.forScroll(ids.reference(0x7f090900)))
        assertTrue(ClipboardRowKind.isMenu(ids.reference(0x7f090903)))
        assertNull(ClipboardRowKind.forScroll(0x7f090191)) // custom_phrase_content_scrollview
        assertFalse(ClipboardRowKind.isMenu(phrase.cardId))
        assertEquals(ClipboardRowKind.CLIPBOARD, ClipboardRowKind.forScroll(0x7f09014a))
        assertTrue(ClipboardRowKind.isMenu(0x7f090133))
    }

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
