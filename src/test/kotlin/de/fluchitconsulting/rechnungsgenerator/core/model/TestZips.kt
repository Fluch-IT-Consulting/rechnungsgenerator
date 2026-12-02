package de.fluchitconsulting.rechnungsgenerator.core.model

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

/** Ein ZIP unter [target] mit [entries], Name zu Inhalt; ein Name mit `/` am Ende ist ein Ordner. */
fun zipWith(
    target: Path,
    entries: Map<String, ByteArray>,
): Path {
    ZipOutputStream(target.outputStream()).use { zip ->
        entries.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content)
            zip.closeEntry()
        }
    }
    return target
}

/** Macht den Eintrag [name] zu einem symbolischen Link, wie `zip -y` ihn schreibt: `ZipOutputStream` kann das nicht. */
fun Path.markAsSymbolicLink(name: String) =
    patchDirectoryEntry(name) { entry ->
        entry.putShort(4, (3 shl 8 or 30).toShort()) // erstellt auf Unix
        entry.putInt(38, 0xA1FF shl 16) // S_IFLNK, rwxrwxrwx
    }

/** Setzt das Flag für Verschlüsselung am Eintrag [name]; der Inhalt bleibt lesbar, geprüft wird nur das Flag. */
fun Path.markAsEncrypted(name: String) =
    patchDirectoryEntry(name) { entry -> entry.putShort(8, (entry.getShort(8).toInt() or 1).toShort()) }

// Sucht den Eintrag im Zentralverzeichnis an Signatur und Namen; für die kleinen ZIPs der Tests reicht das.
private fun Path.patchDirectoryEntry(
    name: String,
    patch: (ByteBuffer) -> Unit,
) {
    val bytes = readBytes()
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val wanted = name.toByteArray()
    val start =
        (0..bytes.size - 46).first { at ->
            buffer.getInt(at) == 0x02014b50 &&
                buffer.getShort(at + 28).toInt() == wanted.size &&
                bytes.copyOfRange(at + 46, at + 46 + wanted.size).contentEquals(wanted)
        }
    patch(buffer.slice(start, 46).order(ByteOrder.LITTLE_ENDIAN))
    writeBytes(bytes)
}
