package de.fluchitconsulting.rechnungsgenerator.pdf.sheet

import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path

// Das Blatt mit geänderten Zeilen; eine Seite wie das Original.
private fun Sheet.editLines(edit: (List<String>) -> List<String>) = Sheet(listOf(edit(lines.single()).joinToString("\n")))

private fun Sheet.withoutLines(line: (String) -> Boolean) = editLines { it.filterNot(line) }

/**
 * #623, ohne LuaLaTeX: an `rechnung-a1b.pdf`, gesetzt aus `rechnung.yaml` mit helsinki. Das volle Netz über jede
 * Rechnungsart, Sprache und Währung läuft in `pdf.typesetting` mit Tag `Toolchain`.
 */
class MandatoryDetailsTest : FunSpec({

    val calculated =
        CalculatedInvoice(
            YamlLoader.loadInvoice(Path.of("src/test/resources/rechnung.yaml")),
            YamlLoader.loadSellerConfig(Path.of("src/test/resources/stammdaten.yaml")),
        )
    val hints = Design.HELSINKI.manifest.mandatoryDetailsHints
    val sheet = Sheet.read(Path.of("src/test/resources/rechnung-a1b.pdf"))

    test("auf einer vollständigen Rechnung findet das Netz keine Lücke") {
        withClue(sheet.text) { MandatoryDetails.gapsIn(sheet, calculated, hints).shouldBeEmpty() }
    }

    test("fehlt eine Angabe, nennt die Lücke sie samt jeder erwarteten Schreibweise") {
        val withoutVatId = sheet.withoutLines { "USt-IdNr." in it }

        val gap = MandatoryDetails.gapsIn(withoutVatId, calculated, hints).single()

        gap.detail to gap.kind shouldBe ("Steuernummer oder USt-IdNr." to Gap.Kind.Missing)
        listOf("DE123456788", "DE 123 456 788", "257/123/45678").forEach { gap.expected shouldContain it }
    }

    test("jede Lücke auf einmal, nicht nur die erste") {
        val withoutBank = sheet.withoutLines { "IBAN" in it || "BIC" in it }

        MandatoryDetails.gapsIn(withoutBank, calculated, hints).map { it.detail to it.kind } shouldContainAll
            listOf("IBAN" to Gap.Kind.Missing, "BIC" to Gap.Kind.Missing)
    }

    test("steht ein Satz auf keiner Seite vollständig, hat auch diese Lücke Gegenstand und Art") {
        val closingLine = calculated.config.closingLine(calculated.invoice.language)
        val twoPagesWithoutClosingLine = Sheet(listOf(sheet.text.replace(closingLine, ""), ""))

        MandatoryDetails.gapsIn(twoPagesWithoutClosingLine, calculated, hints).map { it.detail to it.kind } shouldContain
            ("Schlusssatz" to Gap.Kind.Incomplete)
    }

    // #687: Ohne Rabatt darf ein Design die Spalte setzen und die Zellen leer lassen.
    test("ein Kopf der Rabattspalte ohne Rabatt ist keine Lücke") {
        val withDiscountColumn = sheet.editLines { lines -> lines.map { it.replace("EINZELPREIS BETRAG", "EINZELPREIS RABATT BETRAG") } }

        withDiscountColumn.text shouldContain "RABATT"
        MandatoryDetails.gapsIn(withDiscountColumn, calculated, hints).shouldBeEmpty()
    }

    // #665: Auf einem einseitigen Blatt steht kein Fortsetzungshinweis.
    context("ein Wort des Designs auch im Freitext der Rechnung") {
        val introduction = "Fortsetzung auf der nächsten Seite folgt die Aufstellung der Stunden."
        val withIntroduction = CalculatedInvoice(calculated.invoice.copy(introduction = introduction), calculated.config)
        val sheetWithIntroduction =
            sheet.editLines { lines ->
                lines.flatMap { if (it.startsWith("Rechnung ")) listOf(it, introduction) else listOf(it) }
            }

        test("im Freitext ist es keine Lücke") {
            MandatoryDetails.gapsIn(sheetWithIntroduction, withIntroduction, hints).shouldBeEmpty()
        }

        test("wo das Design es setzt, meldet das Netz es weiter") {
            val withContinuationNote = sheetWithIntroduction.editLines { it + "Fortsetzung auf der nächsten Seite" }

            MandatoryDetails.gapsIn(withContinuationNote, withIntroduction, hints).map { it.detail to it.kind } shouldBe
                listOf("Fortsetzungshinweis" to Gap.Kind.Unexpected)
        }
    }
})
