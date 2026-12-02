package de.fluchitconsulting.rechnungsgenerator.core.model

import java.io.IOException
import java.nio.file.Path

/** Ein eigenes Design als ZIP unter `designs/<name>.zip`; es kommt von jemand anderem (#698). */
internal object DesignZip {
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
}
