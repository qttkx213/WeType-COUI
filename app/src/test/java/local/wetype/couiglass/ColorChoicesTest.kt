package local.wetype.couiglass

import com.materialkolor.utils.ColorUtils
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class ColorChoicesTest {
    @get:Rule val folder = TemporaryFolder()
    private val sea = 0xff047e8c.toInt()
    private val sand = 0xfffcae42.toInt()
    private val seeds = ColorChoices.presets.map { it.second } + listOf(-1, 0xff000000.toInt(), sea, sand)

    private fun contrast(a: Int, b: Int): Double {
        val x = ColorUtils.calculateLuminance(a) + .05
        val y = ColorUtils.calculateLuminance(b) + .05
        return maxOf(x, y) / minOf(x, y)
    }

    @Test fun earlierBackupsStillUseTheSystemFamily() {
        val old = mapOf(BoardAppearance.DYNAMIC to 1, BoardAppearance.DYNAMIC_STYLE to 2)
        val board = BoardAppearance.read(old)
        assertEquals(old, board.values())
        assertNull(board.colors.seed)
        assertEquals(ColorChoices.SYSTEM, board.colors.source)
    }

    @Test fun picturesAndManualSwatchesKeepIndependentSelectionsInZip() {
        val colors = ColorChoices.DEFAULT.add(sea)!!.fromImage(listOf(sea, sand, sea)).copy(imageIndex = 1)
        val board = BoardAppearance(dynamic = 1, dynamicStyle = 1, colors = colors)
        val bytes = ByteArrayOutputStream().also { KeyboardBackup(board, 1, 0).write(it) }
        val restored = KeyboardBackup.read(bytes.toByteArray().inputStream()).board
        assertNull(restored.picture)
        assertEquals(board, restored)
        assertEquals(listOf(sea, sand), restored.colors.image)
        assertEquals(sand, restored.colors.seed)
        assertNull(restored.colors.copy(source = ColorChoices.SYSTEM).seed)
        assertEquals(sea, restored.colors.copy(source = ColorChoices.PALETTE).seed)
        assertTrue(restored.values().values.all { it is Int })
    }

    @Test fun switchingSlotsReplacesEveryColorAndRestoresTheLegacySystemFamily() {
        val slots = AppearanceSlots(folder.root)
        val old = KeyboardBackup(BoardAppearance(dynamic = 1, dynamicStyle = 2), 1, 0)
        val colors = ColorChoices.DEFAULT.add(sea)!!.fromImage(listOf(sea, sand)).copy(imageIndex = 1)
        val current = KeyboardBackup(BoardAppearance(dynamic = 1, colors = colors), 1, 0)
        slots.saveEmpty(1, old, "旧外观.zip")
        slots.saveEmpty(2, current, "新外观.zip")
        val saved = slots.inspect(current)
        assertEquals(2, saved.single { it.matches }.number)
        val values = current.board.values().toMutableMap()
        values["other"] = true
        for (index in listOf(0, 1)) {
            val backup = slots.load(saved[index])
            for ((name, value) in backup.changesSince(values)) {
                if (value == null) values.remove(name) else values[name] = value
            }
            assertEquals(if (index == 0) old.board else current.board, BoardAppearance.read(values))
            assertEquals(backup.board.values(), values.filterKeys { it.startsWith(BoardAppearance.PREFIX) })
            assertEquals(true, values["other"])
        }
    }

    @Test fun shorterSwatchListsRemoveExtraEntriesWithoutChangingTheKeyboardPicture() {
        val colors = ColorChoices.DEFAULT.add(sea)!!.add(sand)!!
            .fromImage(listOf(sea, sand)).copy(imageIndex = 1)
        val old = BoardAppearance(colors = colors, picture = BoardPicture("fixture", enabled = false))
        val next = old.copy(colors = colors.remove(sea).fromImage(listOf(sand)))
        val values = old.values().toMutableMap()
        next.changesSince(old) { name, value ->
            assertTrue(name.startsWith("appearance.colors."))
            if (value == null) values.remove(name) else values[name] = value
        }
        assertEquals(next.values(), values)
        assertEquals(next, BoardAppearance.read(values))
    }

    @Test fun addingAndRemovingColorsIsBoundedAndDeduplicatesAgainstPresets() {
        var colors = ColorChoices.DEFAULT
        assertEquals(10, ColorChoices.presets.size)
        for ((_, rgb) in ColorChoices.presets) {
            assertTrue(colors.add(rgb)!!.saved.isEmpty())
            assertEquals(rgb, colors.selectColor(rgb).seed)
        }
        repeat(ColorChoices.SAVED_COUNT) { colors = colors.add(0xff113300.toInt() + it)!! }
        assertNull(colors.add(sea))
        assertEquals(colors, colors.add(colors.saved.last()))
        val next = colors.remove(colors.saved.last())
        assertEquals(ColorChoices.presets.first().second, next.seed)
        assertEquals(sea, next.add(sea)!!.seed)
        val diff = mutableMapOf<String, Any?>()
        ColorChoices.changes(colors, ColorChoices.DEFAULT) { name, value -> diff[name] = value }
        assertEquals(BoardAppearance(colors = colors).values().keys, diff.keys)
        assertTrue(diff.values.all { it == null })
    }

    @Test fun imageSelectionIsLimitedAndInvalidFieldsCannotForceUnknownSeeds() {
        val choices = ColorChoices.DEFAULT.fromImage((1..12).toList())
        assertEquals(ColorChoices.IMAGE_COUNT, choices.image.size)
        assertEquals(choices.image.first(), choices.seed)
        val bad = mapOf("appearance.colors.source" to ColorChoices.IMAGE,
            "appearance.colors.index" to 999,
            "appearance.colors.swatch" to sea,
            "appearance.colors.saved.2" to sand)
        assertEquals(ColorChoices.DEFAULT, ColorChoices.read(bad))
        assertThrows(IllegalArgumentException::class.java) { choices.fromImage(emptyList()) }
    }

    @Test fun imageQuantizerIgnoresTransparentPixelsAndKeepsMonochromeImagesNeutral() {
        val fromSea = ImageSwatches.rankedColors(IntArray(100) { if (it < 40) sea else 0x00ff4422 })
        assertEquals(listOf(sea), fromSea)
        val grey = 0xff777777.toInt()
        assertEquals(listOf(grey), ImageSwatches.rankedColors(IntArray(40) { grey }))
        val combined = ImageSwatches.rankedColors(IntArray(400) { if (it < 210) sea else sand })
        assertTrue(combined.isNotEmpty())
        assertTrue(combined.all { it == sea || it == sand })
        assertThrows(IllegalArgumentException::class.java) { ImageSwatches.rankedColors(intArrayOf(0, 0)) }
    }

    @Test fun keyboardPhotoExtractionIsSharedOnlyForTheCurrentImageAndEditor() {
        val cached = KeyboardSwatches()
        val picture = BoardPicture("first")
        var calls = 0
        fun read(source: BoardPicture, color: Int) = cached.read(source) { calls++; listOf(color) }
        val original = read(picture, sea)
        assertSame(original, read(picture.copy(enabled = false), sea))
        assertSame(original, read(BoardPicture("first"), sea))
        assertEquals(1, calls)
        assertEquals(listOf(sand), read(BoardPicture("second"), sand))
        assertEquals(listOf(sea), read(picture, sea))
        assertEquals(3, calls)
        val reopened = KeyboardSwatches()
        assertThrows(IllegalArgumentException::class.java) {
            reopened.read(picture) { throw IllegalArgumentException() }
        }
        assertSame(original, reopened.read(picture) { original })
    }

    @Test fun compactingPartiallyTransparentSamplesPreservesPaletteAndOriginalPixels() {
        val samples = intArrayOf(sea, 0x7f7f7f7f, 0x80047e8c.toInt(), sand, 0)
        val before = samples.copyOf()
        assertEquals(ImageSwatches.rankedColors(intArrayOf(sea, sea, sand)), ImageSwatches.rankedColors(samples))
        assertArrayEquals(before, samples)
        assertThrows(IllegalArgumentException::class.java) { ImageSwatches.rankedColors(intArrayOf()) }
    }

    @Test fun bothThemesKeepTheSelectionAndItsForegroundLegibleEvenOnWeakOemColors() {
        for (seed in seeds) for (dark in listOf(false, true)) {
            val tones = BoardTones.fromSeed(seed, dark)
            assertTrue(contrast(tones.letter, tones.ink) >= 4.5)
            assertTrue(contrast(tones.control, tones.ink) >= 4.5)
            assertTrue(contrast(tones.container, tones.onContainer) >= 4.5)
            assertTrue(contrast(tones.accent, tones.onAccent) >= 4.5)
            for (palette in listOf(tones, tones.copy(accent = tones.container, onAccent = tones.ink))) {
                assertTrue(contrast(palette.menuSelection, palette.container) >= 3.0)
                assertTrue(contrast(palette.menuSelectionInk, palette.menuSelection) >= 4.5)
                assertEquals(255, palette.menuSelection ushr 24)
                assertEquals(255, palette.menuSelectionInk ushr 24)
            }
        }
    }

    @Test fun pictureDefaultsLetBlurThroughWhileKeepingTextReadableAndRespectingOverrides() {
        // Black and white cover both extremes, even when the panel tint is disabled.
        fun over(fill: Int, backdrop: Int): Int {
            val a = fill ushr 24
            fun channel(shift: Int) = (((fill ushr shift and 255) * a + backdrop * (255 - a) + 127) / 255) shl shift
            return 0xff000000.toInt() or channel(16) or channel(8) or channel(0)
        }
        for (seed in seeds) for (dark in listOf(false, true)) {
            val tones = BoardTones.fromSeed(seed, dark).copy(overPicture = true)
            val manual = KeyAppearance(opacity = 42, popupBlur = 71)
            val board = BoardAppearance(tones = tones)
            val keys = listOf("q", "space", "keyboard", "enter").map { id ->
                assertEquals(42, tones.key(id, manual).opacity)
                board.drawingKey(id)
            } + Extra.entries.map { part ->
                val applied = tones.extra(part, manual)
                assertEquals(42, applied.opacity)
                assertEquals(71, applied.popupBlur)
                board.drawingExtra(part)!!
            }
            for (key in keys) for (backdrop in listOf(0, 255)) {
                val color = over(key.faceColor(dark), backdrop)
                assertTrue(key.opacity!! < 90)
                assertTrue(contrast(color, key.ink.rgb!!) >= 4.5)
                if (key == board.longPress) assertTrue(contrast(color, tones.menuSelection) >= 3.0)
            }
            assertTrue(board.values().isEmpty())
        }
    }
}
