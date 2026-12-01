package de.fluchitconsulting.rechnungsgenerator.generate.sheet

import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import java.nio.file.Path

// Das Blatt ohne die Zeilen, die [line] trifft; eine Seite wie das Original.
private fun Sheet.without(line: (String) -> Boolean) = Sheet(listOf(lines.single().filterNot(line).joinToString("\n")))

/**
 * #623, ohne LuaLaTeX: an `rechnung-a1b.pdf`, gesetzt aus `rechnung.yaml` mit helsinki. Das volle Netz über jede
 * Rechnungsart, Sprache und Währung läuft in `generate.typesetting` mit Tag `Toolchain`.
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

    test("fehlt eine Angabe, nennt die Lücke sie samt der erwarteten Schreibweise") {
        val withoutVatId = sheet.without { "USt-IdNr." in it }

        MandatoryDetails.gapsIn(withoutVatId, calculated, check) shouldContainExactly
            listOf("Steuernummer oder USt-IdNr.: „DE123456788“ oder „DE 123 456 788“ oder „257/123/45678“ steht nicht im PDF")
    }

    test("jede Lücke auf einmal, nicht nur die erste") {
        val withoutBank = sheet.without { "IBAN" in it || "BIC" in it }

        MandatoryDetails.gapsIn(withoutBank, calculated, check).map { it.substringBefore(':') } shouldContainAll listOf("IBAN", "BIC")
    }
})
