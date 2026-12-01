package de.fluchitconsulting.rechnungsgenerator.generate.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

private val designs: Path = Path.of("src/main/resources/designs")

/** #621 */
class DesignFolderTest : FunSpec({

    test("jedes eingebaute Design ist ein Ordner, und jeder Ordner ein eingebautes Design") {
        designs.listDirectoryEntries().map { it.name }.toSet() shouldBe Design.BUILT_IN.map { it.name }.toSet()
    }

    test("ein Ordner enthält Manifest, Vorlage und je Sprache eine Sprachdatei, sonst nichts") {
        Design.BUILT_IN.forEach { design ->
            val folder = DesignFolder.builtIn(design)
            val expected =
                setOf(DesignFolder.MANIFEST, DesignFolder.TEMPLATE) + folder.manifest.languages.map { DesignFolder.languageFileOf(it) }

            withClue(design) {
                designs
                    .resolve(design.name)
                    .listDirectoryEntries()
                    .map { it.name }
                    .toSet() shouldBe expected
            }
        }
    }

    test("eine Sprache, die das Manifest nicht nennt, ist ein Eingabefehler") {
        val manifest = Path.of("src/main/resources/designs/prag/design.yaml").toFile().readText()
        val german = manifest.replace("sprachen: [de-DE, en-GB, en-US]", "sprachen: [de-DE]")
        val folder = DesignFolder.of(Design.PRAG) { if (it == DesignFolder.MANIFEST) german else error("$it nicht erwartet") }

        val error = shouldThrow<InputFileException> { folder.template(Language.BRITISH_ENGLISH) }

        error.message!! shouldContain "en-GB"
        error.message!! shouldContain "de-DE"
    }

    test("ein Mangel der Vorlage nennt die Datei samt Ordner") {
        val manifest = Path.of("src/main/resources/designs/prag/design.yaml").toFile().readText()
        val folder =
            DesignFolder.of(Design.PRAG) {
                when (it) {
                    DesignFolder.MANIFEST -> manifest
                    else -> ""
                }
            }

        val error = shouldThrow<InputFileException> { folder.template(Language.GERMAN) }

        error.message!! shouldContain "prag/vorlage.tex: "
        error.message!! shouldContain "prag/de-de.tex: "
    }
})
