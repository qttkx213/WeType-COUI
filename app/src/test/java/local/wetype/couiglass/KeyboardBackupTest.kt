package local.wetype.couiglass

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class KeyboardBackupTest {
    private fun KeyboardBackup.bytes() = ByteArrayOutputStream().also(this::write).toByteArray()
    private fun decode(bytes: ByteArray) = KeyboardBackup.read(bytes.inputStream())

    @Test fun filePickerSupportsZipAndAnOriginalRawSnapshot() {
        val backup = KeyboardBackup(BoardAppearance(blur = 57), 1, 0)
        val raw = ZipInputStream(backup.bytes().inputStream()).use { zip ->
            assertEquals("appearance.wetype", zip.nextEntry.name)
            zip.readBytes().also { assertNull(zip.nextEntry) }
        }
        assertEquals(backup.board, decode(raw).board)
        assertEquals(backup.board, decode(backup.bytes()).board)
        raw[raw.lastIndex] = (raw.last() + 1).toByte()
        assertThrows(IllegalArgumentException::class.java) { decode(raw) }
    }

    @Test fun preservesBoardIncludingDisabledOptionsAndSharedIconReferences() {
        val icons = IconLibrary.add(emptyMap(), "fixture")!!
        val board = BoardAppearance(
            panel = BoardTint(false, -1293), blur = 38, keyBlur = 87, highLight = 0, theme = 2,
            globalRadius = BoardAppearance.CUSTOM, customRadius = 28, topCorner = 1, floatingCorner = 92,
            icons = icons.first,
        ).update("logo", KeyAppearance(icon = icons.second))
            .update("tool_keyboard", KeyAppearance(label = "⌨️", icon = icons.second, textAlpha = 77))
            .update("q", KeyAppearance(
                ink = BoardTint(false, -43), label = "月🌙", size = 89, letterCase = KeyboardSettings.LOWER,
                geometry = KeyGeometry(true, 95, 90, 110, 106, -3, 2),
            ))
            .update(Extra.WORDS, ExtraStyle(true, KeyAppearance(ink = BoardTint(rgb = -3))))
            .update(Extra.BUBBLE, ExtraStyle(false, KeyAppearance(opacity = 0, radius = 0)))
            .update(Extra.MENU, ExtraStyle(true, KeyAppearance(textSize = 150)))
        val thumbnail = byteArrayOf(9, 1, 0, -1)
        val saved = KeyboardBackup(board, 1, KeyboardSettings.UPPER, thumbnail)
        val restored = decode(saved.bytes())
        assertEquals(board, restored.board)
        assertEquals(KeyboardSettings.UPPER, restored.letterCase)
        assertEquals(1, restored.scene)
        assertArrayEquals(thumbnail, restored.photo)
        assertArrayEquals(saved.bytes(), restored.bytes())
    }

    @Test fun defaultBackupRemovesOverridesIncludingOldKeysAndKeepsUnaffectedPreferences() {
        val defaults = KeyboardBackup(BoardAppearance.DEFAULT, 2, KeyboardSettings.FOLLOW_SHIFT)
        val restored = decode(defaults.bytes())
        assertEquals(BoardAppearance.DEFAULT, restored.board)
        assertNull(restored.photo)
        val previous = mapOf(
            "appearance.q.label" to "旧", "appearance.images.1000" to "旧图",
            "appearance.retired" to 1, KeyboardSettings.LETTER_CASE to KeyboardSettings.UPPER,
            "hot_update" to true, "unrelated" to "保留",
        )
        assertEquals(mapOf(
            "appearance.q.label" to null, "appearance.images.1000" to null,
            "appearance.retired" to null, KeyboardSettings.LETTER_CASE to KeyboardSettings.FOLLOW_SHIFT,
        ), restored.changesSince(previous))
        val same = mapOf(KeyboardSettings.LETTER_CASE to KeyboardSettings.FOLLOW_SHIFT)
        assertTrue(restored.changesSince(same).isEmpty())
    }

    @Test fun corruptedTruncatedAndAppendedFilesCannotBecomeValidResets() {
        val bytes = KeyboardBackup(BoardAppearance(blur = 2), 0, 0, byteArrayOf(1, 2, 3)).bytes()
        val corrupted = bytes.clone().also { it[it.size - 6] = 8 }
        for (bad in listOf(corrupted, bytes.copyOf(bytes.size - 1), bytes + byteArrayOf(0), byteArrayOf())) {
            val error = runCatching { decode(bad) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException || error is IOException)
        }
    }

    @Test fun unrecognizedAndOutOfRangeFieldsAreRejectedInsteadOfPartiallyApplied() {
        val future = BoardAppearance().update("unknown_button", KeyAppearance(opacity = 0))
        for (board in listOf(future, BoardAppearance(blur = 999))) {
            val bytes = KeyboardBackup(board, 1, 0).bytes()
            assertThrows(KeyboardBackup.Unsupported::class.java) { decode(bytes) }
        }
    }

    @Test fun limitsExcludeInvalidScenesLetterModesAndOversizedPayloads() {
        val board = BoardAppearance.DEFAULT
        val huge = board.copy(icons = mapOf(1000 to "a".repeat(300_000)))
        for (backup in listOf(KeyboardBackup(board, -1, 1), KeyboardBackup(board, 0, 3),
            KeyboardBackup(huge, 0, 1), KeyboardBackup(board, 2, 2, ByteArray(8 * 1024 * 1024 + 1)))) {
            assertThrows(IllegalArgumentException::class.java) { backup.bytes() }
        }
    }
}
