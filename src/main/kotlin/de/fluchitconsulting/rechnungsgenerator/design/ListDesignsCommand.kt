package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** `design liste`: die eingebauten Designs und die eigenen neben den Stammdaten, mit Sprachen und Währungen (#626). */
internal class ListDesignsCommand : CoreCliktCommand(name = "liste") {
    override fun help(context: Context) = "Zeigt die eingebauten Designs und die eigenen neben den Stammdaten."

    private val configFile by sellerConfigOption()

    override fun run() {
        val folder = OwnDesigns.folderBeside(sellerConfigOf(configFile))
        echo("Eingebaut:")
        Design.BUILT_IN.forEach { echo("  ${describe(it)}") }
        val own = if (folder.isDirectory()) folder.listDirectoryEntries().filter { it.isDirectory() }.sortedBy { it.name } else emptyList()
        echo("Eigene unter $folder:")
        if (own.isEmpty()) echo("  keine; design neu <name> legt eines an.")
        own.forEach { echo("  ${describeOwn(it)}") }
    }

    // Ein fehlerhaftes eigenes Design bricht die Liste nicht ab: Wer sie aufruft, sucht oft gerade danach.
    private fun describeOwn(folder: Path): String {
        val design =
            try {
                OwnDesigns.named(folder.name)
            } catch (e: InputFileException) {
                return "${folder.name}: wird nicht geladen, kein gültiger Designname"
            }
        if (design.isBuiltIn) return "${folder.name}: wird nicht geladen, das eingebaute Design gleichen Namens geht vor"
        return try {
            describe(Design.own(design.name, folder))
        } catch (e: InputFileException) {
            "${folder.name}: fehlerhaft. ${e.message}"
        }
    }

    private fun describe(design: Design): String {
        val manifest = design.manifest
        return "${design.name}: Sprachen ${manifest.languages.joinToString { it.tag }}; " +
            "Währungen ${manifest.currencies.joinToString()}"
    }
}
