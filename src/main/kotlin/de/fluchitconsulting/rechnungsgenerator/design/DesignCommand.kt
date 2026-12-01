package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.PrintHelpMessage
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import de.fluchitconsulting.rechnungsgenerator.core.accepted.AcceptedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.accepted.Verdict
import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.Root
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.pdf.einvoice.CiiWriter
import de.fluchitconsulting.rechnungsgenerator.pdf.render.InvoiceRenderer
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.MandatoryDetails
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Sheet
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Typesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.BuiltInPdfAValidator
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createTempDirectory

/** `rechnungsgenerator design`: was ein Design betrifft (#619). Ohne Unterkommando die Hilfe. */
class DesignCommand(
    typesetterFor: TypesetterFactory = ::LuaLatexTypesetter,
) : CoreCliktCommand(name = "design") {
    override val invokeWithoutSubcommand = true

    init {
        subcommands(CheckDesignCommand(typesetterFor))
    }

    override fun help(context: Context) = "Prüft ein Design an mitgelieferten Beispielrechnungen."

    override fun run() {
        if (currentContext.invokedSubcommand == null) throw PrintHelpMessage(currentContext, statusCode = 1)
    }
}

/**
 * `design pruefen`: setzt jede mitgelieferte Beispielrechnung im Design, als PDF/A-1b und als E-Rechnung, denn
 * PDF/A-3u kann anders brechen (#624). Geprüft wird wie bei `erzeuge`: PDF/A und das Pflichtangaben-Netz.
 */
private class CheckDesignCommand(
    private val typesetterFor: TypesetterFactory,
) : CoreCliktCommand(name = "pruefen") {
    override fun help(context: Context) =
        "Setzt die mitgelieferten Beispielrechnungen im Design und prüft PDF/A und Pflichtangaben. Rechnungssteller " +
            "der Beispiele ist eine fiktive Firma; aus den Stammdaten zählt nur, wo die eigenen Designs liegen."

    private val name by argument("name", help = "Das Design; ohne Angabe das aus den Stammdaten").optional()

    // Ohne Angabe ab dem Arbeitsverzeichnis gesucht: Es gibt keine Rechnungsdatei, von der aus zu suchen wäre.
    private val configFile by option(
        "-s",
        "--stammdaten",
        help = "Stammdaten, neben denen die eigenen Designs liegen; ohne Angabe aus der Wurzel über dem Arbeitsverzeichnis",
    ).path(mustExist = true, canBeDir = false)

    override fun run() {
        val typesetter = typesetterFor(BuiltInPdfAValidator)
        typesetter.checkAvailable()

        val sellerConfig = configFile ?: Root.of(Path.of("").toAbsolutePath().resolve(Root.SELLER_CONFIG)).sellerConfig
        val design = name?.let { YamlLoader.loadDesign(sellerConfig, it) } ?: YamlLoader.loadSellerConfig(sellerConfig).design
        val config = YamlLoader.parseSellerConfig(resource(SELLER_CONFIG)).copy(design = design)

        val failures =
            examplesFor(design).flatMap { example ->
                val calculated = CalculatedInvoice(YamlLoader.parseInvoice(resource("$example.yaml")), config)
                listOf(false, true).mapNotNull { zugferd -> check(typesetter, example, calculated, zugferd) }
            }
        if (failures.isNotEmpty()) {
            throw ToolchainException("Das Design $design besteht die Prüfung nicht:\n\n" + failures.joinToString("\n\n"))
        }
        echo("Das Design $design besteht die Prüfung.")
    }

    // Was das Design nicht spricht oder setzt, lehnt schon erzeuge ab; dafür gibt es nichts zu prüfen.
    private fun examplesFor(design: Design): List<String> =
        EXAMPLES.filter { example ->
            val invoice = YamlLoader.parseInvoice(resource("$example.yaml"))
            invoice.language in design.manifest.languages && invoice.currency in design.manifest.currencies
        }

    /** `null`, wenn das Beispiel besteht; sonst, woran es scheitert. Die Zeile je Beispiel geht auf stdout. */
    private fun check(
        typesetter: Typesetter,
        example: String,
        calculated: CalculatedInvoice,
        zugferd: Boolean,
    ): String? {
        val accepted =
            when (val verdict = AcceptedInvoice.check(calculated)) {
                is Verdict.Accepted -> verdict.invoice
                is Verdict.Rejected -> return "$example: Die Beispielrechnung wird abgelehnt:\n${verdict.aborts.joinToString(
                    "\n",
                ) { it.describe() }}"
            }
        val rendered = InvoiceRenderer.render(accepted)
        val sources = if (zugferd) rendered.sources.withEInvoice(CiiWriter.write(accepted).toByteArray()) else rendered.sources
        val label = "$example (${sources.pdfaProfile.label})"
        val problems =
            inWorkDir { dir ->
                try {
                    val typesetPdf = typesetter.typeset(dir, accepted.fileBaseName, sources)
                    if (!typesetPdf.validation.valid) {
                        listOf(typesetPdf.validation.describe())
                    } else {
                        MandatoryDetails.gapsIn(Sheet.read(typesetPdf.pdf), calculated, calculated.config.design.manifest.check)
                    }
                } catch (e: ToolchainException) {
                    listOf(e.message.orEmpty())
                }
            }
        echo("$label: " + if (problems.isEmpty()) "in Ordnung" else "${problems.size} Befund(e)")
        return if (problems.isEmpty()) null else "$label:\n" + problems.joinToString("\n") { "  $it" }
    }

    // Es bleibt nichts liegen: Wer ein Beispiel ansehen will, setzt es mit erzeuge --arbeitsdateien-behalten.
    private fun <T> inWorkDir(block: (Path) -> T): T {
        val dir =
            try {
                createTempDirectory("rechnungsgenerator")
            } catch (e: IOException) {
                throw CliktError("Das Arbeitsverzeichnis für den Satz ließ sich nicht anlegen: ${e.message}")
            }
        try {
            return block(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun resource(name: String): String =
        checkNotNull(CheckDesignCommand::class.java.getResource("/$FOLDER/$name")) { "$name fehlt im Paket" }.readText()

    private companion object {
        const val FOLDER = "beispiele"

        const val SELLER_CONFIG = "stammdaten.yaml"

        /** Je Rechnungsart, die Steuerkategorien mit eigenem Grund, mehrere Seiten, Skonto, Sprache und Währung. */
        val EXAMPLES =
            listOf(
                "rechnung",
                "teilrechnung",
                "abschlagsrechnung",
                "schlussrechnung",
                "stornorechnung",
                "reverse-charge",
                "skonto",
                "viele-positionen",
                "englische-rechnung",
                "amerikanische-rechnung",
                "umsatzsteuer-in-dollar",
            )
    }
}
