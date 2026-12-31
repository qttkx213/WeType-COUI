package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class KeyDrawingTest {
    @Test fun onlyVisiblePaintChangesNeedTheHostTextPaint() {
        val dormant = KeyAppearance(ink = BoardTint(false, 0xff123456.toInt()), opacity = 35,
            label = "换", icon = 2, geometry = KeyGeometry(enabled = true, y = 5))
        assertTrue(dormant.changesInk)
        assertFalse(KeyDrawing.changesPaint(dormant))
        assertFalse(KeyDrawing.changesPaint(dormant.copy(ink = BoardTint(true))))
        assertTrue(KeyDrawing.changesPaint(dormant.copy(ink = dormant.ink.copy(enabled = true))))
        assertTrue(KeyDrawing.changesPaint(dormant.copy(textSize = 115)))
        assertTrue(KeyDrawing.changesPaint(dormant.copy(textAlpha = 0)))
    }

    @Test fun ordinaryKeysAndGridWordsDoNotRequireNestedPanelLookups() {
        val manual = BoardAppearance().update("g", KeyAppearance(label = "G"))
            .update(PanelParts.CELLS, KeyAppearance(textAlpha = 35))
            .update(PanelParts.CLIP, KeyAppearance(radius = 42))
            .update("clip_row", KeyAppearance(ink = BoardTint(false, -1)))
        assertTrue(manual.changesInk)
        assertEquals(0, manual.panelInk)
        val row = manual.update("clip_keyword", KeyAppearance(textSize = 90))
        assertEquals(PanelParts.ROWS, row.panelInk)
        val tab = manual.update(PanelParts.EMOJI, KeyAppearance(ink = BoardTint(-1)))
        assertEquals(PanelParts.TRACKS, tab.panelInk)
        assertEquals(PanelParts.ROWS or PanelParts.TRACKS,
            manual.update(PanelParts.STROKES, KeyAppearance(textAlpha = 25)).panelInk)
        assertEquals(0, tab.update(PanelParts.EMOJI, KeyAppearance.DEFAULT).panelInk)
        assertEquals(0, manual.panelInk)
    }

    @Test fun dynamicInkAndReplacementCardContentCanCoexistWithoutLeakingAcrossSnapshots() {
        val manual = BoardAppearance().update("clip_add", KeyAppearance(label = "新增"))
        assertEquals(PanelParts.CARDS, manual.panelInk)
        val auto = manual.copy(tones = BoardTones.fromSeed(0xff308b71.toInt(), true))
        assertEquals(PanelParts.ROWS or PanelParts.TRACKS or PanelParts.CARDS, auto.panelInk)
        val noLabel = auto.update("clip_add", KeyAppearance(textAlpha = 65))
        assertEquals(PanelParts.ROWS or PanelParts.TRACKS, noLabel.panelInk)
        assertEquals(0, noLabel.copy(tones = null).panelInk)
    }
}
