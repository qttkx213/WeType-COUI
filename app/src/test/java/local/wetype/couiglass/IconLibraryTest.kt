package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class IconLibraryTest {
    @Test fun builtInLogosUseTheSameSettingAsTheKeyAndKeepOriginalNumbers() {
        assertEquals(listOf(0, 31, 32, 33), BrandIcon.entries.map { it.id })
        for (brand in BrandIcon.entries.drop(1)) {
            val key = KeyAppearance(icon = brand.id, radius = 44)
            val board = BoardAppearance().update("logo", key)
            assertEquals(brand.title, KeyContent.name(brand.id))
            assertEquals(key, BoardAppearance.read(board.values()).drawingKey("logo"))
            assertEquals(mapOf("appearance.logo.radius" to 44),
                board.update("logo", key.copy(icon = 0)).values())
        }
    }

    @Test fun copiedIconUsesOnePayloadAndNeverReplacesTextOnTheWrongPage() {
        val (images, icon) = IconLibrary.add(emptyMap(), "test-image")!!
        val start = BoardAppearance(icons = images).update("logo", KeyAppearance(icon = icon))
            .update("tool_keyboard", KeyAppearance(label = "键盘", icon = 5))
        val kept = start.copyKey("logo", "tool_keyboard")
        assertEquals(5, kept.key("tool_keyboard").icon)
        assertNull(kept.key("tool_keyboard").image)
        val copied = start.copyKey("logo", "tool_keyboard", true).copyKey("logo", "shift", true, "home", "home")
        assertEquals(1, copied.values().values.count { it == "test-image" })
        assertEquals("键盘", copied.key("tool_keyboard").forChild(true).label)
        assertNull(copied.key("tool_keyboard").forChild(true).image)
        assertEquals("test-image", copied.key("tool_keyboard").forChild(false).image)
        assertEquals("test-image", copied.key("shift").image)
        assertEquals(copied, BoardAppearance.read(copied.values()))
        assertEquals(0, copied.copyKey("logo", "q", true).key("q").icon)
        assertNull(copied.copyKey("logo", "q", true).key("q").image)
        val diff = mutableMapOf<String, Any?>()
        BoardAppearance.DEFAULT.changesSince(copied) { name, value -> diff[name] = value }
        assertEquals(copied.values().keys, diff.keys)
        assertTrue(diff.values.all { it == null })
    }

    @Test fun libraryLimitsSizeAndDeduplicatesBeforeCheckingCapacity() {
        var icons = emptyMap<Int, String>()
        repeat(32) { icons = IconLibrary.add(icons, "test-$it")!!.first }
        assertNull(IconLibrary.add(icons, "overflow"))
        assertSame(icons, IconLibrary.add(icons, "test-1")!!.first)
        assertNull(IconLibrary.add(emptyMap(), "a".repeat(IconLibrary.MAX_ENCODED + 1)))
        var photos = emptyMap<Int, String>()
        repeat(8) { photos = IconLibrary.add(photos, it.toString().repeat(IconLibrary.MAX_ENCODED))!!.first }
        assertNull(IconLibrary.add(photos, "too large"))
        assertEquals(photos, IconLibrary.read(BoardAppearance(icons = photos).values()))
    }

    @Test fun invalidOrDanglingIconsAreIgnoredDuringStartupAndRejectedDuringImport() {
        val invalid = mapOf("appearance.delete.icon" to 1002, "appearance.images.999" to "wrong")
        assertEquals(BoardAppearance.DEFAULT, BoardAppearance.read(invalid))
        assertThrows(IllegalArgumentException::class.java) { IconLibrary.validate(invalid) }
        assertThrows(IllegalArgumentException::class.java) {
            IconLibrary.validate(mapOf("appearance.logo.icon" to 1000))
        }
    }

    @Test fun documentSizeIsBoundedWithoutTrustingProviderMetadata() {
        val bytes = ByteArray(8193) { 21 }
        assertArrayEquals(bytes, limitedBytes(bytes.inputStream(), bytes.size))
        assertThrows(IllegalArgumentException::class.java) { limitedBytes(bytes.inputStream(), 8192) }
    }
}
