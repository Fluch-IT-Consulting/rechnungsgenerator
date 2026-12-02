package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignContractVersions
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignName
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.SourceText
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.model.currencySymbolOf
import de.fluchitconsulting.rechnungsgenerator.core.model.manifestTextOf
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private val pragManifest = manifestTextOf(Design.PRAG)

private fun parse(manifest: String) = YamlLoader.parseDesignManifest(DesignName.of("prag"), SourceText("prag/design.yaml", manifest))

private fun pragFor(contract: String) = parse(pragManifest.replace("vertrag: ${DesignContractVersions.CURRENT}", "vertrag: $contract"))

/** #622 */
class DesignContractTest : FunSpec({

    test("der Abdruck des Vertrags gleicht dem seiner Version") {
        // Rot heißt: Der Vertrag hat sich geändert. Was dann zu tun ist, steht in CLAUDE.md („Vertrag der Designs“).
        withClue("Abdruck jetzt:\n" + DesignContract.fingerprint().joinToString("\n")) {
            DesignContractVersions.fingerprintOf(DesignContractVersions.CURRENT) shouldBe DesignContract.fingerprint()
        }
    }

    test("keine Währung und keine Sprache steht einzeln im Abdruck, sonst legte jede neue die eigenen Designs still") {
        // #663: Welche Währungen und Sprachen ein Design setzt, nennt seine design.yaml.
        val individually =
            Currency.entries.flatMap { listOf(it.name, "\\" + currencySymbolOf(it)) } +
                Language.entries.flatMap { listOf(it.tag, DesignFolder.languageFileOf(it)) }
        val words = DesignContract.fingerprint().flatMap { it.split(" ") }

        words.filter { it in individually }.shouldBeEmpty()
    }

    test("der Abdruck jeder früheren Version liegt bei, damit die Meldung ihre Änderungen nennen kann") {
        (0..DesignContractVersions.CURRENT).forEach { withClue(it) { DesignContractVersions.fingerprintOf(it).shouldNotBeNull() } }
    }

    test("jedes eingebaute Design ist für die jetzige Version geschrieben") {
        Design.BUILT_IN.forEach { withClue(it) { it.manifest.contract shouldBe DesignContractVersions.CURRENT } }
    }

    test("die Änderungen nennen, was neu ist und was entfällt") {
        val current = DesignContract.fingerprint()
        val old = current.drop(1) + "makro \\veraltet 2"

        DesignContractVersions.changes(old, current) shouldContainExactlyInAnyOrder
            listOf("neu: ${current.first()}", "entfällt: makro \\veraltet 2")
    }

    test("ein Design für eine Version, die das Programm nicht kennt, ist ein Eingabefehler") {
        val error = shouldThrow<InputFileException> { pragFor("${DesignContractVersions.CURRENT + 1}") }

        error.message!! shouldContain "Version ${DesignContractVersions.CURRENT + 1}"
        error.message!! shouldContain "neueres Programm"
    }

    test("vertrag fehlt, ist das Manifest unvollständig") {
        val error =
            shouldThrow<InputFileException> {
                parse(pragManifest.replace(Regex("vertrag: \\d+\n"), ""))
            }

        error.message!! shouldContain "vertrag"
    }
})
