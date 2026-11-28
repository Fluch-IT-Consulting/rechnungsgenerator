package de.fluchitconsulting.rechnungsgenerator.setup

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Root
import de.fluchitconsulting.rechnungsgenerator.core.model.RootFolder
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * `rechnungsgenerator einrichten` (ADR-0015): ein Gerüst, danach schreibt das Programm nie wieder in den Ordner.
 * Ohne Argument, denn ein Argument lässt sich ergänzen, aber nicht zurücknehmen.
 */
class SetupCommand(
    private val workingDir: Path = Path.of(""),
) : CoreCliktCommand(name = "einrichten") {
    override fun help(context: Context) =
        "Legt im Arbeitsverzeichnis ${Root.FOLDER}/${Root.SELLER_CONFIG} als Vorlage an."

    override fun run() {
        val target = workingDir.resolve(Root.FOLDER).resolve(Root.SELLER_CONFIG)

        requireFolderFree(target)
        writeTemplate(target)

        // Auf stdout allein der Pfad, damit $(rechnungsgenerator einrichten) ihn liefert.
        echo("$target")

        // Verschachteln ist der vorgesehene Weg für einen zweiten Rechnungssteller, deshalb ein Hinweis und kein Abbruch.
        Root.above(workingDir)?.let {
            echo("Hinweis: Oberhalb liegt schon eine Wurzel ($it). Für Rechnungen ab hier gilt von nun an die neue.", err = true)
        }
    }

    private fun requireFolderFree(target: Path) {
        when (val folder = Root.folderIn(workingDir)) {
            // Den Ordner ohne die Datei richtet einrichten fertig ein: der Ausweg aus „Ordner ohne Stammdaten“.
            RootFolder.Missing, is RootFolder.WithoutSellerConfig -> Unit
            is RootFolder.SetUp -> throw alreadySetUp(target)
            is RootFolder.DanglingLink -> throw CliktError(
                "Der Link ${folder.path} zeigt auf ${folder.target}, und das gibt es nicht; " +
                    "die Wurzel lässt sich hier nicht einrichten.",
            )
            is RootFolder.NotAFolder -> throw CliktError(
                "${folder.path} ist eine Datei und kein Ordner; die Wurzel lässt sich hier nicht einrichten.",
            )
        }
    }

    private fun writeTemplate(target: Path) {
        // Derselbe Wortlaut wie bei erzeuge, gehalten von einem Test (#327).
        try {
            target.parent.createDirectories()
            // Nie überschrieben, kein --force: In der Datei steht, was jemand von Hand eingetragen hat. Das hält
            // CREATE_NEW; ein exists() davor ließe eine Lücke bis zum Schreiben (#501).
            try {
                target.writeText(SellerConfigTemplate.text, Charsets.UTF_8, StandardOpenOption.CREATE_NEW)
            } catch (e: FileAlreadyExistsException) {
                // Nur um das Schreiben: createDirectories wirft sie auch, wenn der Ordner keiner ist (#508).
                throw alreadySetUp(target)
            }
        } catch (e: IOException) {
            val reason = if (e is FileSystemException) e.reason else e.message
            throw CliktError("Die Datei $target konnte nicht geschrieben werden" + (reason?.let { ": $it" } ?: "."))
        }
    }

    private fun alreadySetUp(target: Path) = CliktError("Die Datei $target gibt es schon; eingerichtet ist hier also bereits.")
}
