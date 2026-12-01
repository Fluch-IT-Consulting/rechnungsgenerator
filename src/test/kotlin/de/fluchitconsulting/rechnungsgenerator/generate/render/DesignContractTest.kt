package de.fluchitconsulting.rechnungsgenerator.generate.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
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

private fun pragFor(contract: String) =
    DesignFolder.of(Design.PRAG) {
        when (it) {
            DesignFolder.MANIFEST -> pragManifest.replace("vertrag: 0", "vertrag: $contract")
            else -> error("$it nicht erwartet")
        }
    }

/** #622 */
class DesignContractTest : FunSpec({

    test("der Abdruck des Vertrags gleicht dem seiner Version") {
        // Rot heißt: Der Vertrag hat sich geändert. Dann VERSION anheben und den neuen Abdruck als
        // src/main/resources/vertrag/<VERSION>.txt ablegen; die früheren bleiben, wie sie sind.
        withClue("Abdruck jetzt:\n" + DesignContract.fingerprint().joinToString("\n")) {
            DesignContract.fingerprintOf(DesignContract.VERSION) shouldBe DesignContract.fingerprint()
        }
    }

    test("der Abdruck jeder früheren Version liegt bei, damit die Meldung ihre Änderungen nennen kann") {
        (0..DesignContract.VERSION).forEach { withClue(it) { DesignContract.fingerprintOf(it).shouldNotBeNull() } }
    }

    test("jedes eingebaute Design ist für die jetzige Version geschrieben") {
        Design.BUILT_IN.forEach { withClue(it) { DesignFolder.builtIn(it).manifest.contract shouldBe DesignContract.VERSION } }
    }

    test("die Änderungen nennen, was neu ist und was entfällt") {
        val current = DesignContract.fingerprint()
        val old = current.drop(1) + "makro \\veraltet 2"

        DesignContract.changesSince(old) shouldContainExactlyInAnyOrder listOf("neu: ${current.first()}", "entfällt: makro \\veraltet 2")
    }

    test("ein Design für eine Version, die das Programm nicht kennt, ist ein Eingabefehler") {
        val error = shouldThrow<InputFileException> { pragFor("${DesignContract.VERSION + 1}") }

        error.message!! shouldContain "Version ${DesignContract.VERSION + 1}"
        error.message!! shouldContain "neueres Programm"
    }

    test("vertrag fehlt, ist das Manifest unvollständig") {
        val error =
            shouldThrow<InputFileException> {
                DesignFolder.of(Design.PRAG) { pragManifest.replace(Regex("vertrag: 0\n"), "") }
            }

        error.message!! shouldContain "vertrag"
    }
})
