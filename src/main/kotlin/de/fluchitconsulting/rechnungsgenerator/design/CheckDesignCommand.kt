package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import de.fluchitconsulting.rechnungsgenerator.core.accepted.AcceptedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.accepted.Verdict
import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.pdf.InvoicePdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Typesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.BuiltInPdfAValidator
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createTempDirectory

/**
 * `design pruefen`: setzt jede mitgelieferte Beispielrechnung im Design, als PDF/A-1b und als E-Rechnung, denn
 * PDF/A-3u kann anders brechen (#624). Geprüft wird wie bei `erzeuge`: PDF/A und das Pflichtangaben-Netz.
 */
internal class CheckDesignCommand(
    private val typesetterFor: TypesetterFactory,
    private val examples: List<String>,
) : CoreCliktCommand(name = "pruefen") {
    override fun help(context: Context) =
        "Setzt die mitgelieferten Beispielrechnungen im Design und prüft PDF/A und Pflichtangaben. Rechnungssteller " +
            "der Beispiele ist eine fiktive Firma; aus den Stammdaten zählt nur, wo die eigenen Designs liegen."

    private val name by argument("name", help = "Das Design; ohne Angabe das aus den Stammdaten").optional()

    private val configFile by sellerConfigOption()

    override fun run() {
        val typesetter = typesetterFor(BuiltInPdfAValidator)
        typesetter.checkAvailable()

        val sellerConfig = sellerConfigOf(configFile)
        val design = name?.let { OwnDesigns.designNamed(sellerConfig, it) } ?: YamlLoader.loadSellerConfig(sellerConfig).design
        OwnDesigns.shadowWarning(sellerConfig, design)?.let { echo(it, err = true) }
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
        examples.filter { example ->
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
        val invoicePdf = InvoicePdf.of(accepted, eInvoice = zugferd)
        val label = "$example (${invoicePdf.profile.label})"
        val problems =
            inWorkDir { dir ->
                try {
                    val typesetPdf = invoicePdf.typeset(typesetter, dir)
                    if (!typesetPdf.validation.valid) return@inWorkDir listOf(typesetPdf.validation.describe())
                    invoicePdf.gapsIn(typesetPdf).map { it.describe() }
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
    }
}

/** Je Rechnungsart, die Steuerkategorien mit eigenem Grund, mehrere Seiten, Skonto, Sprache und Währung. */
internal val EXAMPLES =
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
