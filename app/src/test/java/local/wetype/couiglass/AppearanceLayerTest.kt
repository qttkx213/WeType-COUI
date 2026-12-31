package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class AppearanceLayerTest {
    private val tones = BoardTones(-101, -102, -103, -104, -105, -106, -107, -108)
    private val original = BoardAppearance(panel = BoardTint(-23))
        .update("q", KeyAppearance(face = BoardTint(-400), label = "Q", textSize = 77))
        .update("a", KeyAppearance(ink = BoardTint(false, -123), label = "A",
            geometry = KeyGeometry(true, left = 65, y = 10)))

    @Test fun oldPanelColorStillSuppliesBothThemesAndCanBeOverriddenIndependently() {
        val board = BoardAppearance.read(mapOf("appearance.rgb" to -23))
        assertEquals(-23, board.panelColor(true, false))
        assertEquals(-23, board.panelColor(false, false))
        val updated = board.copy(lightPanelRgb = -4096, darkPanelRgb = -22222)
        assertEquals(-4096, updated.panelColor(false, false))
        assertEquals(-22222, updated.panelColor(true, false))
        val off = updated.copy(panel = board.panel.copy(enabled = false))
        assertEquals(BoardAppearance.DEFAULT.panelColor(true), off.panelColor(true))
        assertEquals(off, BoardAppearance.read(off.values()))
    }

    @Test fun popupBlurDisabledAndRestoredIndependentlyAcrossBackupAndSlot() {
        val styled = original.copy(dynamic = 1, dynamicStyle = 2, picture = BoardPicture("test", false),
            darkPanelRgb = -555, lightPanelRgb = -88)
            .update(Extra.MENU, ExtraStyle(false, KeyAppearance(popupBlur = 0)))
            .update(Extra.BUBBLE, ExtraStyle(true, KeyAppearance(popupBlur = 100)))
        val bytes = ByteArrayOutputStream().also { KeyboardBackup(styled, 1, 2).write(it) }
        val board = KeyboardBackup.read(bytes.toByteArray().inputStream()).board
        assertEquals(styled, board)
        assertNull(board.longPress)
        assertEquals(0, board.extra(Extra.MENU).key.popupBlur)
        assertEquals(100, board.bubble!!.popupBlur)
        assertEquals(50, board.copy(tones = tones).longPress!!.popupBlur)
        assertEquals(100, board.copy(tones = tones).bubble!!.popupBlur)
        val changes = mutableMapOf<String, Any?>()
        original.changesSince(styled) { name, value -> changes[name] = value }
        assertTrue(changes.isNotEmpty() && changes.values.all { it == null })
    }

    @Test fun colorRolesCoverEveryKeyAndPopupWithoutRewritingStoredManualColors() {
        val styled = original.copy(dynamic = 1, tones = tones)
        assertEquals(tones.panel, styled.panelColor(true, false))
        assertEquals(tones.letter, styled.drawingKey("q").face.rgb)
        assertEquals(tones.control, styled.drawingKey("keyboard").face.rgb)
        assertEquals(tones.accent, styled.drawingKey("enter").face.rgb)
        assertEquals(tones.onAccent, styled.drawingKey("enter").ink.rgb)
        assertEquals(tones.container, styled.drawingKey("space").face.rgb)
        assertEquals(tones.container, styled.candidates!!.face.rgb)
        assertEquals(tones.container, styled.longPress!!.face.rgb)
        assertEquals(tones.accent, styled.bubble!!.face.rgb)
        for (id in BoardAppearance.ids) {
            val key = styled.drawingKey(id)
            assertTrue(id, key.ink.enabled && key.face.enabled)
            assertSame(key, styled.drawingKey(id))
        }
        assertEquals(original.copy(dynamic = 1), BoardAppearance.read(styled.values()))
        assertEquals(original, BoardAppearance.read(styled.copy(dynamic = 0).values()))
        assertEquals(original.key("a").geometry, styled.drawingKey("a").geometry)
    }

    @Test fun customImagesKeepOriginalInkAndMalformedSettingsFallBack() {
        val image = KeyAppearance(icon = 1000, image = "image")
        assertEquals(image.ink, tones.key("delete", image).ink)
        assertEquals(BoardTint.DEFAULT, tones.key("logo", KeyAppearance(icon = 31)).ink)
        val board = BoardAppearance.read(mapOf(BoardAppearance.DYNAMIC to 2,
            "appearance.menu_style.blur" to -100, "appearance.word_style.blur" to 77))
        assertEquals(0, board.dynamic)
        assertEquals(0, board.extra(Extra.MENU).key.popupBlur)
        assertEquals(50, board.extra(Extra.WORDS).key.popupBlur)
    }

    @Test fun translucentBubblesUseSurfaceInkWithoutChangingOpacityOrBlur() {
        val bubble = KeyAppearance(opacity = 25, popupBlur = 73)
        val option = tones.extra(Extra.BUBBLE, bubble)
        assertEquals(tones.ink, option.ink.rgb)
        assertEquals(25, option.opacity)
        assertEquals(73, option.popupBlur)
        assertEquals(tones.onAccent, tones.extra(Extra.BUBBLE, bubble.copy(opacity = 100)).ink.rgb)
    }

    @Test fun firstTapAppliesAndNextTapCancelsOnlyThatKeyThenUndoSkipsIt() {
        val first = KeyCopySession().tap(original, "q", "a", true, "home", "home")
        assertEquals(original.key("q"), first.board.key("a"))
        val second = first.session.tap(first.board, "q", "b", false, "home", "english")
        val cancel = second.session.tap(second.board, "q", "b", false, "home", "english")
        assertTrue(cancel.restored)
        assertEquals(first.board, cancel.board)
        assertEquals(original, cancel.session.undo(cancel.board)!!.board)
        assertNull(KeyCopySession().undo(original))
    }

    @Test fun updatingSameKeyRestoresItsOriginalNotAnIntermediateCopy() {
        val first = KeyCopySession().tap(original, "q", "a", false, "home", "home")
        val second = first.session.copy(lastTap = null).tap(first.board, "q", "a", true, "home", "english")
        assertEquals("A", first.board.key("a").label)
        assertEquals("Q", second.board.key("a").label)
        assertEquals(1, second.session.changes.size)
        assertEquals(original, second.session.undo(second.board)!!.board)
    }
}
