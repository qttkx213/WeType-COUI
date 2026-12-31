package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class PanelPartsTest {
    private val key = KeyAppearance(ink = BoardTint(0xff713ab6.toInt()), textSize = 117, highlight = 34,
        textAlpha = 87, indicator = BoardTint(0xffa77d45.toInt()), radius = 60)

    @Test fun nativeRowAndSwipeActionsHaveEditableSlots() {
        val roles = mapOf(
            0x7f090144 to "clip_row", 0x7f090145 to "clip_row", 0x7f090146 to "clip_row",
            0x7f09019e to "phrase_row", 0x7f0902d1 to "clip_keyword", 0x7f090072 to PanelParts.CELLS,
            0x7f09012d to "clip_add", 0x7f090130 to "clip_split", 0x7f090134 to "clip_remove",
            0x7f090135 to "clip_confirm", 0x7f090185 to "phrase_remove", 0x7f090186 to "phrase_confirm",
            0x7f09018a to "phrase_edit", 0x7f09018c to "phrase_pin")
        for ((id, role) in roles) {
            assertEquals(role, PanelKeys.fixed(id))
            assertNotNull(BoardPages.slot(role))
            assertEquals(!PanelParts.shared(role), BoardPages.canReplace(role))
        }
        assertNull(PanelKeys.fixed(0x7f09013b))
    }

    @Test fun rowsFollowLegacyCandidateTextUntilEditedAndAfterReset() {
        val old = BoardAppearance(globalRadius = 3).update(Extra.WORDS, ExtraStyle(true, key))
        assertEquals(key.ink, old.gridKey.ink)
        assertEquals(key.textSize, old.gridKey.textSize)
        assertEquals(86, old.gridKey.radius)
        val changed = old.update(PanelParts.CELLS, KeyAppearance(textSize = 92, radius = 37))
        assertEquals(37, changed.gridKey.radius)
        assertEquals(92, changed.gridKey.textSize)
        assertEquals(key, changed.candidates)
        assertEquals(old.gridKey, changed.update(PanelParts.CELLS, KeyAppearance.DEFAULT).gridKey)
    }

    @Test fun dynamicIndicatorsKeepTheManualTintForLater() {
        val board = BoardAppearance().update(PanelParts.TRAY, key).update(PanelParts.CLIP, key)
        val preview = board.copy(tones = BoardTones.fromSeed(0xff9b628b.toInt(), true))
        for (id in listOf(PanelParts.TRAY, PanelParts.CLIP)) {
            assertNull(preview.drawingKey(id).selectionColor())
            assertEquals(key.indicator.rgb, preview.key(id).selectionColor())
            assertEquals(key.indicator.rgb, BoardAppearance.read(preview.values()).drawingKey(id).selectionColor())
        }
    }

    @Test fun copyingCannotReplaceNativeRowsOrMoveTracksAndUndoRestoresTheWholeStyle() {
        val original = BoardAppearance().update("clip_add", key.copy(icon = 14, label = "例",
            geometry = KeyGeometry(enabled = true, x = 13)))
        for (id in BoardAppearance.ids.filter(PanelParts::fixedContent)) {
            val result = KeyCopySession().tap(original, "clip_add", id, true, "clip", "words")
            assertEquals(key, result.board.key(id))
            assertEquals(original, result.session.undo(result.board)!!.board)
            assertEquals(original, result.session.tap(result.board, "clip_add", id, true, "clip", "words").board)
        }
    }

    @Test fun allSegmentRolesAndSharedRowsRoundTripTogetherWithMenuAndAction() {
        var board = BoardAppearance().update(Extra.MENU, ExtraStyle(true, key))
            .update("clip_confirm", key.copy(label = "确认", icon = 3))
        for (id in BoardAppearance.ids.filter { PanelParts.indicator(it) || PanelParts.shared(it) }) {
            board = board.update(id, key)
        }
        val bytes = ByteArrayOutputStream()
        KeyboardBackup(board, 0, 0).write(bytes)
        val copy = KeyboardBackup.read(bytes.toByteArray().inputStream()).board
        assertEquals(board, copy)
        for (id in listOf(PanelParts.CLIP, PanelParts.STROKES, PanelParts.WORDS, PanelParts.SYMBOLS, PanelParts.EMOJI,
            PanelParts.TRAY, "candidate_pinyin")) assertEquals(key.indicator.rgb, copy.key(id).selectionColor())
        assertEquals(key.indicator.rgb, copy.longPress.selectionColor())
        assertNull(KeyAppearance(indicator = key.indicator.copy(enabled = false)).selectionColor())
    }
}
