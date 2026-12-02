package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignContractVersions
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignName
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.SourceText
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import kotlin.io.path.readText

private val pragManifest = Path.of("src/main/resources/designs/prag/design.yaml").readText()

private fun parse(manifest: String) = YamlLoader.parseDesignManifest(DesignName.of("prag"), SourceText("prag/design.yaml", manifest))

private fun pragFor(contract: String) = parse(pragManifest.replace("vertrag: ${DesignContractVersions.CURRENT}", "vertrag: $contract"))

/** #622 */
class DesignContractTest : FunSpec({

    test("der Abdruck des Vertrags gleicht dem seiner Version") {
        // Rot heißt: Der Vertrag hat sich geändert. Dann DesignContractVersions.CURRENT anheben und den neuen Abdruck
        // als src/main/resources/vertrag/<CURRENT>.txt ablegen; die früheren bleiben, wie sie sind.
        withClue("Abdruck jetzt:\n" + DesignContract.fingerprint().joinToString("\n")) {
            DesignContractVersions.fingerprintOf(DesignContractVersions.CURRENT) shouldBe DesignContract.fingerprint()
        }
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
