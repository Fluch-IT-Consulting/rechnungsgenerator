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
import de.fluchitconsulting.rechnungsgenerator.pdf.render.DesignFolder
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

/**
 * `design neu`: eine Kopie eines Designs als eigenes neben den Stammdaten (ADR-0036).
 */
internal class NewDesignCommand : CoreCliktCommand(name = "neu") {
    override fun help(context: Context) =
        "Legt ein eigenes Design als Kopie eines vorhandenen an, unter designs/ neben den Stammdaten."

    private val name by argument("name", help = "Der Name des neuen Designs: Kleinbuchstaben, Ziffern, - und _")

    private val sourceName by option("--von", help = "Das Design, das kopiert wird; eingebaut oder eigen").default("helsinki")

    private val configFile by sellerConfigOption()

    override fun run() {
        val sellerConfig = sellerConfigOf(configFile)
        val newName = newName()
        val source = OwnDesigns.designNamed(sellerConfig, sourceName)
        val target = OwnDesigns.folderOf(sellerConfig, newName)
        if (target.exists()) {
            throw CliktError("$target gibt es schon. design neu ersetzt kein Design; wähle einen anderen Namen.")
        }
        // Sonst lägen Ordner und ZIP gleichen Namens da, und keines der beiden ließe sich mehr laden (#698).
        val zip = OwnDesigns.zipOf(sellerConfig, newName)
        if (zip.exists()) {
            throw CliktError("$zip gibt es schon. design neu legt daneben keinen Ordner gleichen Namens an; wähle einen anderen Namen.")
        }

        copy(source, target)

        echo("$target")
        echo("Hinweis: Mit design: $newName in den Stammdaten setzt erzeuge damit; design pruefen $newName prüft es.")
    }

    private fun newName(): DesignName {
        val newName = OwnDesigns.named(name)
        // Sonst entstünde ein Ordner, den erzeuge nie lädt (#619).
        if (Design.builtIn(newName) != null) {
            throw InputFileException(
                "Ein eingebautes Design heißt schon $newName; ein eigenes dieses Namens würde nie geladen. " +
                    "Wähle einen anderen Namen.",
            )
        }
        return newName
    }

    // Ein halb kopiertes Design bleibt nicht liegen: Ein zweiter Versuch fände den Ordner sonst schon vor.
    private fun copy(
        source: Design,
        target: Path,
    ) {
        try {
            target.createDirectories()
            DesignFolder.copy(source, target)
        } catch (e: IOException) {
            target.toFile().deleteRecursively()
            val reason = if (e is FileSystemException) e.reason ?: e.message else e.message
            throw CliktError("Das Design ließ sich nicht nach $target kopieren: $reason")
        }
    }
}
