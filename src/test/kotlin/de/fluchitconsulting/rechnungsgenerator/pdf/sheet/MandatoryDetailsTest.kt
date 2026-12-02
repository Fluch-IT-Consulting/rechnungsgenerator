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

// Das Blatt ohne die Zeilen, die [line] trifft; eine Seite wie das Original.
private fun Sheet.without(line: (String) -> Boolean) = Sheet(listOf(lines.single().filterNot(line).joinToString("\n")))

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
    val check = Design.HELSINKI.manifest.check
    val sheet = Sheet.read(Path.of("src/test/resources/rechnung-a1b.pdf"))

    test("auf einer vollständigen Rechnung findet das Netz keine Lücke") {
        withClue(sheet.text) { MandatoryDetails.gapsIn(sheet, calculated, check).shouldBeEmpty() }
    }

    test("fehlt eine Angabe, nennt die Lücke sie samt jeder erwarteten Schreibweise") {
        val withoutVatId = sheet.without { "USt-IdNr." in it }

        val gap = MandatoryDetails.gapsIn(withoutVatId, calculated, check).single()

        gap.detail to gap.kind shouldBe ("Steuernummer oder USt-IdNr." to Gap.Kind.Missing)
        listOf("DE123456788", "DE 123 456 788", "257/123/45678").forEach { gap.expected shouldContain it }
    }

    test("jede Lücke auf einmal, nicht nur die erste") {
        val withoutBank = sheet.without { "IBAN" in it || "BIC" in it }

        MandatoryDetails.gapsIn(withoutBank, calculated, check).map { it.detail to it.kind } shouldContainAll
            listOf("IBAN" to Gap.Kind.Missing, "BIC" to Gap.Kind.Missing)
    }

    test("steht ein Satz auf keiner Seite vollständig, hat auch diese Lücke Gegenstand und Art") {
        val closingLine = calculated.config.closingLine(calculated.invoice.language)
        val twoPagesWithoutClosingLine = Sheet(listOf(sheet.text.replace(closingLine, ""), ""))

        MandatoryDetails.gapsIn(twoPagesWithoutClosingLine, calculated, check).map { it.detail to it.kind } shouldContain
            ("Schlusssatz" to Gap.Kind.Incomplete)
    }
})
