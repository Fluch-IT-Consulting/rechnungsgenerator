package de.fluchitconsulting.rechnungsgenerator.core.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.writeText

private fun resource(name: String): String = checkNotNull(OwnDesignsTest::class.java.getResource("/$name")).readText()

private fun sellerConfigWith(design: String): Path =
    createTempDirectory("eigene-designs").resolve("stammdaten.yaml").also {
        it.writeText(resource("stammdaten.yaml") + "design: $design\n")
    }

private fun designOf(sellerConfig: Path): Design = OwnDesigns.ofSellerConfig(sellerConfig, YamlLoader.loadSellerConfig(sellerConfig))

// Ein eigenes Design mit der design.yaml von prag; der Rest des Ordners zählt erst beim Satz.
private fun ownDesign(
    sellerConfig: Path,
    name: String,
    manifest: String = manifestTextOf(Design.PRAG),
): Path =
    sellerConfig.resolveSibling("designs/$name").createDirectories().also { it.resolve(Design.MANIFEST).writeText(manifest) }

/** #625 */
class OwnDesignsTest : FunSpec({

    test("ein eigenes Design liegt unter designs/<name>/ neben den Stammdaten") {
        val file = sellerConfigWith("eigenes")
        val folder = ownDesign(file, "eigenes")

        val design = designOf(file)

        design.name shouldBe "eigenes"
        design.shouldBeInstanceOf<Design.Own>().folder shouldBe folder.toAbsolutePath().normalize()
        design.manifest shouldBe Design.PRAG.manifest
    }

    test("fehlt seine design.yaml, sagt die Meldung es wie bei den anderen Dateien des Designs (#675)") {
        val file = sellerConfigWith("eigenes")
        val folder = file.resolveSibling("designs/eigenes").createDirectories()

        val error = shouldThrow<InputFileException> { designOf(file) }

        error.message shouldBe "Dem Design eigenes fehlt ${folder.toAbsolutePath().normalize().resolve("design.yaml")}."
    }

    test("ein Mangel seiner design.yaml fällt schon beim Laden der Stammdaten auf (#674)") {
        val file = sellerConfigWith("eigenes")
        ownDesign(file, "eigenes", manifestTextOf(Design.PRAG).withCurrencies("[]"))

        val error = shouldThrow<InputFileException> { designOf(file) }

        error.message!! shouldContain "designs/eigenes/design.yaml konnte nicht gelesen werden"
        error.message!! shouldContain "waehrungen: Ein Design setzt mindestens eine Währung."
    }

    test("balken und raster sind unbekannte Designs wie jeder andere Wert") {
        // Nachtrag zu ADR-0041
        listOf("balken", "raster").forEach { old ->
            val file = sellerConfigWith(old)

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message!! shouldStartWith "Die Stammdaten $file nennen unter design '$old'."
            error.message!! shouldContain "helsinki, prag"
        }
    }

    test("fehlt sein Ordner, nennt die Meldung, wo er liegen müsste, und die eingebauten") {
        val file = sellerConfigWith("eigenes")

        val error = shouldThrow<InputFileException> { designOf(file) }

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

        val design = designOf(file)

        design shouldBe Design.PRAG
        OwnDesigns.shadowWarning(file, design)!! shouldContain folder.toAbsolutePath().normalize().toString()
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
        designOf(sellerConfigWith("PRAG")) shouldBe Design.PRAG
    }

    context("die Rechnungsdatei wählt (#701)") {
        val invoiceFile = Path.of("kunde-a/R26-001.yaml")

        fun chosen(
            sellerConfig: Path,
            invoiceDesign: String?,
        ): Design =
            OwnDesigns.chosen(
                sellerConfig,
                YamlLoader.loadSellerConfig(sellerConfig),
                invoiceFile,
                testInvoice().copy(design = invoiceDesign?.let(DesignName::of)),
            )

        test("die Wahl der Rechnung geht vor") {
            chosen(sellerConfigWith("helsinki"), invoiceDesign = "prag") shouldBe Design.PRAG
        }

        test("ohne Schlüssel gilt die Vorgabe der Stammdaten, ohne beide helsinki") {
            chosen(sellerConfigWith("prag"), invoiceDesign = null) shouldBe Design.PRAG
            val withoutEntry =
                createTempDirectory("ohne-design").resolve("stammdaten.yaml").also { it.writeText(resource("stammdaten.yaml")) }
            chosen(withoutEntry, invoiceDesign = null) shouldBe Design.HELSINKI
        }

        test("ein unbekannter Name nennt die Rechnungsdatei und den Schlüssel") {
            val file = sellerConfigWith("prag")

            val error = shouldThrow<InputFileException> { chosen(file, invoiceDesign = "gitter") }

            error.message!! shouldStartWith "Die Rechnungsdatei $invoiceFile nennt unter design 'gitter'."
            error.message!! shouldContain "helsinki, prag"
            error.message!! shouldContain
                file
                    .resolveSibling("designs/gitter")
                    .toAbsolutePath()
                    .normalize()
                    .toString()
        }

        test("ein eigenes Design wählt sie wie die Stammdaten") {
            val file = sellerConfigWith("helsinki")
            val folder = ownDesign(file, "eigenes")

            chosen(file, invoiceDesign = "eigenes").shouldBeInstanceOf<Design.Own>().folder shouldBe
                folder.toAbsolutePath().normalize()
        }

        test("ein unbekanntes oder kaputtes Design in den Stammdaten stört eine Rechnung nicht, die ein anderes wählt") {
            chosen(sellerConfigWith("gitter"), invoiceDesign = "prag") shouldBe Design.PRAG

            val broken = sellerConfigWith("kaputt")
            ownDesign(broken, "kaputt", manifestTextOf(Design.PRAG).withCurrencies("[]"))
            chosen(broken, invoiceDesign = "prag") shouldBe Design.PRAG
        }
    }

    context("ein eigenes Design als ZIP (#698)") {
        val megabyte = ByteArray(1024 * 1024)

        test("liegt es unter designs/<name>.zip, wird es gewählt wie ein Ordner") {
            val file = sellerConfigWith("havana")
            val zip = ownDesignZip(file, "havana")

            val design = designOf(file).shouldBeInstanceOf<Design.Own>()

            design.name shouldBe "havana"
            design.zip shouldBe zip.toAbsolutePath().normalize()
            design.manifest shouldBe Design.PRAG.manifest
        }

        test("seine Dateien dürfen in einem Ordner liegen, der heißt wie das ZIP, so wie der Finder packt") {
            val file = sellerConfigWith("havana")
            ownDesignZip(file, "havana", prefix = "havana/", extra = mapOf("__MACOSX/havana/._design.yaml" to byteArrayOf(0)))

            val design = designOf(file).shouldBeInstanceOf<Design.Own>()

            design.folder.resolve(Design.MANIFEST).exists() shouldBe true
        }

        test("liegt in der Wurzel nur dateien/, fehlt dem Design sein Manifest, nicht sein Ordner") {
            val file = sellerConfigWith("havana")
            val zip =
                zipWith(
                    file.resolveSibling("designs").createDirectories().resolve("havana.zip"),
                    mapOf("dateien/schrift.otf" to byteArrayOf(1), "__MACOSX/dateien/._schrift.otf" to byteArrayOf(0)),
                )

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message!! shouldContain "Dem Design havana fehlt ${zip.toAbsolutePath().normalize()}: design.yaml."
        }

        test("ein Ordner anderen Namens auf oberster Ebene ist ein Eingabefehler") {
            val file = sellerConfigWith("havana")
            val zip = ownDesignZip(file, "havana", prefix = "Havana Design/")

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message!! shouldStartWith "${zip.toAbsolutePath().normalize()}: Das Design liegt im Ordner Havana Design/."
        }

        test("Ordner und ZIP gleichen Namens sind ein Eingabefehler, der beide nennt") {
            val file = sellerConfigWith("havana")
            val folder = ownDesign(file, "havana")
            val zip = ownDesignZip(file, "havana")

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message!! shouldContain folder.toAbsolutePath().normalize().toString()
            error.message!! shouldContain zip.toAbsolutePath().normalize().toString()
        }

        test("ein ZIP mit dem Namen eines eingebauten Designs wird nicht geladen, und die Warnung nennt es") {
            val file = sellerConfigWith("prag")
            val zip =
                file
                    .resolveSibling("designs")
                    .createDirectories()
                    .resolve("prag.zip")
                    .also { it.writeText("kein ZIP") }

            val design = designOf(file)

            design shouldBe Design.PRAG
            OwnDesigns.shadowWarning(file, design)!! shouldContain zip.toAbsolutePath().normalize().toString()
        }

        test("fehlt das Design, nennt die Meldung beide Orte") {
            val file = sellerConfigWith("havana")

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message!! shouldContain OwnDesigns.zipOf(file, DesignName.of("havana")).toString()
        }

        test("fehlt seine design.yaml, nennt die Meldung sie als Datei im ZIP") {
            val file = sellerConfigWith("havana")
            val zip =
                zipWith(file.resolveSibling("designs").createDirectories().resolve("havana.zip"), mapOf("vorlage.tex" to byteArrayOf()))

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message shouldBe "Dem Design havana fehlt ${zip.toAbsolutePath().normalize()}: design.yaml."
        }

        test("ein Mangel seiner design.yaml nennt sie als Datei im ZIP") {
            val file = sellerConfigWith("havana")
            val manifest = manifestTextOf(Design.PRAG).withCurrencies("[]").toByteArray()
            val zip = ownDesignZip(file, "havana", prefix = "havana/", extra = mapOf("havana/design.yaml" to manifest))

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message!! shouldStartWith "Die Datei ${zip.toAbsolutePath().normalize()}: design.yaml konnte nicht gelesen werden"
        }

        test("mehr als 50 MB ausgepackt sind ein Eingabefehler") {
            val file = sellerConfigWith("havana")
            val zip = ownDesignZip(file, "havana", extra = (1..51).associate { "dateien/teil-$it.bin" to megabyte })

            val error = shouldThrow<InputFileException> { designOf(file) }

            error.message shouldBe "${zip.toAbsolutePath().normalize()} ist ausgepackt größer als 50 MB. " +
                "So groß ist kein Design, auch nicht mit Schriften."
        }

        test("gezählt wird, was beim Lesen herauskommt, nicht die Größe im Zentralverzeichnis") {
            val file = sellerConfigWith("havana")
            val zip = ownDesignZip(file, "havana", extra = mapOf("dateien/gross.bin" to ByteArray(51 * 1024 * 1024)))
            zip.claimUnpackedSize("dateien/gross.bin", 1)

            shouldThrow<InputFileException> { designOf(file) }.message!! shouldContain "größer als 50 MB"
        }
    }
})
