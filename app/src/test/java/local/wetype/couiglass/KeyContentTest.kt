package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class KeyContentTest {
    @Test fun labelLimitCountsCodePointsInsteadOfUtf16Units() {
        val eight = "😀".repeat(8)
        assertEquals(16, eight.length)
        assertEquals(eight, KeyContent.cleanLabel(eight))
        assertNull(KeyContent.cleanLabel(eight + "a"))
        assertEquals("你好 世界", KeyContent.cleanLabel(" 你好 世界 "))
        assertEquals("a👩‍💻b", KeyContent.cleanLabel("a👩‍💻b"))
        assertNull(KeyContent.cleanLabel("123456789"))
    }

    @Test fun malformedOrInvisibleLabelsFallBackToOriginalContent() {
        for (label in listOf(null, "", " ", "\u00a0", "\u200b", "a\nb", "b\rc", "\t", "x\u2028",
            "a\u2029", "x\u202e", "x\u2068", "a\ud83d", "\ude00z", "\u0000q", "\u007f")) {
            assertNull(KeyContent.cleanLabel(label))
        }
    }

    @Test fun iconMenuUsesDistinctNamesAndStableRestoreItem() {
        assertTrue(KeyContent.MAX_ICON >= 20)
        val menu = (0..KeyContent.MAX_ICON).map(KeyContent::name)
        assertTrue(menu.all(String::isNotBlank))
        assertEquals(menu.size, menu.distinct().size)
        assertEquals("原图标", KeyContent.name(0))
        assertEquals("原图标", KeyContent.name(-1))
        assertEquals("原图标", KeyContent.name(KeyContent.MAX_ICON + 1))
        assertEquals("删除", KeyContent.name(3))
        assertEquals("爱心", KeyContent.name(22))
    }

    @Test fun mixedToolsAndSimpleKeysHaveDifferentContentSlots() {
        assertTrue(KeyContent.mixed("choose_full"))
        assertTrue(KeyContent.mixed("air_send"))
        assertTrue(KeyContent.mixed("tool_keyboard"))
        for (id in listOf("q", "delete", "logo", "unknown")) assertFalse(id, KeyContent.mixed(id))
    }
}
