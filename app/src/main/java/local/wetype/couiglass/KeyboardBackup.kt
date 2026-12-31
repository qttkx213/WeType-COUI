package local.wetype.couiglass

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Only the envelope is versioned here. The board owns field names, defaults and migrations. */
internal class KeyboardBackup(
    val board: BoardAppearance,
    val scene: Int,
    val letterCase: Int,
    val photo: ByteArray? = null,
) {
    class Unsupported : IOException()

    // Replace missing overrides too, without clearing unrelated module preferences.
    fun changesSince(previous: Map<String, *>): Map<String, Any?> = buildMap {
        val next = board.values()
        for (name in previous.keys) {
            if (name.startsWith(BoardAppearance.PREFIX) && name !in next) put(name, null)
        }
        for ((name, value) in next) if (previous[name] != value) put(name, value)
        if (previous[KeyboardSettings.LETTER_CASE] != letterCase) put(KeyboardSettings.LETTER_CASE, letterCase)
    }

    fun write(output: OutputStream) {
        // ColorOS replaces unknown extensions with .bin. A real ZIP is identifiable in
        // the system picker and can be opened directly without unpacking any files.
        val sink = object : FilterOutputStream(output) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() = flush()
        }
        ZipOutputStream(sink).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY).apply { time = 0 })
            writeSnapshot(zip)
            zip.closeEntry()
        }
    }

    private fun writeSnapshot(output: OutputStream) {
        val values = board.values()
        validate(values, scene, letterCase)
        require(photo == null || photo.size in 1..MAX_PHOTO)
        val settings = ByteArrayOutputStream()
        with(DataOutputStream(settings)) {
            writeInt(scene)
            writeInt(letterCase)
            writeInt(values.size)
            for ((name, value) in values.toSortedMap()) {
                writeUTF(name)
                when (value) {
                    is Int -> { writeByte(INTEGER); writeInt(value) }
                    is String -> {
                        writeByte(TEXT)
                        // writeUTF cannot hold an imported icon larger than 65,535 bytes.
                        val utf8 = value.encodeToByteArray(throwOnInvalidSequence = true)
                        writeInt(utf8.size)
                        write(utf8)
                    }
                    else -> throw Unsupported()
                }
            }
        }
        require(settings.size() <= MAX_SETTINGS)
        val checksum = CRC32()
        with(DataOutputStream(CheckedOutputStream(output, checksum))) {
            writeUTF(SIGNATURE)
            writeInt(VERSION)
            writeInt(settings.size())
            settings.writeTo(this)
            writeInt(photo?.size ?: 0)
            if (photo != null) write(photo)
            writeInt(checksum.value.toInt())
            flush()
        }
    }

    companion object {
        private const val SIGNATURE = "WeType Keyboard Appearance"
        private const val ENTRY = "appearance.wetype"
        private const val VERSION = 1
        private const val INTEGER = 1
        private const val TEXT = 2
        private const val MAX_SETTINGS = 512 * 1024
        private const val MAX_PHOTO = 8 * 1024 * 1024

        private fun validate(values: Map<String, *>, scene: Int, letterCase: Int) {
            require(scene in 0..2 && letterCase in KeyboardSettings.FOLLOW_SHIFT..KeyboardSettings.LOWER)
            // Leave room for the remaining entries in the shared preferences Binder transaction.
            val estimatedBytes = values.entries.sumOf { (name, value) ->
                require(name.startsWith(BoardAppearance.PREFIX) && name.length <= 256)
                24 + 2 * (name.length + ((value as? String)?.length ?: 0))
            }
            require(estimatedBytes <= MAX_SETTINGS)
        }

        private fun DataInputStream.block(max: Int): ByteArray {
            val size = readInt()
            require(size in 0..max)
            return ByteArray(size).also { readFully(it) }
        }

        fun read(input: InputStream): KeyboardBackup {
            val source = input.buffered()
            source.mark(2)
            val zipped = source.read() == 'P'.code && source.read() == 'K'.code
            source.reset()
            if (!zipped) return readSnapshot(source) // Raw snapshots saved by the system picker as .bin

            val bytes = limitedBytes(source, MAX_PHOTO + MAX_SETTINGS + 64 * 1024)
            // ZipInputStream checks the entry CRC, but accepts a truncated archive without
            // its central directory. Our archives have exactly one entry and no ZIP comment.
            val end = bytes.size - 22
            require(end >= 0)
            val tail = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(tail.getInt(end) == 0x06054b50 && tail.getShort(end + 10).toInt() == 1 &&
                tail.getShort(end + 20).toInt() == 0)
            val directory = tail.getInt(end + 16)
            require(directory in 1..(end - 46) && tail.getInt(end + 12) == end - directory &&
                tail.getInt(directory) == 0x02014b50)
            return ZipInputStream(bytes.inputStream()).use { zip ->
                require(zip.nextEntry?.name == ENTRY)
                val result = readSnapshot(zip)
                require(zip.nextEntry == null)
                result
            }
        }

        private fun readSnapshot(input: InputStream): KeyboardBackup {
            val checksum = CRC32()
            val source = DataInputStream(CheckedInputStream(input, checksum))
            require(source.readUTF() == SIGNATURE)
            if (source.readInt() != VERSION) throw Unsupported()
            val settings = DataInputStream(source.block(MAX_SETTINGS).inputStream())
            val photo = source.block(MAX_PHOTO).takeIf { it.isNotEmpty() }
            val actual = checksum.value.toInt()
            require(source.readInt() == actual && source.read() == -1)

            val scene = settings.readInt()
            val mode = settings.readInt()
            val count = settings.readInt()
            require(count in 0..MAX_SETTINGS / 24)
            val values = buildMap<String, Any> {
                repeat(count) {
                    val name = settings.readUTF()
                    require(name !in this)
                    val value = when (settings.readUnsignedByte()) {
                        INTEGER -> settings.readInt()
                        TEXT -> settings.block(settings.available()).decodeToString(throwOnInvalidSequence = true)
                        else -> throw Unsupported()
                    }
                    put(name, value)
                }
            }
            require(settings.read() == -1)
            validate(values, scene, mode)
            val board = BoardAppearance.read(values)
            // A missing field inherits its default. Never silently discard unknown or invalid fields.
            if (board.values() != values) throw Unsupported()
            return KeyboardBackup(board, scene, mode, photo)
        }
    }
}
