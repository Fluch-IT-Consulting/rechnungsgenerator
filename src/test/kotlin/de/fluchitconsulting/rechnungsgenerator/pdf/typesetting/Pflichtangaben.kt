package de.fluchitconsulting.rechnungsgenerator.pdf.typesetting

import de.fluchitconsulting.rechnungsgenerator.core.accepted.accepted
import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignCheck
import de.fluchitconsulting.rechnungsgenerator.core.model.TaxCategory
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import de.fluchitconsulting.rechnungsgenerator.core.values.Money
import de.fluchitconsulting.rechnungsgenerator.pdf.render.DesignFolder
import de.fluchitconsulting.rechnungsgenerator.pdf.render.InvoiceRenderer
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.MandatoryDetails
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Sheet
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Spelling
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.ExternalTool
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.LuaLatex
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import de.fluchitconsulting.rechnungsgenerator.core.model.Design as BuiltInDesign

/**
 * Was das Netz über ein Design wissen muss, steht in dessen `design.yaml` (#621).
 *
 * [pages] ist nachgemessen, nicht hergeleitet (#337); eine Datei ohne Eintrag
 * hat genau eine Seite.
 */
data class Design(
    val name: String,
    val sellerConfig: Path,
    val pages: Map<String, Int>,
) {
    val check: DesignCheck =
        DesignFolder.builtIn(checkNotNull(BuiltInDesign.BUILT_IN.find { it.name == name })).manifest.check
}

/**
 * Setzt die Beispiele zu echten PDFs und lässt das Pflichtangaben-Netz aus `pdf.sheet` über sie laufen (#623).
 * Hier steht nur, was je Beispiel nachgemessen ist, etwa die Seitenzahl.
 *
 * Auf vier Testklassen verteilt, weil Gradle Klassen auf die Forks verteilt (#434).
 */
class PflichtangabenRun {
    val workDir: Path = createTempDirectory("rechnungsgenerator-pflichtangaben")
    private val run = ToolchainRun(workDir)
    val sellerConfig: Path = Path.of("src/test/resources/stammdaten.yaml")

    // Das Logo mit absolutem Pfad: Diese Stammdaten liegen im Temp-Verzeichnis (#198).
    fun sellerConfigWith(
        design: String,
        logo: Boolean = false,
        withManagingDirector: Boolean = true,
    ): Path {
        val logoEntry = if (logo) "logo: ${Path.of("src/test/resources/logo.tex").toAbsolutePath()}\n" else ""
        val lines = sellerConfig.readLines().filter { withManagingDirector || !it.startsWith("geschaeftsfuehrer:") }
        val name = "stammdaten-$design" + (if (logo) "-logo" else "") + (if (withManagingDirector) "" else "-einzel")
        return workDir.resolve("$name.yaml").also {
            it.writeText(lines.joinToString("\n", postfix = "\n") + "design: $design\n" + logoEntry)
        }
    }

    /** Stammdaten mit einer Kopie von [design] als eigenem Design: Bei ihm prüft schon `erzeuge` mit dem Netz (ADR-0036). */
    fun sellerConfigWithCopyOf(design: Design): Path {
        val name = "eigen-${design.name}"
        val copy = workDir.resolve("$name/designs/$name").createDirectories()
        Path
            .of(
                "src/main/resources/designs/${design.name}",
            ).listDirectoryEntries()
            .forEach { it.copyTo(copy.resolve(it.name), overwrite = true) }
        return workDir.resolve("$name/stammdaten.yaml").also { it.writeText(sellerConfig.readText() + "design: $name\n") }
    }

    val designs =
        listOf(
            Design(
                name = "helsinki",
                // Mit Logo, damit veraPDF es unter jeder Rechnungsart prüft.
                sellerConfig = sellerConfigWith("helsinki", logo = true),
                pages =
                    mapOf(
                        "viele-positionen" to 3,
                        "schluss-an-der-seitengrenze" to 3,
                        "befreiungsgrund-an-der-seitengrenze" to 3,
                        "englische-rechnung" to 2,
                    ),
            ),
            Design(
                name = "prag",
                sellerConfig = sellerConfigWith("prag", logo = true),
                pages =
                    mapOf(
                        "viele-positionen" to 3,
                        "schluss-an-der-seitengrenze" to 3,
                        "befreiungsgrund-an-der-seitengrenze" to 3,
                    ),
            ),
        )

