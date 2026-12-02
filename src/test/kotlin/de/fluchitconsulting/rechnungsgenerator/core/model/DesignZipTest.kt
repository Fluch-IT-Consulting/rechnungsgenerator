package de.fluchitconsulting.rechnungsgenerator.core.model

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

private fun zip(vararg names: String): Path =
    zipWith(createTempDirectory("design-zip").resolve("havana.zip"), names.associateWith { "x".toByteArray() })

/** #698 */
class DesignZipTest : FunSpec({

    test("ein ZIP mit Dateien und Ordnern geht durch") {
        val zip = zip("havana/", "havana/design.yaml", "havana/dateien/schrift.otf", "__MACOSX/havana/._design.yaml")

        shouldNotThrowAny { DesignZip.check(zip) }
    }

    context("ein Eintrag, der aus dem ZIP hinauszeigt, wird abgelehnt") {
        withData("../vorlage.tex", "havana/../../vorlage.tex", "/etc/vorlage.tex", "..\\vorlage.tex", "C:/vorlage.tex") { name ->
            val zip = zip("design.yaml", name)

            val error = shouldThrow<InputFileException> { DesignZip.check(zip) }

            error.message!! shouldStartWith "$zip: $name zeigt aus dem ZIP hinaus."
        }
    }

    test("ein Name, der nur mit zwei Punkten beginnt, ist kein Schritt hinaus") {
        shouldNotThrowAny { DesignZip.check(zip("..vorlage.tex", "dateien/schrift..otf")) }
    }

    test("ein symbolischer Link wird abgelehnt, obwohl das ZIP-Dateisystem ihn als Datei zeigte") {
        val zip = zip("design.yaml", "dateien/schrift.otf").also { it.markAsSymbolicLink("dateien/schrift.otf") }

        val error = shouldThrow<InputFileException> { DesignZip.check(zip) }

        error.message!! shouldStartWith "$zip: dateien/schrift.otf ist ein symbolischer Link."
    }

    test("ein verschlüsselter Eintrag wird abgelehnt") {
        val zip = zip("design.yaml", "vorlage.tex").also { it.markAsEncrypted("vorlage.tex") }

        val error = shouldThrow<InputFileException> { DesignZip.check(zip) }

        error.message!! shouldStartWith "$zip: vorlage.tex ist verschlüsselt."
    }

    test("eine Datei, die kein ZIP ist, nennt die Meldung beim Namen") {
        val file = createTempDirectory("design-zip").resolve("havana.zip").also { it.writeText("kein ZIP") }

        val error = shouldThrow<InputFileException> { DesignZip.check(file) }

        error.message shouldBe "$file ist kein lesbares ZIP: kein Zentralverzeichnis."
    }
})
