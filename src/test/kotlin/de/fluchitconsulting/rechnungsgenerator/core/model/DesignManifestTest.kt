package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private fun manifest(
    languages: String = "[de-DE]",
    pageNumber: String = "Seite <<SEITE>> von <<SEITEN>>",
    extra: String = "",
) = """
    vertrag: ${DesignContractVersions.CURRENT}
    sprachen: $languages
    waehrungen: [EUR]
    pruefung:
      woerter:
        de-DE:
          faelligkeit: Zahlbar bis
          rabatt: Rabatt
          fortsetzung: Fortsetzung
          seitenzahl: $pageNumber
          einzelpreis: Einzelpreis
    $extra
    """.trimIndent()

private fun parse(text: String) =
    YamlLoader.parseDesignManifest(
        DesignName.of("muster"),
        SourceText("muster/design.yaml", text),
    )

/** #621 */
class DesignManifestTest : FunSpec({

    test("ein vollständiges Manifest; was fehlen darf, fehlt als null") {
        val words = parse(manifest()).mandatoryDetailsHints.words.getValue(Language.GERMAN)

        words.dueDateLabel shouldBe "Zahlbar bis"
        words.bankHeading shouldBe null
        words.greeting shouldBe null
        parse(manifest()).mandatoryDetailsHints.paymentTermBeforeClosingLine shouldBe false
    }

    test("die Seitenzahl setzt Seite und Seitenzahl ein") {
        parse(manifest())
            .mandatoryDetailsHints.words
            .getValue(Language.GERMAN)
            .pageNumber
            .of(2, 3) shouldBe "Seite 2 von 3"
    }

    test("eine Seitenzahl ohne beide Platzhalter wird abgelehnt") {
        shouldThrow<InputFileException> { parse(manifest(pageNumber = "Seite <<SEITE>>")) }.message!! shouldContain "<<SEITEN>>"
        shouldThrow<InputFileException> { parse(manifest(pageNumber = "<<SEITE>>/<<GESAMT>>")) }.message!! shouldContain "<<GESAMT>>"
    }

    test("eine Sprache ohne Wörter wird abgelehnt") {
        val error = shouldThrow<InputFileException> { parse(manifest(languages = "[de-DE, en-GB]")) }

        error.message!! shouldContain "muster/design.yaml"
        error.message!! shouldContain "en-GB"
    }

    test("ein Design ohne Sprache wird abgelehnt") {
        shouldThrow<InputFileException> { parse(manifest(languages = "[]")) }.message!! shouldContain "sprachen"
    }

    test("ein Design ohne Währung wird abgelehnt") {
        val error = shouldThrow<InputFileException> { parse(manifest().replace("waehrungen: [EUR]", "waehrungen: []")) }

        error.message!! shouldContain "waehrungen"
    }

    // #622: Ein Design für einen anderen Vertrag erfährt, was sich geändert hat, nicht welcher Schlüssel fehlt.
    test("der Vertrag zählt vor allen anderen Schlüsseln") {
        val other = DesignContractVersions.CURRENT + 1
        val text = manifest().replace("vertrag: ${DesignContractVersions.CURRENT}", "vertrag: $other").replace("waehrungen: [EUR]\n", "")

        shouldThrow<InputFileException> { parse(text) }.message!! shouldContain "Version $other"
    }

    test("ein unbekannter Schlüssel wird abgelehnt") {
        shouldThrow<InputFileException> { parse(manifest(extra = "farbe: blau")) }.message!! shouldContain "farbe"
    }

    // Vertrag 0 kennt keine Übergangszeit: Ein Design mit dem Schlüssel von vor #670 scheitert an genau ihm.
    test("der alte Schlüssel zahlungsfrist-vor-schlusssatz wird abgelehnt und genannt (#670)") {
        val old = manifest().replace("pruefung:\n", "pruefung:\n  zahlungsfrist-vor-schlusssatz: true\n")

        shouldThrow<InputFileException> { parse(old) }.message!! shouldContain "zahlungsfrist-vor-schlusssatz"
    }
})
