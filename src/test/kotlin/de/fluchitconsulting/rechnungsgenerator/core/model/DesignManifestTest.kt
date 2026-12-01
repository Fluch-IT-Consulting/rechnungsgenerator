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
    vertrag: 0
    sprachen: $languages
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

private fun parse(text: String) = YamlLoader.parseDesignManifest(SourceText("muster/design.yaml", text))

/** #621 */
class DesignManifestTest : FunSpec({

    test("ein vollständiges Manifest; was fehlen darf, fehlt als null") {
        val words = parse(manifest()).check.words.getValue(Language.GERMAN)

        words.dueDateLabel shouldBe "Zahlbar bis"
        words.bankHeading shouldBe null
        words.greeting shouldBe null
        parse(manifest()).check.paymentTermBeforeClosingLine shouldBe false
    }

    test("die Seitenzahl setzt Seite und Seitenzahl ein") {
        parse(manifest())
            .check.words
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

    test("ein unbekannter Schlüssel wird abgelehnt") {
        shouldThrow<InputFileException> { parse(manifest(extra = "farbe: blau")) }.message!! shouldContain "farbe"
    }
})
