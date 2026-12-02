package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import de.fluchitconsulting.rechnungsgenerator.RechnungsgeneratorCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.builtInDesignSources
import de.fluchitconsulting.rechnungsgenerator.core.model.ownDesignZip
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import de.fluchitconsulting.rechnungsgenerator.pdf.render.DesignFolder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** #626 */
class NewDesignCommandTest : FunSpec({

    lateinit var sellerConfig: Path

    beforeEach {
        sellerConfig =
            createTempDirectory("design-neu").resolve("stammdaten.yaml").also {
                it.writeText(Path.of("src/test/resources/stammdaten.yaml").readText())
            }
    }

    fun ownFolder(name: String): Path = sellerConfig.toAbsolutePath().parent.resolve("designs/$name")

    fun create(vararg args: String): List<String> {
        val output = mutableListOf<String>()
        val command = RechnungsgeneratorCommand()
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
        command.parse(arrayOf("design", "neu", *args, "-s", sellerConfig.toString()))
        return output
    }

    test("ohne --von eine Kopie von helsinki, Datei für Datei, die erzeuge laden kann") {
        val output = create("mein")

        val folder = ownFolder("mein")
        output.first() shouldBe folder.toString()
        folder.listDirectoryEntries().map { it.name } shouldContainExactlyInAnyOrder
            listOf("design.yaml", "vorlage.tex", "de-de.tex", "en-gb.tex", "en-us.tex")
        folder.listDirectoryEntries().forEach { file ->
            withClue(file.name) { file.readText() shouldBe builtInDesignSources.resolve("helsinki/${file.name}").readText() }
        }
        val design = OwnDesigns.designNamed(sellerConfig, "mein")
        design.shouldBeInstanceOf<Design.Own>()
        DesignFolder.of(design).template(Language.GERMAN)
    }

    test("mit --von ein anderes eingebautes") {
        create("mein", "--von", "prag")

        ownFolder("mein").resolve("vorlage.tex").readText() shouldBe builtInDesignSources.resolve("prag/vorlage.tex").readText()
    }

    test("mit --von ein eigenes, samt seinen Dateien") {
        create("erstes")
        ownFolder("erstes")
            .resolve("dateien")
            .createDirectories()
            .resolve("zeichen.tex")
            .writeText("% eigenes Fragment\n")

        create("zweites", "--von", "erstes")

        ownFolder("zweites").resolve("dateien/zeichen.tex").readText() shouldBe "% eigenes Fragment\n"
    }

    test("der Name eines eingebauten Designs ist vergeben, denn ein eigenes dieses Namens würde nie geladen") {
        val error = shouldThrow<InputFileException> { create("prag") }

        error.message!! shouldContain "Ein eingebautes Design heißt schon prag"
        ownFolder("prag").exists() shouldBe false
    }

    test("ein vorhandenes Design bleibt, wie es ist") {
        create("mein")
        ownFolder("mein").resolve("vorlage.tex").writeText("% angepasst\n")

        val error = shouldThrow<CliktError> { create("mein", "--von", "prag") }

        error.message!! shouldContain "gibt es schon"
        ownFolder("mein").resolve("vorlage.tex").readText() shouldBe "% angepasst\n"
    }

    test("ein ungültiger Name ist ein Eingabefehler") {
        shouldThrow<InputFileException> { create("../mein") }.message!! shouldContain "Ungültiger Designname"
    }

    test("ein Vorbild, das es nicht gibt, nennt, wo es liegen müsste, und nicht die Stammdaten") {
        val error = shouldThrow<InputFileException> { create("mein", "--von", "fehlt") }

        error.message!! shouldContain "Ein Design 'fehlt' gibt es nicht"
        error.message!! shouldContain ownFolder("fehlt").toString()
        error.message!! shouldNotContain "Stammdaten"
        ownFolder("mein").exists() shouldBe false
    }

    test("von den Stammdaten zählt nur der Ort, auch wenn sie sich nicht lesen lassen") {
        unreadableSellerConfigs.forEach { (case, text) ->
            withClue(case) {
                sellerConfig.writeText(text)

                create(case, "--von", "prag")

                ownFolder(case).resolve("vorlage.tex").exists() shouldBe true
            }
        }
    }

    test("neben einem ZIP gleichen Namens legt es keinen Ordner an (#698)") {
        val zip = ownDesignZip(sellerConfig, "havana")

        val error = shouldThrow<CliktError> { create("havana") }

        error.message!! shouldContain "${zip.toAbsolutePath().normalize()} gibt es schon"
        ownFolder("havana").exists() shouldBe false
    }

    test("von einem ZIP ein Ordner, ohne __MACOSX/, versteckte Einträge und den Ordner auf oberster Ebene (#698)") {
        val junk = byteArrayOf(0)
        val extra =
            mapOf(
                "havana/dateien/schrift.otf" to byteArrayOf(1, 2),
                "havana/dateien/._schrift.otf" to junk,
                "havana/.DS_Store" to junk,
                "__MACOSX/havana/._vorlage.tex" to junk,
            )
        ownDesignZip(sellerConfig, "havana", prefix = "havana/", extra = extra)

        create("kopie", "--von", "havana")

        val folder = ownFolder("kopie")
        folder.listDirectoryEntries().map { it.name } shouldContainExactlyInAnyOrder
            listOf("design.yaml", "vorlage.tex", "de-de.tex", "en-gb.tex", "en-us.tex", "dateien")
        folder.resolve("dateien").listDirectoryEntries().map { it.name } shouldContainExactlyInAnyOrder listOf("schrift.otf")
        folder.resolve("vorlage.tex").readText() shouldBe builtInDesignSources.resolve("prag/vorlage.tex").readText()
        DesignFolder.of(OwnDesigns.designNamed(sellerConfig, "kopie")).template(Language.GERMAN)
    }
})
