package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignZip
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * `design liste`: die eingebauten Designs und die eigenen neben den Stammdaten, als Ordner oder ZIP, mit Sprachen und
 * Währungen (#626, #698).
 */
internal class ListDesignsCommand : CoreCliktCommand(name = "liste") {
    override fun help(context: Context) = "Zeigt die eingebauten Designs und die eigenen neben den Stammdaten."

    private val configFile by sellerConfigOption()

    override fun run() {
        val sellerConfig = sellerConfigOf(configFile)
        val folder = OwnDesigns.folderBeside(sellerConfig)
        echo("Eingebaut:")
        Design.BUILT_IN.forEach { echo("  ${describe(it)}") }
        val own = ownEntries(folder)
        echo("Eigene unter $folder:")
        if (own.isEmpty()) echo("  keine; design neu <name> legt eines an.")
        own.forEach { (name, entries) -> echo("  ${describeOwn(sellerConfig, name, entries)}") }
    }

    // Je Name eine Zeile, auch wenn Ordner und ZIP gleichen Namens daliegen; andere Dateien übergeht sie (#698).
    private fun ownEntries(folder: Path): Map<String, List<Path>> {
        if (!folder.isDirectory()) return emptyMap()
        return folder
            .listDirectoryEntries()
            .filter { it.isDirectory() || isZip(it) }
            .sortedBy { it.name }
            .groupBy { if (isZip(it)) it.name.dropLast(DesignZip.EXTENSION.length) else it.name }
            .toSortedMap()
    }

    private fun isZip(entry: Path): Boolean = entry.isRegularFile() && entry.name.endsWith(DesignZip.EXTENSION, ignoreCase = true)

    // Ein fehlerhaftes eigenes Design bricht die Liste nicht ab: Wer sie aufruft, sucht oft gerade danach.
    private fun describeOwn(
        sellerConfig: Path,
        name: String,
        entries: List<Path>,
    ): String {
        val label = entries.joinToString(" und ") { it.name }
        val designName =
            try {
                OwnDesigns.named(name)
            } catch (e: InputFileException) {
                return "$label: wird nicht geladen, kein gültiger Designname"
            }
        val found =
            try {
                OwnDesigns.find(sellerConfig, designName)
            } catch (e: InputFileException) {
                return "$label: fehlerhaft. ${e.message}"
            }
        return when (found) {
            is Design.BuiltIn -> {
                "$label: wird nicht geladen, das eingebaute Design gleichen Namens geht vor"
            }
            is Design.Own -> {
                describe(found) + found.zip?.let { " (${it.name})" }.orEmpty()
            }
            // Nur, wo das Dateisystem Groß- und Kleinschreibung unterscheidet: Gesucht wird der Name in Kleinbuchstaben.
            null -> {
                val sought =
                    if (isZip(
                            entries.first(),
                        )
                    ) {
                        OwnDesigns.zipOf(sellerConfig, designName)
                    } else {
                        OwnDesigns.folderOf(sellerConfig, designName)
                    }
                "$label: wird nicht geladen, design: $designName sucht unter $sought"
            }
        }
    }

    private fun describe(design: Design): String {
        val manifest = design.manifest
        return "${design.name}: Sprachen ${manifest.languages.joinToString { it.tag }}; " +
            "Währungen ${manifest.currencies.joinToString()}"
    }
}
