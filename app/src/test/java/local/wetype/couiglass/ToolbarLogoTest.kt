package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class ToolbarLogoTest {
    @Test fun onlyValidReplacementsOnTheMainMenuLoseTheirPlate() {
        assertFalse(KeyContent.standaloneLogo("logo", KeyAppearance.DEFAULT))
        assertFalse(KeyContent.standaloneLogo("logo", KeyAppearance(ink = BoardTint(-1), opacity = 0)))
        assertFalse(KeyContent.standaloneLogo("logo", KeyAppearance(icon = 1000)))
        for (icon in 1..KeyContent.MAX_ICON) {
            val key = KeyAppearance(icon = icon)
            assertTrue(KeyContent.standaloneLogo("logo", key))
            for (id in listOf("panel_back", "keyboard", "tool_keyboard", "bar_mic", "delete"))
                assertFalse(KeyContent.standaloneLogo(id, key))
        }
        val custom = KeyAppearance(icon = 1000, image = "thumbnail")
        assertTrue(KeyContent.standaloneLogo("logo", custom))
        assertFalse(KeyContent.standaloneLogo("shift", custom))
    }

    @Test fun wideWordmarkAndTallPhotosFitWithoutStretchingOrCropping() {
        val scale = KeyContent.fitScale(90f, 90f, 24f, 5.704f)
        assertEquals(90f, scale * 24f, .001f)
        assertEquals(21.39f, scale * 5.704f, .001f)
        assertEquals(.5f, KeyContent.fitScale(42f, 64f, 40f, 128f), .001f)
        assertEquals(.5f, KeyContent.fitScale(64f, 42f, 128f, 40f), .001f)
        assertEquals(0f, KeyContent.fitScale(90f, 90f, 0f, 100f), 0f)
    }

    @Test fun logoUsesItsInkSettingsAndNeverAppliesHiddenPlateColorOrAlpha() {
        val key = KeyAppearance(icon = BrandIcon.APPLE.id, face = BoardTint(-1), opacity = 0)
        assertEquals(0xff000000.toInt(), KeyContent.logoColor(key, false))
        assertEquals(0xffffffff.toInt(), KeyContent.logoColor(key, true))
        val tinted = key.copy(ink = BoardTint(0xff112233.toInt()), textAlpha = 50)
        assertEquals(0x80112233.toInt(), KeyContent.logoColor(tinted, false))
        assertEquals(0x40112233, KeyContent.logoColor(tinted, true, drawableAlpha = 128))
        assertEquals(0, KeyContent.logoColor(key.copy(textAlpha = 0), true) ushr 24)
    }

    @Test fun extendedBoundsUseSizeIconSizeAndOffsetExactlyOnce() {
        val key = KeyAppearance(icon = BrandIcon.XIAOMI.id)
        assertFalse(KeyContent.logoOverflows(key))
        assertTrue(KeyContent.logoOverflows(key.copy(size = 110)))
        assertTrue(KeyContent.logoOverflows(key.copy(textSize = 150)))
        assertFalse(KeyContent.logoOverflows(key.copy(icon = 0, textSize = 150)))
        assertFalse(KeyContent.logoOverflows(key.copy(geometry = KeyGeometry(x = 20))))
        val shifted = key.copy(size = 70, geometry = KeyGeometry(enabled = true, x = -10, y = 10))
        assertFalse(KeyContent.logoOverflows(shifted))
        assertTrue(KeyContent.logoOverflows(shifted.copy(geometry = shifted.geometry.copy(y = 20))))
        assertTrue(KeyContent.logoOverflows(key.copy(geometry = KeyGeometry(enabled = true, right = 120))))
    }
}
