package de.fluchitconsulting.rechnungsgenerator.core.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

private fun resource(name: String): String = checkNotNull(OwnDesignsTest::class.java.getResource("/$name")).readText()

private fun sellerConfigWith(design: String): Path =
    createTempDirectory("eigene-designs").resolve("stammdaten.yaml").also {
        it.writeText(resource("stammdaten.yaml") + "design: $design\n")
    }

// Ein eigenes Design mit der design.yaml von prag; der Rest des Ordners zählt erst beim Satz.
private fun ownDesign(
    sellerConfig: Path,
    name: String,
    manifest: String = resource("designs/prag/design.yaml"),
): Path =
    sellerConfig.resolveSibling("designs/$name").createDirectories().also { it.resolve(Design.MANIFEST).writeText(manifest) }

/** #625 */
class OwnDesignsTest : FunSpec({

    test("ein eigenes Design liegt unter designs/<name>/ neben den Stammdaten") {
        val file = sellerConfigWith("eigenes")
        val folder = ownDesign(file, "eigenes")

        val design = YamlLoader.loadSellerConfig(file).design

        design.name shouldBe "eigenes"
        design.shouldBeInstanceOf<Design.Own>().folder shouldBe folder.toAbsolutePath().normalize()
        design.manifest shouldBe Design.PRAG.manifest
    }

    test("fehlt seine design.yaml, sagt die Meldung es wie bei den anderen Dateien des Designs (#675)") {
        val file = sellerConfigWith("eigenes")
        val folder = file.resolveSibling("designs/eigenes").createDirectories()

        val error = shouldThrow<InputFileException> { YamlLoader.loadSellerConfig(file) }

        error.message shouldBe "Dem Design eigenes fehlt ${folder.toAbsolutePath().normalize().resolve("design.yaml")}."
    }

    test("ein Mangel seiner design.yaml fällt schon beim Laden der Stammdaten auf (#674)") {
        val file = sellerConfigWith("eigenes")
        ownDesign(file, "eigenes", resource("designs/prag/design.yaml").replace(Regex("waehrungen: \\[.*]"), "waehrungen: []"))

        val error = shouldThrow<InputFileException> { YamlLoader.loadSellerConfig(file) }

        error.message!! shouldContain "designs/eigenes/design.yaml konnte nicht gelesen werden"
        error.message!! shouldContain "waehrungen: Ein Design setzt mindestens eine Währung."
    }

    test("fehlt sein Ordner, nennt die Meldung, wo er liegen müsste, und die eingebauten") {
        val file = sellerConfigWith("eigenes")

        val error = shouldThrow<InputFileException> { YamlLoader.loadSellerConfig(file) }

        error.message!! shouldContain
            file
                .toAbsolutePath()
                .parent
                .resolve("designs/eigenes")
                .toString()
        error.message!! shouldContain "helsinki, prag"
    }

    test("ein eingebautes Design sticht ein eigenes gleichen Namens, und die Warnung nennt dessen Ordner") {
        val file = sellerConfigWith("prag")
        val folder = file.resolveSibling("designs/prag").createDirectories()

        val config = YamlLoader.loadSellerConfig(file)

        config.design shouldBe Design.PRAG
        OwnDesigns.shadowWarning(file, config.design)!! shouldContain folder.toAbsolutePath().normalize().toString()
    }

    test("ohne einen solchen Ordner verdrängt das eingebaute nichts") {
        OwnDesigns.shadowWarning(sellerConfigWith("prag"), Design.PRAG) shouldBe null
    }

    test("ein Name, der ein Pfad wäre, wird abgelehnt") {
        listOf("../prag", "a/b", "Ä").forEach { name ->
            shouldThrow<InputFileException> { YamlLoader.loadSellerConfig(sellerConfigWith("\"$name\"")) }.message!! shouldContain
                "Ungültiger Designname"
        }
    }

    test("Groß- und Kleinschreibung zählen nicht, wie bisher") {
        YamlLoader.loadSellerConfig(sellerConfigWith("PRAG")).design shouldBe Design.PRAG
    }
})
