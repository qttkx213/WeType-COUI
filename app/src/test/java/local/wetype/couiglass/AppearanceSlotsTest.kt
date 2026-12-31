package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppearanceSlotsTest {
    @get:Rule val folder = TemporaryFolder()
    private val original = KeyboardBackup(BoardAppearance.DEFAULT, 2, 0)
    private val custom = KeyboardBackup(BoardAppearance(theme = 2).update("q", KeyAppearance(label = "月")),
        1, 2, byteArrayOf(4, 2))

    @Test fun fourSlotsPersistWithoutOverwritingAndCanBeClearedIndependently() {
        val slots = AppearanceSlots(folder.root)
        val empty = slots.inspect(original)
        assertEquals(listOf(1, 2, 3, 4), empty.map { it.number })
        assertTrue(empty.all { it.empty })
        slots.saveEmpty(1, original, "本机保存")
        slots.saveEmpty(4, custom, "path/浅色\n键盘.zip")
        assertThrows(IllegalStateException::class.java) { slots.saveEmpty(1, custom, "不应覆盖") }
        val reopened = AppearanceSlots(folder.root)
        val rows = reopened.inspect(custom)
        assertEquals("浅色键盘.zip", rows.last().source)
        assertTrue(rows.last().matches)
        assertFalse(rows.first().matches)
        assertEquals(original.board, reopened.load(rows.first()).board)
        assertEquals(custom.board, reopened.load(rows.last()).board)
        assertArrayEquals(custom.photo, reopened.load(rows.last()).photo)
        reopened.clear(rows.last())
        assertTrue(reopened.inspect(custom).last().empty)
        assertEquals(original.board, slots.load(rows.first()).board)
        slots.saveEmpty(4, original, "其他文件.zip")
        assertEquals("其他文件.zip", slots.inspect(custom).last().source)
    }

    @Test fun activeMarkerDependsOnExactCurrentSnapshotAndNeverUpdatesStoredState() {
        val slots = AppearanceSlots(folder.root)
        slots.saveEmpty(2, custom, "A.zip")
        for (changed in listOf(
            KeyboardBackup(custom.board.copy(blur = 20), 1, 2, custom.photo),
            KeyboardBackup(custom.board, 0, 2, custom.photo),
            KeyboardBackup(custom.board, 1, 0, custom.photo),
            KeyboardBackup(custom.board, 1, 2, byteArrayOf(1, 2)),
            KeyboardBackup(custom.board, 1, 2, null),
        )) assertTrue(slots.inspect(changed).none { it.matches })
        val active = slots.inspect(custom).single { it.matches }
        assertEquals(2, active.number)
        assertEquals(custom.board, slots.load(active).board)
    }

    @Test fun renamingIsIndependentOfTheSnapshotSourceTimestampAndActiveMarker() {
        val slots = AppearanceSlots(folder.root)
        slots.saveEmpty(3, custom, "旧配置.zip")
        val old = slots.inspect(custom)[2]
        assertEquals("槽位 3", old.title)
        val payload = folder.root.walkTopDown().single { it.isFile }
        val originalBytes = payload.readBytes()
        assertEquals("晚霞 🌙", slots.rename(3, "  晚霞 🌙  "))
        val reopened = AppearanceSlots(folder.root)
        val named = reopened.inspect(custom)[2]
        assertEquals(old.copy(name = "晚霞 🌙"), named)
        assertEquals("晚霞 🌙", named.title)
        assertTrue(named.matches)
        assertArrayEquals(originalBytes, payload.readBytes())
        assertEquals(custom.board, reopened.load(old).board)
        assertArrayEquals(custom.photo, reopened.load(named).photo)
        assertFalse(reopened.inspect(original)[2].matches)
        reopened.rename(3, "工作")
        assertEquals("工作", slots.inspect(custom)[2].name)
    }

    @Test fun emptySlotNamesSurviveClearAndReuseUntilExplicitlyReset() {
        val slots = AppearanceSlots(folder.root)
        for (number in AppearanceSlots.NUMBERS) slots.rename(number, "配置$number")
        val empty = AppearanceSlots(folder.root).inspect(custom)
        assertTrue(empty.all { it.empty && !it.matches && it.name == "配置${it.number}" })
        slots.saveEmpty(2, original, "本机保存")
        slots.clear(slots.inspect(original)[1])
        assertEquals(empty, slots.inspect(custom))
        slots.saveEmpty(2, custom, "B.zip")
        assertEquals("配置2", slots.inspect(custom)[1].title)
        slots.rename(2, "  ")
        val reset = AppearanceSlots(folder.root).inspect(custom)
        assertEquals("槽位 2", reset[1].title)
        assertEquals("B.zip", reset[1].source)
        assertTrue(reset[1].matches)
        assertEquals("配置1", reset[0].title)
    }

    @Test fun invalidNamesAndInterruptedMetadataDoNotAffectStoredConfiguration() {
        val slots = AppearanceSlots(folder.root)
        val full = "🌸".repeat(AppearanceSlots.MAX_NAME)
        slots.rename(1, full)
        slots.saveEmpty(1, original, "A.zip")
        for (name in listOf(full + "1", "a\nb", "a\u202Eb", "\uD800", "\u200b")) {
            assertThrows(IllegalArgumentException::class.java) { slots.rename(1, name) }
        }
        assertThrows(IllegalArgumentException::class.java) { slots.rename(0, "不合法") }
        assertEquals(full, slots.inspect(original).first().name)
        folder.root.walkTopDown().single { it.extension == "name" }.writeBytes(byteArrayOf(-1))
        val restored = slots.inspect(original).first()
        assertEquals("槽位 1", restored.title)
        assertTrue(restored.matches)
        assertEquals(original.board, slots.load(restored).board)
    }

    @Test fun invalidOrInterruptedWriteLeavesSlotAvailable() {
        val slots = AppearanceSlots(folder.root)
        assertThrows(IllegalArgumentException::class.java) { slots.saveEmpty(5, custom, "无效") }
        assertThrows(IllegalArgumentException::class.java) {
            slots.saveEmpty(3, KeyboardBackup(custom.board, -1, 1), "无效")
        }
        assertTrue(slots.inspect(custom).all { it.empty })
        assertFalse(folder.root.walkTopDown().any { it.isFile })
        slots.saveEmpty(3, custom, "重试")
        assertTrue(slots.inspect(custom)[2].matches)
    }

    @Test fun damagedSnapshotCanOnlyBeRemovedByExplicitClear() {
        val slots = AppearanceSlots(folder.root)
        slots.saveEmpty(3, custom, "A.zip")
        folder.root.walkTopDown().single { it.isFile }.writeBytes(byteArrayOf(0, 1))
        val damaged = slots.inspect(original)[2]
        assertTrue(damaged.unreadable)
        assertFalse(damaged.empty)
        assertFalse(damaged.matches)
        assertThrows(IllegalStateException::class.java) { slots.saveEmpty(3, original, "覆盖") }
        slots.clear(damaged)
        assertTrue(slots.inspect(original)[2].empty)
    }
}
