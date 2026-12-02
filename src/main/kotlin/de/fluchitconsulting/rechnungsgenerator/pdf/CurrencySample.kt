package de.fluchitconsulting.rechnungsgenerator.pdf

import de.fluchitconsulting.rechnungsgenerator.core.accepted.AcceptedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import de.fluchitconsulting.rechnungsgenerator.core.values.Money
import de.fluchitconsulting.rechnungsgenerator.pdf.render.InvoiceRenderer
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Sheet
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Spelling
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.PdfSources
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetPdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Typesetter
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAProfile
import java.nio.file.Path

/**
 * Die Zeichenprobe (#479): je Währung eine Zeile mit einem positiven und einem negativen Betrag, gesetzt mit
 * Grundlage, Schrift und Sprachdatei des Designs – ein Satz je Sprache, gleich wie viele Währungen. So steht jede
 * Währung auf einem geprüften Blatt, ohne eine Rechnung in ihr, die einen Kurs bräuchte (#664).
 */
class CurrencySample private constructor(
    val language: Language,
    private val currencies: List<Currency>,
    private val sources: PdfSources,
) {
    val profile: PdfAProfile get() = sources.pdfaProfile

    fun typeset(
        typesetter: Typesetter,
        workingDir: Path,
    ): TypesetPdf = typesetter.typeset(workingDir = workingDir, jobName = "zeichenprobe-${language.tag}", sources = sources)

    /** Die Zeilen, wie sie dastehen müssten, in der Reihenfolge der Währungen. */
    val expectedLines: List<String> =
        currencies.map { currency ->
            val spelling = Spelling(language, currency)
            AMOUNTS.joinToString(" ") { spelling.withSymbol(it) }
        }

    /** Je Währung, deren Zeile anders dasteht; dazu, was das Blatt darüber hinaus trägt. */
    fun deviationsIn(pdf: TypesetPdf): List<String> {
        val lines = Sheet.read(pdf.pdf).lines.flatten()
        val wrong =
            currencies.zip(expectedLines).mapIndexedNotNull { index, (currency, expected) ->
                val actual = lines.getOrNull(index)
                if (actual == expected) null else "$currency: erwartet „$expected“, gesetzt „${actual ?: ""}“"
            }
        val surplus = lines.drop(currencies.size).map { "Überzählig gesetzt: „$it“" }
        return wrong + surplus
    }

    companion object {
        private val AMOUNTS = listOf(Money("1000.00"), Money("-200.00"))

        /** Von [accepted] zählen Sprache und Design: Die Präambel kommt vom Renderer, abgeschrieben prüfte sie eine andere Vorlage. */
        fun of(
            accepted: AcceptedInvoice,
            currencies: List<Currency>,
        ): CurrencySample {
            val rendered = InvoiceRenderer.render(accepted).sources
            val body =
                currencies.joinToString("\n") { currency ->
                    val row = AMOUNTS.joinToString("\\quad") { "\\betrag{${it.value.toPlainString()}}" }
                    "\\begingroup\\def\\waehrung{${currency.name}}$row\\endgroup\\par"
                }
            val tex =
                rendered.tex.substringBefore("\\begin{document}") +
                    "\\begin{document}\n\\thispagestyle{empty}\n$body\n\\end{document}\n"
            val sources = PdfSources(tex, rendered.xmpMetadata, rendered.creationDate, rendered.files)
            return CurrencySample(accepted.calculated.invoice.language, currencies, sources)
        }
    }
}
