package local.wetype.couiglass

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class AppearanceSlot(
    val number: Int,
    val modified: Long? = null,
    val source: String = "",
    val matches: Boolean = false,
    val unreadable: Boolean = false,
    val name: String = "",
) {
    val empty get() = modified == null
    val title get() = name.ifEmpty { "槽位 $number" }
    val description get() = if (name.isEmpty()) title else "槽位 $number「$name」"
}

/** Private snapshots only. No document grants, file paths or slots are part of the shared preferences. */
internal class AppearanceSlots(directory: File) {
    private val folder = File(directory, "wetype-appearance-slots")

    private fun file(number: Int): File {
        require(number in NUMBERS)
        return File(folder, "slot-$number")
    }

    // A name belongs to the slot, including when empty. Keep it separate from the
    // source filename, modification time, ZIP payload and active-snapshot comparison.
    private fun nameFile(number: Int) = File(folder, "${file(number).name}.name")

    private fun readName(number: Int): String {
        val file = nameFile(number)
        if (!file.isFile || file.length() > MAX_NAME * 4L) return ""
        return try {
            cleanName(file.readBytes().decodeToString(throwOnInvalidSequence = true)).orEmpty()
        } catch (_: java.io.IOException) {
            "" // A broken label never prevents loading the saved configuration.
        }
    }

    fun rename(number: Int, raw: String): String = synchronized(lock) {
        val target = nameFile(number)
        val name = requireNotNull(cleanName(raw))
        if (name.isEmpty()) {
            Files.deleteIfExists(target.toPath())
        } else {
            check(folder.isDirectory || folder.mkdirs())
            val temporary = File(folder, "${target.name}.pending")
            try {
                temporary.writeText(name)
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
        }
        name
    }

    private fun read(file: File) = DataInputStream(file.inputStream().buffered()).use { input ->
        val label = input.readUTF()
        label to KeyboardBackup.read(input)
    }

    // Compare the complete saved state. A manual edit, including a different preview photo,
    // must stop showing the slot as active even if it was the last one used.
    private fun KeyboardBackup.sameAs(other: KeyboardBackup) =
        scene == other.scene && letterCase == other.letterCase && board.values() == other.board.values() &&
            photo.contentEquals(other.photo)

    fun inspect(current: KeyboardBackup): List<AppearanceSlot> = synchronized(lock) {
        NUMBERS.map { number ->
            val file = file(number)
            val name = readName(number)
            if (!file.exists()) return@map AppearanceSlot(number, name = name)
            val modified = file.lastModified()
            try {
                val (source, backup) = read(file)
                AppearanceSlot(number, modified, source, backup.sameAs(current), name = name)
            } catch (_: Exception) {
                // A damaged slot can still be cleared explicitly. Never turn it into a blank one.
                AppearanceSlot(number, modified, unreadable = true, name = name)
            }
        }
    }

    // Serialize file-picker returns and recreated activities. Only clear() may free a used slot.
    fun saveEmpty(number: Int, backup: KeyboardBackup, source: String) = synchronized(lock) {
        val target = file(number)
        check(!target.exists())
        check(folder.isDirectory || folder.mkdirs())
        val temporary = File(folder, "slot-$number.pending")
        try {
            DataOutputStream(temporary.outputStream().buffered()).use { output ->
                output.writeUTF(source.substringAfterLast('/').substringAfterLast('\\')
                    .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                    .take(80).trim().ifBlank { "文件导入" })
                backup.write(output)
            }
            check(read(temporary).second.sameAs(backup))
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            Unit
        } finally {
            temporary.delete()
        }
    }

    private fun existing(slot: AppearanceSlot) = file(slot.number).also {
        check(it.isFile && it.lastModified() == slot.modified)
    }

    fun load(slot: AppearanceSlot): KeyboardBackup = synchronized(lock) { read(existing(slot)).second }

    fun clear(slot: AppearanceSlot) = synchronized(lock) { check(existing(slot).delete()) }

    companion object {
        val NUMBERS = 1..4
        const val MAX_NAME = 16
        private val lock = Any()

        // Empty text resets the default name. Count supplementary characters once.
        fun cleanName(raw: String): String? {
            val name = raw.trim()
            if (name.codePointCount(0, name.length) > MAX_NAME) return null
            var i = 0
            var visible = false
            while (i < name.length) {
                val cp = name.codePointAt(i)
                if (Character.isISOControl(cp) || cp in 0xd800..0xdfff || cp == 0x2028 || cp == 0x2029 ||
                    cp in 0x202a..0x202e || cp in 0x2066..0x2069) return null
                if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp) &&
                    Character.getType(cp) != Character.FORMAT.toInt()) visible = true
                i += Character.charCount(cp)
            }
            return name.takeIf { it.isEmpty() || visible }
        }
    }
}