    fun typesetAndCheck(
        file: String,
        design: Design,
        sellerConfig: Path,
        targetName: String,
        input: Path = Path.of("src/test/resources/$file.yaml"),
    ): Typeset {
        val calculated = CalculatedInvoice(YamlLoader.loadInvoice(input), YamlLoader.loadSellerConfig(sellerConfig))

        val (pdf, output) = run.generate(file, targetName = targetName, input = input, sellerConfig = sellerConfig)
        withClue(output.joinToString("\n")) { output shouldContain "PDF/A-1b: gültig" }

        // Keine Lesezeichen (#321), je Design geprüft: Eine Vorlage kann hyperref
        // noch umstellen. ISO-8859-1, weil es jedes Byte auf ein Zeichen abbildet.
        val bytes = String(pdf.readBytes(), Charsets.ISO_8859_1)
        val sheet = Sheet.read(pdf)
        assertSoftly {
            withClue("Seitenzahl") { sheet.pages shouldBe (design.pages[file] ?: 1) }
            // Als Wahrheitswert: shouldContain druckte das ganze PDF in die Meldung.
            withClue("/PageMode/UseNone fehlt im PDF") { ("/PageMode/UseNone" in bytes) shouldBe true }
            withClue("/Outlines steht im PDF") { ("/Outlines" in bytes) shouldBe false }
            // #480, #493: Beides meldet das Kommando nur als Hinweis.
            output.filter { "über den Rand" in it } shouldBe emptyList()
            output.filter { "noch einen weiteren" in it } shouldBe emptyList()
            withClue("Zurückgelesen:\n${sheet.text}") { MandatoryDetails.gapsIn(sheet, calculated, design.check) shouldBe emptyList() }
        }
        return Typeset(calculated, sheet)
    }

    /**
     * Die Zeichenprobe (#479): je Währung eine Zeile mit einem positiven und
     * einem negativen Betrag, gesetzt mit Grundlage, Schrift und Sprachdatei
     * des Designs – ein Lauf je Sprachdatei, gleich wie viele Währungen es
     * gibt. Die Präambel kommt vom Renderer, abgeschrieben prüfte die Probe
     * eine andere Vorlage.
     */
    fun typesetCurrencySample(
        design: Design,
        language: Language,
    ): List<String> {
        val input = workDir.resolve("zeichenprobe-${language.tag}.yaml")
        input.writeText("sprache: ${language.tag}\n" + Path.of("src/test/resources/rechnung.yaml").readText())
        val calculated = CalculatedInvoice(YamlLoader.loadInvoice(input), YamlLoader.loadSellerConfig(design.sellerConfig))
        val rendered = InvoiceRenderer.render(calculated.accepted()).sources

        val amounts = listOf(Money("1000.00"), Money("-200.00"))
        val body =
            Currency.entries.joinToString("\n") { currency ->
                val row = amounts.joinToString("\\quad") { "\\betrag{${it.value.toPlainString()}}" }
                "\\begingroup\\def\\waehrung{${currency.name}}$row\\endgroup\\par"
            }
        val tex =
            rendered.tex.substringBefore("\\begin{document}") +
                "\\begin{document}\n\\thispagestyle{empty}\n$body\n\\end{document}\n"
        val sources = PdfSources(tex, rendered.xmpMetadata, rendered.creationDate, rendered.files)
        // Ein eigenes Verzeichnis je Lauf: Die Sprachdatei heißt in jedem Design gleich.
        val pdf =
            LatexCompiler(LuaLatex(ExternalTool))
                .compile(createTempDirectory(workDir, "zeichenprobe"), "zeichenprobe-${design.name}-${language.tag}", sources)
                .pdf

        val lines = Sheet.read(pdf).lines.single()
        lines shouldBe
            Currency.entries.map { currency ->
                val spelling = Spelling(language, currency)
                amounts.joinToString(" ") { spelling.withSymbol(it) }
            }
        return lines
    }
}

data class Typeset(
    val calculated: CalculatedInvoice,
    val sheet: Sheet,
)

// Für die Sonderfälle, die über MandatoryDetails hinaus etwas Bestimmtes erwarten.
fun Sheet.shows(
    detail: String,
    vararg spellings: String,
) = withClue("$detail: keine der Schreibweisen ${spellings.toList()} im Text\n$text") { contains(*spellings) shouldBe true }

fun Sheet.lacks(
    detail: String,
    vararg spellings: String,
) = withClue("$detail: ${spellings.toList()} steht im Text, sollte aber fehlen\n$text") { contains(*spellings) shouldBe false }

// Abgeschrieben, nicht aus `TaxCategory` gelesen, sonst sähe verify einen
// falschen Wortlaut als richtig an (#427).
fun defaultReasonOnSheet(
    category: TaxCategory,
    language: Language,
): String {
    val (german, english) =
        when (category) {
            TaxCategory.REVERSE_CHARGE -> {
                "Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)" to "Reverse charge"
            }
            TaxCategory.INTRA_COMMUNITY -> {
                "Steuerfreie innergemeinschaftliche Lieferung" to "Exempt intra-Community supply of goods"
            }
            TaxCategory.EXPORT -> {
                "Steuerfreie Ausfuhrlieferung" to "Exempt export of goods"
            }
            TaxCategory.STANDARD, TaxCategory.ZERO_RATED, TaxCategory.EXEMPT, TaxCategory.OUT_OF_SCOPE -> {
                error(
                    "$category bringt keinen Grund mit",
                )
            }
        }
    return when (language) {
        Language.GERMAN -> german
        Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> english
    }
}
