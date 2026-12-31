package local.wetype.couiglass

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class BoardPictureTest {
    @Test fun backgroundCanBeDisabledRestoredAndRemovedWithoutChangingIconsOrOtherColors() {
        val picture = BoardPicture("A".repeat(BoardPicture.MAX_ENCODED))
        val original = BoardAppearance(panel = BoardTint(-17), icons = mapOf(1000 to "icon"))
        val active = original.copy(picture = picture)
        val saved = active.values().toMutableMap()
        assertEquals(active, BoardAppearance.read(saved))
        assertEquals(4, saved.count { (name, item) -> name.startsWith(BoardPicture.PREFIX) && item is String })
        assertTrue(saved.values.filterIsInstance<String>().all { it.length <= 24 * 1024 })

        val off = active.copy(picture = picture.copy(enabled = false))
        val changes = mutableMapOf<String, Any?>()
        off.changesSince(active) { name, value -> changes[name] = value }
        assertEquals(mapOf(BoardPicture.PREFIX + "enabled" to 0), changes)
        saved.putAll(off.values())
        assertEquals(off, BoardAppearance.read(saved))

        val replaced = off.copy(picture = BoardPicture("new-image"))
        fun update(before: BoardAppearance, after: BoardAppearance) {
            after.changesSince(before) { name, value ->
                if (value == null) saved.remove(name) else saved[name] = value
            }
            assertEquals(after.values(), saved)
            assertEquals(after, BoardAppearance.read(saved))
        }
        update(off, replaced)
        update(replaced, original)
        assertTrue(saved.keys.none { it.startsWith(BoardPicture.PREFIX) })
    }

    @Test fun incompleteOrOversizedChunksNeverBecomeUsablePictures() {
        val picture = BoardPicture("B".repeat(30_000))
        val values = BoardAppearance(picture = picture).values()
        val prefix = BoardPicture.PREFIX
        assertNull(BoardPicture.read(emptyMap<String, Any>()))
        assertNull(BoardPicture.read(values - "${prefix}1"))
        assertNull(BoardPicture.read(values + ("${prefix}count" to Int.MAX_VALUE)))
        assertNull(BoardPicture.read(values + ("${prefix}0" to "tiny")))
        assertNull(BoardPicture.read(values + ("${prefix}1" to "X".repeat(24 * 1024 + 1))))
        assertThrows(IllegalArgumentException::class.java) { BoardPicture("T".repeat(BoardPicture.MAX_ENCODED + 1)) }
        assertFalse(picture.toString().contains("BBBB"))
    }

    @Test fun zipSnapshotKeepsTheBoardPictureSeparateFromTheEditorPhoto() {
        // Maximum thumbnails still leave headroom for other preferences in Binder.
        val icons = (1000..1007).associateWith { "a".repeat(IconLibrary.MAX_ENCODED) }
        val board = BoardAppearance(icons = icons, picture = BoardPicture("B".repeat(BoardPicture.MAX_ENCODED), false))
        val photo = byteArrayOf(1, 2, 3)
        val original = KeyboardBackup(board, 1, 0, photo)
        val bytes = ByteArrayOutputStream().also(original::write).toByteArray()
        val restored = KeyboardBackup.read(bytes.inputStream())
        assertEquals(board, restored.board)
        assertArrayEquals(photo, restored.photo)
    }

    @Test fun centerCropCoversBothStandardAndFloatingSurfacesWithoutStretching() {
        for ((width, height) in listOf(1080 to 920, 998 to 814, 2100 to 800)) {
            for ((w, h) in listOf(360 to 960, 1080 to 920, 1280 to 600)) {
                val scale = PictureLayer.coverScale(w, h, width, height)
                assertTrue(w * scale >= width - .01f && h * scale >= height - .01f)
                assertTrue(kotlin.math.abs(w * scale - width) < .01f || kotlin.math.abs(h * scale - height) < .01f)
            }
        }
    }
}
