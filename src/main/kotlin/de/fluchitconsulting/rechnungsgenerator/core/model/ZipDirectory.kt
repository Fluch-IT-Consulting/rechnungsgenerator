package de.fluchitconsulting.rechnungsgenerator.core.model

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.util.zip.ZipException

/**
 * Das Zentralverzeichnis eines ZIP, mit eigenem Code gelesen: Das ZIP-Dateisystem des JDK zeigt einen symbolischen Link
 * als gewöhnliche Datei und öffnet ein ZIP mit verschlüsseltem Eintrag gar nicht (#698).
 */
internal object ZipDirectory {
    class Entry(
        val name: String,
        val isSymbolicLink: Boolean,
        val isEncrypted: Boolean,
    )

    private const val END = 0x06054b50
    private const val END_SIZE = 22
    private const val MAX_COMMENT = 0xFFFF
    private const val ZIP64_LOCATOR = 0x07064b50
    private const val ZIP64_LOCATOR_SIZE = 20
    private const val ZIP64_END = 0x06064b50
    private const val ZIP64_END_SIZE = 56
    private const val ENTRY = 0x02014b50
    private const val ENTRY_SIZE = 46

    /** Ein beschädigtes ZIP ist eine [ZipException]. */
    fun entriesOf(zip: Path): List<Entry> =
        FileChannel.open(zip).use { channel ->
            val location = locate(channel)
            val directory = read(channel, location.offset, location.size)
            buildList {
                var position = 0
                repeat(location.count) {
                    val entry = entryAt(directory, position)
                    add(entry.first)
                    position = entry.second
                }
            }
        }

    private class Location(
        val offset: Long,
        val size: Int,
        val count: Int,
    )

    private fun locate(channel: FileChannel): Location {
        val tailSize = minOf(channel.size(), (END_SIZE + MAX_COMMENT).toLong()).toInt()
        val tailStart = channel.size() - tailSize
        val tail = read(channel, tailStart, tailSize)
        val end =
            (tailSize - END_SIZE downTo 0).firstOrNull { tail.getInt(it) == END }
                ?: throw ZipException("kein Zentralverzeichnis")
        val count = u16(tail, end + 10).toLong()
        val size = u32(tail, end + 12)
        val offset = u32(tail, end + 16)
        if (count == 0xFFFFL || size == 0xFFFFFFFFL || offset == 0xFFFFFFFFL) return locateZip64(channel, tailStart + end)
        return checked(channel, offset, size, count)
    }

    // Nur, wo ein Feld des einfachen Endes übergelaufen ist; dann steht davor der Verweis auf das ZIP64-Ende.
    private fun locateZip64(
        channel: FileChannel,
        endPosition: Long,
    ): Location {
        val locator = read(channel, endPosition - ZIP64_LOCATOR_SIZE, ZIP64_LOCATOR_SIZE)
        if (locator.getInt(0) != ZIP64_LOCATOR) throw ZipException("Zentralverzeichnis beschädigt")
        val end = read(channel, locator.getLong(8), ZIP64_END_SIZE)
        if (end.getInt(0) != ZIP64_END) throw ZipException("Zentralverzeichnis beschädigt")
        return checked(channel, end.getLong(48), end.getLong(40), end.getLong(32))
    }

    private fun checked(
        channel: FileChannel,
        offset: Long,
        size: Long,
        count: Long,
    ): Location {
        val fits = offset >= 0 && size in 0..Int.MAX_VALUE && offset + size <= channel.size()
        if (!fits || count !in 0..size / ENTRY_SIZE) throw ZipException("Zentralverzeichnis beschädigt")
        return Location(offset, size.toInt(), count.toInt())
    }

    /** Der Eintrag ab [position] und die Position des nächsten. */
    private fun entryAt(
        directory: ByteBuffer,
        position: Int,
    ): Pair<Entry, Int> {
        if (position + ENTRY_SIZE > directory.limit() || directory.getInt(position) != ENTRY) {
            throw ZipException("Zentralverzeichnis beschädigt")
        }
        val nameLength = u16(directory, position + 28)
        val next = position + ENTRY_SIZE + nameLength + u16(directory, position + 30) + u16(directory, position + 32)
        if (next > directory.limit()) throw ZipException("Zentralverzeichnis beschädigt")
        val name = ByteArray(nameLength).also { directory.get(position + ENTRY_SIZE, it) }
        val entry =
            Entry(
                // UTF-8 wie das ZIP-Dateisystem des JDK, auch ohne das Flag dafür.
                name = String(name, Charsets.UTF_8),
                isSymbolicLink = isSymbolicLink(u16(directory, position + 4) ushr 8, u32(directory, position + 38)),
                isEncrypted = u16(directory, position + 8) and 1 != 0,
            )
        return entry to next
    }

    // Den Dateityp tragen die oberen 16 Bit der externen Attribute nur, wenn das ZIP auf Unix oder macOS entstand.
    private fun isSymbolicLink(
        host: Int,
        externalAttributes: Long,
    ): Boolean = host in setOf(UNIX, MAC_OS) && (externalAttributes ushr 16) and FILE_TYPE == SYMBOLIC_LINK

    private const val UNIX = 3
    private const val MAC_OS = 19
    private const val FILE_TYPE = 0xF000L
    private const val SYMBOLIC_LINK = 0xA000L

    private fun read(
        channel: FileChannel,
        position: Long,
        size: Int,
    ): ByteBuffer {
        if (position < 0) throw ZipException("Zentralverzeichnis beschädigt")
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, position + buffer.position()) < 0) throw ZipException("unerwartetes Dateiende")
        }
        return buffer.flip()
    }

    private fun u16(
        buffer: ByteBuffer,
        index: Int,
    ): Int = buffer.getShort(index).toInt() and 0xFFFF

    private fun u32(
        buffer: ByteBuffer,
        index: Int,
    ): Long = buffer.getInt(index).toLong() and 0xFFFFFFFFL
}
