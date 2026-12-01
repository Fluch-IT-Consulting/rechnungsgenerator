package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.PrintHelpMessage
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import de.fluchitconsulting.rechnungsgenerator.core.model.Root
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import java.nio.file.Path

/** `rechnungsgenerator design`: was ein Design betrifft (#619). Ohne Unterkommando die Hilfe. */
class DesignCommand(
    typesetterFor: TypesetterFactory = ::LuaLatexTypesetter,
    // Ein Test mit LuaLaTeX setzt nicht alle: Jedes Beispiel in jedem Design hält schon das Netz im Build.
    examples: List<String> = EXAMPLES,
) : CoreCliktCommand(name = "design") {
    override val invokeWithoutSubcommand = true

    init {
        subcommands(NewDesignCommand(), ListDesignsCommand(), CheckDesignCommand(typesetterFor, examples))
    }

    override fun help(context: Context) = "Legt ein eigenes Design an, zeigt die Designs oder prüft eines."

    override fun run() {
        if (currentContext.invokedSubcommand == null) throw PrintHelpMessage(currentContext, statusCode = 1)
    }
}

// Ohne Angabe ab dem Arbeitsverzeichnis gesucht: Es gibt keine Rechnungsdatei, von der aus zu suchen wäre.
internal fun CoreCliktCommand.sellerConfigOption() =
    option(
        "-s",
        "--stammdaten",
        help = "Stammdaten, neben denen die eigenen Designs liegen; ohne Angabe aus der Wurzel über dem Arbeitsverzeichnis",
    ).path(mustExist = true, canBeDir = false)

internal fun sellerConfigOf(configFile: Path?): Path =
    configFile ?: Root.of(Path.of("").toAbsolutePath().resolve(Root.SELLER_CONFIG)).sellerConfig
