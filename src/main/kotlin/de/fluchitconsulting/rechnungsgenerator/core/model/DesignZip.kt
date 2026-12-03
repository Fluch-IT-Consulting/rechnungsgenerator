package de.fluchitconsulting.rechnungsgenerator.core.model

import java.io.IOException
import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.walk

/** Ein eigenes Design als ZIP unter `designs/<name>.zip`; es kommt von jemand anderem (#698). */
internal object DesignZip {
    const val EXTENSION = ".zip"

    const val MAX_UNPACKED_MB = 50

    private const val MAX_UNPACKED_BYTES = MAX_UNPACKED_MB * 1024L * 1024L

    // Legt der Finder beim Komprimieren an; mit im Design stünden lauter ._-Dateien neben den echten.
    private const val MAC_OS_METADATA = "__MACOSX"

    /**
     * Das Design im ZIP als Ordner seines ZIP-Dateisystems: dessen Wurzel oder der einzige Ordner `<name>/` darin.
     * Das Dateisystem bleibt offen, solange das Programm läuft; aus ihm wird bei jedem Satz gelesen.
     */
    fun open(
        name: DesignName,
        zip: Path,
    ): Path {
        check(zip)
        val fileSystem =
            try {
                FileSystems.newFileSystem(zip)
            } catch (e: IOException) {
                throw InputFileException("$zip ist kein lesbares ZIP: ${e.message}.")
            }
        try {
            val root = fileSystem.rootDirectories.single()
            checkUnpackedSize(zip, root)
            return designFolder(name, zip, root)
        } catch (e: InputFileException) {
            fileSystem.closeQuietly()
            throw e
        } catch (e: IOException) {
            fileSystem.closeQuietly()
            throw InputFileException("$zip ist kein lesbares ZIP: ${e.message}.")
        }
    }

    /** Lehnt ab, was ein ausgepacktes Design nicht enthalten könnte oder ohne Passwort nicht lesbar ist. */
    fun check(zip: Path) {
        val entries =
            try {
                ZipDirectory.entriesOf(zip)
            } catch (e: IOException) {
                throw InputFileException("$zip ist kein lesbares ZIP: ${e.message}.")
            }
        entries.forEach { check(zip, it) }
    }

    /** Was im ZIP nicht zum Design gehört, auch wenn es dort liegt. */
    fun isIgnored(entry: Path): Boolean = entry.entryName.let { it.startsWith(".") || it == MAC_OS_METADATA }

    // Im ZIP-Dateisystem endet der Name eines Ordners mit /.
    private val Path.entryName: String get() = name.trimEnd('/')

    private fun check(
        zip: Path,
        entry: ZipDirectory.Entry,
    ) {
        val name = entry.name
        if (isOutside(name)) {
            throw InputFileException(
                "$zip: $name zeigt aus dem ZIP hinaus. Ein Design im ZIP nennt nur Pfade ohne .. und ohne / am Anfang.",
            )
        }
        if (entry.isSymbolicLink) {
            throw InputFileException(
                "$zip: $name ist ein symbolischer Link. Ein Design im ZIP bringt nur Dateien und Ordner mit; " +
                    "die Datei, auf die er zeigt, gehört selbst hinein.",
            )
        }
        if (entry.isEncrypted) {
            throw InputFileException(
                "$zip: $name ist verschlüsselt. Ein Design im ZIP wird ohne Passwort gelesen; es braucht ein ZIP ohne.",
            )
        }
    }

    // Auch mit \ als Trenner: Manche Packer unter Windows schreiben ihn entgegen der Spezifikation.
    private fun isOutside(name: String): Boolean {
        val segments = name.split('/', '\\')
        return name.startsWith("/") || name.startsWith("\\") || DRIVE.containsMatchIn(name) || ".." in segments
    }

    private val DRIVE = Regex("^[A-Za-z]:")

    // Gezählt wird, was beim Lesen herauskommt: Die Größe im Zentralverzeichnis kann lügen.
    @OptIn(ExperimentalPathApi::class)
    private fun checkUnpackedSize(
        zip: Path,
        root: Path,
    ) {
        var remaining = MAX_UNPACKED_BYTES
        val buffer = ByteArray(64 * 1024)
        val exceeded =
            root.walk().filter { it.isRegularFile() }.any { file ->
                file.inputStream().use { input ->
                    var read = input.read(buffer)
                    while (read >= 0 && remaining >= 0) {
                        remaining -= read
                        read = input.read(buffer)
                    }
                }
                remaining < 0
            }
        if (exceeded) {
            throw InputFileException(
                "$zip ist ausgepackt größer als $MAX_UNPACKED_MB MB. So groß ist kein Design, auch nicht mit Schriften.",
            )
        }
    }

    // So, wie „Komprimieren“ im Finder packt: alles in einem Ordner, der heißt wie das ZIP.
    private fun designFolder(
        name: DesignName,
        zip: Path,
        root: Path,
    ): Path {
        val entries = root.listDirectoryEntries().filterNot(::isIgnored)
        // Ohne Manifest ist der Ordner nicht das Design, etwa dateien/ allein; dann meldet das Laden, was fehlt.
        val folder = entries.singleOrNull()?.takeIf { it.resolve(Design.MANIFEST).exists() } ?: return root
        if (folder.entryName != name.value) {
            throw InputFileException(
                "$zip: Das Design liegt im Ordner ${folder.entryName}/. Im ZIP liegen seine Dateien in der Wurzel " +
                    "oder in einem Ordner ${name.value}/, der heißt wie das ZIP.",
            )
        }
        return folder
    }

    private fun FileSystem.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
            // Der Fehler, der zum Schließen führte, zählt mehr.
        }
    }
}
