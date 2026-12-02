package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignName
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.pdf.render.DesignFolder
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeBytes

/**
 * `design neu`: eine Kopie eines Designs als eigenes neben den Stammdaten. Sie gehört danach ganz dem Nutzer; eine
 * Ableitung, die mit dem Vorbild mitwächse, gibt es nicht (#626).
 */
internal class NewDesignCommand : CoreCliktCommand(name = "neu") {
    override fun help(context: Context) =
        "Legt ein eigenes Design als Kopie eines vorhandenen an, unter designs/ neben den Stammdaten."

    private val name by argument("name", help = "Der Name des neuen Designs: Kleinbuchstaben, Ziffern, - und _")

    private val template by option("--von", help = "Das Design, das kopiert wird; eingebaut oder eigen").default("helsinki")

    private val configFile by sellerConfigOption()

    override fun run() {
        val sellerConfig = sellerConfigOf(configFile)
        val newName = newName(sellerConfig)
        val source = YamlLoader.loadDesign(sellerConfig, template)
        val target = OwnDesigns.folderOf(sellerConfig, newName)
        if (target.exists()) {
            throw CliktError("$target gibt es schon. design neu ersetzt kein Design; wähle einen anderen Namen.")
        }

        copy(source, target)

        echo("$target")
        echo("Hinweis: Mit design: $newName in den Stammdaten setzt erzeuge damit; design pruefen $newName prüft es.")
    }

    private fun newName(sellerConfig: Path): DesignName {
        val newName = OwnDesigns.named(name)
        when (OwnDesigns.find(sellerConfig, newName)) {
            // Sonst entstünde ein Ordner, den erzeuge nie lädt (#619).
            is Design.BuiltIn -> throw InputFileException(
                "Ein eingebautes Design heißt schon $newName; ein eigenes dieses Namens würde nie geladen. " +
                    "Wähle einen anderen Namen.",
            )
            is Design.Own, null -> return newName
        }
    }

    // Ein halb kopiertes Design bleibt nicht liegen: Ein zweiter Versuch fände den Ordner sonst schon vor.
    @OptIn(ExperimentalPathApi::class)
    private fun copy(
        source: Design,
        target: Path,
    ) {
        try {
            target.createDirectories()
            when (source) {
                is Design.BuiltIn -> copyBuiltIn(source, target)
                is Design.Own -> source.folder.copyToRecursively(target, followLinks = false, overwrite = true)
            }
        } catch (e: IOException) {
            target.toFile().deleteRecursively()
            val reason = if (e is FileSystemException) e.reason ?: e.message else e.message
            throw CliktError("Das Design ließ sich nicht nach $target kopieren: $reason")
        }
    }

    private fun copyBuiltIn(
        design: Design.BuiltIn,
        target: Path,
    ) {
        val names =
            listOf(DesignFolder.MANIFEST, DesignFolder.TEMPLATE) + design.manifest.languages.map(DesignFolder::languageFileOf)
        names.forEach { name ->
            val path = "/designs/${design.name}/$name"
            val bytes = checkNotNull(NewDesignCommand::class.java.getResource(path)) { "$path fehlt im Paket" }.readBytes()
            target.resolve(name).writeBytes(bytes)
        }
    }
}
