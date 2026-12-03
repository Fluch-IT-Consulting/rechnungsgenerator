package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignName
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.builtInDesignSources
import de.fluchitconsulting.rechnungsgenerator.core.model.ownDesignZip
import de.fluchitconsulting.rechnungsgenerator.core.model.zipWith
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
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

    test("aus einem ZIP mit den Dateien in der Wurzel kommen __MACOSX/ und versteckte Einträge nicht in den Satz (#698)") {
        val sellerConfig = createTempDirectory("design-zip").resolve("stammdaten.yaml")
        val junk = byteArrayOf(0)
        ownDesignZip(
            sellerConfig,
            "havana",
            extra = mapOf("__MACOSX/._vorlage.tex" to junk, ".DS_Store" to junk, "dateien/.hidden" to junk),
        )
        val design = checkNotNull(OwnDesigns.find(sellerConfig, DesignName.of("havana")))
        val target = createTempDirectory("satz")

        DesignFolder.copy(design, target)

        target.listDirectoryEntries().map { it.name }.toSet() shouldBe
            setOf(Design.MANIFEST, DesignFolder.TEMPLATE, "de-de.tex", "en-gb.tex", "en-us.tex", "dateien")
        target.resolve("dateien").listDirectoryEntries() shouldBe emptyList()
    }

    context("eine Meldung nennt eine Datei im ZIP als …/havana.zip: <datei> (#698)") {
        fun zipDesign(extra: Map<String, ByteArray>): Pair<Path, Design> {
            val sellerConfig = createTempDirectory("design-zip").resolve("stammdaten.yaml")
            val zip = ownDesignZip(sellerConfig, "havana", prefix = "havana/", extra = extra)
            return zip to checkNotNull(OwnDesigns.find(sellerConfig, DesignName.of("havana")))
        }

        test("ein Mangel der Vorlage, dann die Zeile wie bisher") {
            val template = "<<GIBTS_NICHT>>\n" + builtInDesignSources.resolve("prag/vorlage.tex").readText()
            val (zip, design) = zipDesign(mapOf("havana/vorlage.tex" to template.toByteArray()))

            val error = shouldThrow<InputFileException> { DesignFolder.of(design).template(Language.GERMAN) }

            error.message!! shouldContain "$zip: vorlage.tex, Zeile 1: "
        }

        test("eine fehlende Sprachdatei") {
            val sellerConfig = createTempDirectory("design-zip").resolve("stammdaten.yaml")
            val source = builtInDesignSources.resolve("prag")
            val zip =
                zipWith(
                    sellerConfig.resolveSibling("designs").createDirectories().resolve("havana.zip"),
                    listOf(Design.MANIFEST, DesignFolder.TEMPLATE).associateWith { source.resolve(it).readBytes() },
                )
            val design = checkNotNull(OwnDesigns.find(sellerConfig, DesignName.of("havana")))

            val error = shouldThrow<InputFileException> { DesignFolder.of(design).template(Language.GERMAN) }

            error.message shouldBe "Dem Design havana fehlt $zip: de-de.tex."
        }

        test("eine Datei unter dateien/ mit einem Namen, den der Satz belegt") {
            val (zip, design) = zipDesign(mapOf("havana/dateien/sprache.tex" to byteArrayOf()))

            val error = shouldThrow<InputFileException> { DesignFolder.of(design).template(Language.GERMAN) }

            error.message!! shouldStartWith "Das Design havana bringt $zip: dateien/sprache.tex mit."
        }
    }
})
