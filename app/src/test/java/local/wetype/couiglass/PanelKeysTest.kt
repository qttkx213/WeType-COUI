package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelKeysTest {
    @Test fun identicalBitsUseTheOwningAdapter() {
        assertEquals("tool_settings", PanelKeys.settingAction(1))
        assertEquals("tool_voice", PanelKeys.editor(1))
        assertEquals("choose_t9", PanelKeys.chooser(1))
        assertEquals("air_send", PanelKeys.settingAction(16))
        assertEquals("tool_hand", PanelKeys.editor(16))
        assertEquals("choose_wubi", PanelKeys.chooser(16))
        assertEquals("choose_double", PanelKeys.chooser(32))
        assertNull(PanelKeys.settingAction(4))
        assertNull(PanelKeys.editor(0))
        assertNull(PanelKeys.chooser(128))
    }

    @Test fun toolbarCardsFollowTheirFunctionsAfterReordering() {
        assertEquals(PanelKeys.fixed(0x7f090484), PanelKeys.editor(1024))
        assertEquals("tool_mini", PanelKeys.editor(1024))
        assertEquals("tool_record", PanelKeys.editor(Int.MIN_VALUE))
        assertEquals("tool_recent", PanelKeys.editor(1073741824))
        assertEquals("tool_mic", PanelKeys.editor(1073741825))
        assertEquals("dock", ToolbarAppearance.function(256))
        assertEquals("keyboard", ToolbarAppearance.function(32768))
        assertEquals("tool_keyboard", PanelKeys.editor(32768))
    }

    @Test fun onlyHeaderButtonsShareTheClipboardSettingsWhenResourceIdsMove() {
        val bindings = HostResources.bind { _, name ->
            when (name) {
                "custom_btn" -> 0x7f090701
                "custom2_btn" -> 0x7f090702
                "back_btn" -> 0x7f090703
                "setting_back_fl" -> 0x7f090704
                "clipboard_more_btn" -> 0x7f090705
                else -> 0
            }
        }
        fun key(id: Int) = PanelKeys.fixed(bindings.reference(id))
        assertEquals("clip_more", key(0x7f090701))
        assertEquals("clip_delete", key(0x7f090702))
        assertEquals("panel_back", key(0x7f090703))
        assertEquals("panel_back", key(0x7f090704))
        assertNull(key(0x7f090705))
    }

    @Test fun everyMappedViewHasAnEditablePreviewAndCanBeSaved() {
        val ids = (0x7f090000..0x7f0906ff).mapNotNull(PanelKeys::fixed) +
            (0..31).mapNotNull { PanelKeys.editor(1 shl it) } +
            (0..6).mapNotNull { PanelKeys.chooser(1 shl it) } +
            listOf("tool_mic", "dock", "tray_next", "tray_symbols")
        for (id in ids.toSet()) {
            assertNotNull(id, BoardPages.slot(id))
            assertTrue(id, id in BoardAppearance.ids)
        }
    }
}
