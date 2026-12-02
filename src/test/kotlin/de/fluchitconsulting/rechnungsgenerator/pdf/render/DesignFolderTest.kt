package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignName
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.builtInDesignSources
import de.fluchitconsulting.rechnungsgenerator.core.model.ownDesignZip
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/** #621 */
class DesignFolderTest : FunSpec({

    test("jedes eingebaute Design ist ein Ordner, und jeder Ordner ein eingebautes Design") {
        builtInDesignSources.listDirectoryEntries().map { it.name }.toSet() shouldBe Design.BUILT_IN.map { it.name }.toSet()
    }

    test("ein Ordner enthält Manifest, Vorlage und je Sprache eine Sprachdatei, sonst nichts") {
        Design.BUILT_IN.forEach { design ->
            val expected =
                setOf(Design.MANIFEST, DesignFolder.TEMPLATE) + design.manifest.languages.map { DesignFolder.languageFileOf(it) }

            withClue(design) {
                builtInDesignSources
                    .resolve(design.name)
                    .listDirectoryEntries()
                    .map { it.name }
                    .toSet() shouldBe expected
            }
        }
    }

    test("eine Sprache, die das Manifest nicht nennt, ist ein Eingabefehler") {
        val german = Design.Own("nur-deutsch", Path.of("nur-deutsch"), Design.PRAG.manifest.copy(languages = listOf(Language.GERMAN)))
        val folder = DesignFolder.of(german) { error("$it nicht erwartet") }

        val error = shouldThrow<InputFileException> { folder.template(Language.BRITISH_ENGLISH) }

        error.message!! shouldContain "en-GB"
        error.message!! shouldContain "de-DE"
    }

    test("zwei Namen, die sich nur in Groß- und Kleinschreibung unterscheiden, werden erkannt (#668)") {
        DesignFolder.sameButForCase(listOf("a.tex", "B.otf", "A.tex")) shouldBe ("a.tex" to "A.tex")
        DesignFolder.sameButForCase(listOf("a.tex", "b.tex")) shouldBe null
    }

    test("ein Mangel der Vorlage nennt die Datei samt Ordner") {
        val folder = DesignFolder.of(Design.PRAG) { "" }

        val error = shouldThrow<InputFileException> { folder.template(Language.GERMAN) }

        error.message!! shouldContain "prag/vorlage.tex: "
        error.message!! shouldContain "prag/de-de.tex: "
    }

    test("die design.yaml liest der Ordner nicht, das Manifest trägt schon das Design (#675)") {
        val source = builtInDesignSources.resolve("prag")
        val folder =
            DesignFolder.of(Design.PRAG) {
                check(it != Design.MANIFEST) { "design.yaml gelesen" }
                source.resolve(it).toFile().readText()
            }

        folder.template(Language.GERMAN)
    }

    test("ein Design im ZIP liest Vorlage, Sprachdatei und dateien/ aus dem ZIP (#698)") {
        val sellerConfig = createTempDirectory("design-zip").resolve("stammdaten.yaml")
        ownDesignZip(sellerConfig, "havana", prefix = "havana/", extra = mapOf("havana/dateien/schrift.otf" to byteArrayOf(1, 2)))
        val design = checkNotNull(OwnDesigns.find(sellerConfig, DesignName.of("havana")))

        val template = DesignFolder.of(design).template(Language.GERMAN)

        template.files.getValue("schrift.otf").toList() shouldBe listOf<Byte>(1, 2)
        template.files.getValue(Template.LANGUAGE_FILE_NAME).decodeToString() shouldBe
            builtInDesignSources.resolve("prag/de-de.tex").readText()
    }
})
