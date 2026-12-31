package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureGlassTest {
    @Test fun photoKeysAndPopupMasksHaveIndependentBlurRadii() {
        val board = BoardAppearance(blur = 0, picture = BoardPicture("A"))
            .update(Extra.BUBBLE, ExtraStyle(true, KeyAppearance(popupBlur = 50)))
            .update(Extra.MENU, ExtraStyle(true, KeyAppearance(popupBlur = 100)))
        val restored = BoardAppearance.read(board.values())
        assertEquals(0f, PictureGlass.radius(restored.blur, 3f), 0f)
        assertEquals(21f, PictureGlass.radius(restored.keyBlur, 3f), 0f)
        assertEquals(21f, popupBlurRadius(restored.bubble, 3f), 0f)
        assertEquals(42f, popupBlurRadius(restored.longPress, 3f), 0f)
        assertEquals(7f, PictureGlass.radius(50, 1f), 0f)
        assertEquals(0f, PictureGlass.radius(-1, 1f), 0f)
        assertEquals(14f, PictureGlass.radius(110, 1f), 0f)
    }

    @Test fun sharpPhotoDoesNotDisableFrostOrOverridePopupBlur() {
        for (density in listOf(1f, 2.625f, 3f, 4f)) {
            for (background in listOf(0, 1, 50, 100)) for (percent in 0..100) {
                val panel = PictureGlass.radius(background, density)
                val key = PictureGlass.radius(percent, density)
                val sample = PictureLayer.sample(999, 817, panel, key)
                assertEquals(key == 0f && panel == 0f, sample == null)
                if (sample != null) {
                    assertEquals(if (percent == 0) panel else key, sample.radius, 0f)
                    assertEquals(if (percent == 0) 0f else panel, sample.under, 0f)
                }
            }
            assertEquals(0f, PictureGlass.radius(0, density), 0f)
            assertEquals(0f, popupBlurRadius(KeyAppearance(popupBlur = 0), density), 0f)
        }
    }

    @Test fun globalFrostSavesIndependentlyAndRestoresItsOwnDefault() {
        val old = BoardAppearance.read(mapOf("appearance.blur" to 0))
        assertEquals(50, old.keyBlur)
        val edited = old.copy(keyBlur = 0)
        assertEquals(mapOf(BoardAppearance.KEY_BLUR to 0), buildMap<String, Any?> {
            edited.changesSince(old) { k, v -> put(k, v) }
        })
        assertEquals(edited, BoardAppearance.read(edited.values()))
        assertEquals(100, BoardAppearance.read(mapOf(BoardAppearance.KEY_BLUR to 167)).keyBlur)
        assertEquals(0, BoardAppearance.read(mapOf(BoardAppearance.KEY_BLUR to -54)).keyBlur)
        assertEquals(mapOf(BoardAppearance.KEY_BLUR to null), buildMap<String, Any?> {
            old.changesSince(edited) { k, v -> put(k, v) }
        })
    }

    @Test fun smallRadiiKeepFullResolutionAndLargerRadiiUseSmallerSurfaces() {
        assertEquals(1, PictureGlass.sampleDivisor(4.99f))
        assertEquals(2, PictureGlass.sampleDivisor(5f))
        assertEquals(2, PictureGlass.sampleDivisor(11.99f))
        assertEquals(4, PictureGlass.sampleDivisor(12f))
        assertEquals(4, PictureGlass.sampleDivisor(42f))
    }

    @Test fun panelAndKeySamplingStayAlignedOnOddSizedFloatingAndStandardBoards() {
        for ((width, height) in listOf(1080 to 920, 998 to 814, 999 to 817, 1 to 3)) {
            for (percent in 1..100) {
                val radius = PictureGlass.radius(percent, 3f)
                val sample = PictureLayer.Sample(width, height, radius)
                assertTrue(sample.w in 1..width && sample.h in 1..height)
                assertEquals(width.toFloat(), sample.w / sample.sx, .001f)
                assertEquals(height.toFloat(), sample.h / sample.sy, .001f)
                assertEquals(radius, sample.radiusX / sample.sx, .001f)
                assertEquals(radius, sample.radiusY / sample.sy, .001f)
            }
        }
    }

    @Test fun panelFiltersFollowTheSliderAndLayoutButIgnoreTheCurrentTint() {
        val photo = BoardPicture("A")
        val original = BoardAppearance(picture = photo, blur = 50)
        fun sample(board: BoardAppearance) = PictureLayer.Sample(1080, 920, PictureGlass.radius(board.blur, 3f))
        val standard = sample(original)
        assertEquals(270, standard.w)
        assertEquals(230, standard.h)
        assertEquals(standard, sample(original.copy(panel = BoardTint(-1), theme = 2)))
        assertNotEquals(standard, sample(original.copy(blur = 51)))
        assertNotEquals(standard, PictureLayer.Sample(998, 814, standard.radius))
        assertEquals(0f, sample(original.copy(blur = 0)).radius, 0f)
        assertEquals(photo, original.copy(blur = 100).picture)
    }

    @Test fun sampleKeepsTheMovedKeyCenterFixedDuringPressAndSliderChanges() {
        val geometry = KeyGeometry(enabled = true, left = 80, right = 120, x = 10)
        val width = geometry.width(100f, 80)
        val shift = geometry.shiftX(100f, 80)
        for (zoom in listOf(.884f, 1f, 1.12f)) {
            val edge = PictureGlass.edge(13, 100f, width, zoom, shift)
            assertEquals(81f, edge + width * zoom / 2, .0001f)
        }
        // A tool off the left end is sampled at its actual, scrolled position.
        assertEquals(157f, PictureGlass.edge(-43, 79f, 79f, 1f, 200f), .0001f)
    }

    @Test fun sampleWashKeepsThePhotoPanelTintInBothThemes() {
        val color = 0xff123456.toInt()
        assertEquals(0x4e123456, PictureLayer.wash(color, false))
        assertEquals(0x74123456, PictureLayer.wash(color, true))
        assertEquals(0x00123456, PictureLayer.wash(0x00123456, true))
    }
}
