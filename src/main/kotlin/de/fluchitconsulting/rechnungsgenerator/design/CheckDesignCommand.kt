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
import de.fluchitconsulting.rechnungsgenerator.core.model.Invoice
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.SellerConfig
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.model.packagedResource
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import de.fluchitconsulting.rechnungsgenerator.pdf.CurrencySample
import de.fluchitconsulting.rechnungsgenerator.pdf.InvoicePdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LatexFailedException
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetPdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Typesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.BuiltInPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAProfile
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createTempDirectory

/**
 * `design pruefen`: setzt jede mitgelieferte Beispielrechnung im Design, in jeder seiner Sprachen, als PDF/A-1b und
 * als E-Rechnung, denn PDF/A-3u kann anders brechen (#624); dazu je Sprache die Zeichenprobe seiner Währungen (#664).
 * Geprüft wird wie bei `erzeuge`: PDF/A und das Pflichtangaben-Netz. Je Sprache setzt es ein Blatt vorweg; scheitert
 * daran lualatex, hört es auf (#697).
 */
internal class CheckDesignCommand(
    private val typesetterFor: TypesetterFactory,
    private val examples: List<String>,
) : CoreCliktCommand(name = "pruefen") {
    override fun help(context: Context) =
        "Setzt die mitgelieferten Beispielrechnungen in jeder Sprache des Designs und je Sprache eine Probe seiner " +
            "Währungszeichen, und prüft PDF/A und Pflichtangaben. Rechnungssteller der Beispiele ist eine fiktive " +
            "Firma; aus den Stammdaten zählt nur, wo die eigenen Designs liegen."

    private val name by argument("name", help = "Das Design; ohne Angabe das aus den Stammdaten").optional()

    private val configFile by sellerConfigOption()

    override fun run() {
        val typesetter = typesetterFor(BuiltInPdfAValidator)
        typesetter.checkAvailable()

        val sellerConfig = sellerConfigOf(configFile)
        val design =
            name?.let { OwnDesigns.designNamed(sellerConfig, it) }
                ?: OwnDesigns.ofSellerConfig(sellerConfig, YamlLoader.loadSellerConfig(sellerConfig))
        OwnDesigns.shadowWarning(sellerConfig, design)?.let { echo(it, err = true) }
        val config = YamlLoader.parseSellerConfig(resource(SELLER_CONFIG))

        // Jede Sprache hat ihre Zeichenprobe, und YamlLoader lehnt leere sprachen und waehrungen ab: So setzt jedes
        // Design mindestens ein Blatt, auch wenn kein Beispiel in seine Sprachen und Währungen passt (#664).
        val sheets = examplesIn(config, design) + currencySamplesIn(config, design)
        val vorlauf = vorlaufOf(sheets, design, typesetter)
        val failures =
            sheets.mapNotNull { sheet ->
                when (sheet) {
                    is Planned.Rejected -> sheet.failure
                    is Planned.Proof -> if (sheet in vorlauf) vorlauf[sheet] else check(typesetter, sheet)
                }
            }
        if (failures.isNotEmpty()) {
            throw ToolchainException("Das Design $design besteht die Prüfung nicht:\n\n" + failures.joinToString("\n\n"))
        }
        echo("Das Design $design besteht die Prüfung.")
    }

    /**
     * Je Sprache das erste PDF/A-1b-Blatt, gesetzt wie jedes andere. Bricht lualatex ab oder hängt, träfe das meist
     * jedes weitere Blatt dieser Sprache: Dann hört das Kommando auf (#697).
     */
    private fun vorlaufOf(
        sheets: List<Planned>,
        design: Design,
        typesetter: Typesetter,
    ): Map<Planned.Proof, String?> {
        val proofs = sheets.filterIsInstance<Planned.Proof>()
        return design.manifest.languages
            .mapNotNull { language -> proofs.firstOrNull { it.language == language && it.profile == PdfAProfile.PDFA_1B } }
            .associateWith { proof ->
                try {
                    check(typesetter, proof, abortsOnLatexFailure = true)
                } catch (e: LatexFailedException) {
                    throw ToolchainException(
                        "Das Design $design besteht die Prüfung nicht. Schon ${proof.label} lässt sich nicht setzen, " +
                            "die übrigen Blätter bleiben ungesetzt:\n\n${e.message}",
                        e,
                    )
                }
            }
    }

    // Jedes Beispiel im geprüften Design, auch wenn es selbst `design` nennt (#701).
    private fun examplesIn(
        config: SellerConfig,
        design: Design,
    ): List<Planned> =
        examples.flatMap { example ->
            val invoice = YamlLoader.parseInvoice(resource("$example.yaml"))
            languagesOf(invoice, design).flatMap { language ->
                val label = "$example ${language.tag}"
                accept(label, CalculatedInvoice(invoice.copy(language = language), config), design) { accepted ->
                    listOf(false, true).map { zugferd ->
                        val invoicePdf = InvoicePdf.of(accepted, eInvoice = zugferd)
                        Planned.Proof(label, language, invoicePdf.profile, invoicePdf::typeset) { typesetPdf ->
                            invoicePdf.gapsIn(typesetPdf).map { it.describe() }
                        }
                    }
                }
            }
        }

    // Was das Design nicht spricht oder setzt, lehnt schon erzeuge ab; dafür gibt es nichts zu prüfen. Ein Beispiel
    // ohne `sprache` steht auf Deutsch, seine Freitexte passen in jede Sprache; eines mit Sprache gilt nur ihr (#664).
    private fun languagesOf(
        invoice: Invoice,
        design: Design,
    ): List<Language> {
        val manifest = design.manifest
        val candidates = if (invoice.language == Language.GERMAN) Language.entries else listOf(invoice.language)
        return if (invoice.currency in manifest.currencies) manifest.languages.filter { it in candidates } else emptyList()
    }

    // Die Grundlage ohne Umsatzsteuer, so braucht sie in keiner Währung einen Kurs (ADR-0027); vom Blatt bleibt nur die Präambel.
    private fun currencySamplesIn(
        config: SellerConfig,
        design: Design,
    ): List<Planned> {
        val currencies = design.manifest.currencies
        val base = YamlLoader.parseInvoice(resource("$SAMPLE_BASE.yaml"))
        return design.manifest.languages.flatMap { language ->
            val label = "Zeichenprobe ${language.tag}"
            val invoice = base.copy(language = language, currency = currencies.first())
            accept(label, CalculatedInvoice(invoice, config), design) { accepted ->
                val sample = CurrencySample.of(accepted, currencies)
                listOf(Planned.Proof(label, language, sample.profile, sample::typeset, sample::deviationsIn))
            }
        }
    }

    private fun accept(
        label: String,
        calculated: CalculatedInvoice,
        design: Design,
        proofs: (AcceptedInvoice) -> List<Planned>,
    ): List<Planned> =
        when (val verdict = AcceptedInvoice.check(calculated, design)) {
            is Verdict.Accepted -> {
                proofs(verdict.invoice)
            }
            is Verdict.Rejected -> {
                val aborts = verdict.aborts.joinToString("\n") { it.describe() }
                listOf(Planned.Rejected("$label: Die Beispielrechnung wird abgelehnt:\n$aborts"))
            }
        }

    /**
     * `null`, wenn das Blatt besteht; sonst, woran es scheitert. Die Zeile je Blatt geht auf stdout. Eine
     * [LatexFailedException] wirft es mit [abortsOnLatexFailure] weiter, statt sie als Befund zu sammeln.
     */
    private fun check(
        typesetter: Typesetter,
        proof: Planned.Proof,
        abortsOnLatexFailure: Boolean = false,
    ): String? {
        val problems =
            inWorkDir { dir ->
                try {
                    val typesetPdf = proof.typeset(typesetter, dir)
                    if (!typesetPdf.validation.valid) return@inWorkDir listOf(typesetPdf.validation.describe())
                    proof.problemsIn(typesetPdf)
                } catch (e: ToolchainException) {
                    if (abortsOnLatexFailure && e is LatexFailedException) throw e
                    listOf(e.message.orEmpty())
                }
            }
        echo("${proof.label}: " + if (problems.isEmpty()) "in Ordnung" else "${problems.size} Befund(e)")
        return if (problems.isEmpty()) null else "${proof.label}:\n" + problems.joinToString("\n") { "  $it" }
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

    private fun resource(name: String): String = packagedResource("/$FOLDER/$name").readText()

    /** Was `design pruefen` setzen will: ein Blatt, oder ein Beispiel, das schon die Regeln ablehnen. */
    private sealed interface Planned {
        class Rejected(
            val failure: String,
        ) : Planned

        class Proof(
            sheet: String,
            val language: Language,
            val profile: PdfAProfile,
            val typeset: (Typesetter, Path) -> TypesetPdf,
            val problemsIn: (TypesetPdf) -> List<String>,
        ) : Planned {
            val label = "$sheet (${profile.label})"
        }
    }

    private companion object {
        const val FOLDER = "beispiele"

        const val SELLER_CONFIG = "stammdaten.yaml"

        const val SAMPLE_BASE = "reverse-charge"
    }
}

/** Je Rechnungsart, Reverse Charge, mehrere Seiten, Skonto, Sprache und Währung. K und G setzt die Vorlage wie AE (#664). */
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
