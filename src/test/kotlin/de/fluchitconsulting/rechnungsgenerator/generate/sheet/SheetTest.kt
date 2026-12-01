package de.fluchitconsulting.rechnungsgenerator.generate.sheet

import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path

/** #623; gelesen wird eine Rechnung, die LuaLaTeX mit helsinki gesetzt hat. */
class SheetTest : FunSpec({

    val sheet = Sheet.read(Path.of("src/test/resources/rechnung-a1b.pdf"))

    test("eine Seite, und auf ihr die Angaben der Rechnung") {
        sheet.pages shouldBe 1
        sheet.contains("Rechnung R26-042") shouldBe true
        sheet.pagesWith("IBAN: DE89 3704 0044 0532 0130 00") shouldBe setOf(1)
        sheet.pageWith("Gibt es nicht") shouldBe null
    }

    // Für das Netz zählt, ob die Angabe dasteht, nicht wo die Zeile umbricht (#213).
    test("ein gesperrter Spaltenkopf kommt am Stück zurück, und jeder Leerraum zählt als ein Leerzeichen") {
        sheet.contains("BETRAG") shouldBe true
        sheet.contains("Mit freundlichen\nGrüßen   Dr. Erika") shouldBe true
    }

    test("die Zeilen je Seite stehen einzeln und ohne Leerzeilen") {
        sheet.lines.single() shouldContain "Gesamtbetrag 9.921,63 €"
        sheet.lines.single().none { it.isBlank() } shouldBe true
    }

    test("das geschützte und das schmale Leerzeichen zählen wie jedes andere") {
        Sheet.normalize(" 8.337,50\u00A0€ und\u202F1\u2009000 ") shouldBe "8.337,50 € und 1 000"
    }

    test("was kein PDF ist, ist ein Fehler des Werkzeugs") {
        shouldThrow<ToolchainException> { Sheet.read(Path.of("src/test/resources/kein-pdf.pdf")) }.message!! shouldContain "kein-pdf.pdf"
    }
})
