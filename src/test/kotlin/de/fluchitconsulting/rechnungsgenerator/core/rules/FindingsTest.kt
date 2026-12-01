package de.fluchitconsulting.rechnungsgenerator.core.rules

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

// Hält das Format von describe() fest, nicht den Wortlaut einer Regel: Die Meldungen sind erfunden (#615).
class FindingsTest : FunSpec({

    test("ein Befund zur ganzen Rechnung ist nur seine Meldung") {
        Finding(Rule.GESAMTBETRAG_NULL, Subject.WholeInvoice, "Eine Meldung.").describe() shouldBe "Eine Meldung."
    }

    test("ein Befund zu einer Position nennt sie ab 1 gezählt und mit Namen") {
        Finding(Rule.MENGE_NULL, Subject.Item(index = 1, name = "Beratung"), "Eine Meldung.").describe() shouldBe
            "Position 2 (Beratung): Eine Meldung."
    }
})
