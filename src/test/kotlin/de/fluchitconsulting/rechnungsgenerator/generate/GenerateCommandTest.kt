package de.fluchitconsulting.rechnungsgenerator.generate

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import de.fluchitconsulting.rechnungsgenerator.RechnungsgeneratorCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.Root
import de.fluchitconsulting.rechnungsgenerator.core.model.copyOfBuiltIn
import de.fluchitconsulting.rechnungsgenerator.core.model.withCurrencies
import de.fluchitconsulting.rechnungsgenerator.pdf.render.Foundation
import de.fluchitconsulting.rechnungsgenerator.pdf.render.Template
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.FakeTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LatexFailedException
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Typesetter
import de.fluchitconsulting.rechnungsgenerator.runCli
import de.fluchitconsulting.rechnungsgenerator.setup.SetupCommand
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.FakeProcessRunner
import de.fluchitconsulting.rechnungsgenerator.toolchain.signing.TestKeys
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.BuiltInPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.ExternalPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAValidator
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainInOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import org.apache.pdfbox.Loader
import java.io.IOException
import java.nio.file.Path
import java.security.KeyStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Über das Elternkommando aufgerufen; `echoMessage` erbt das Unterkommando von ihm. */
class GenerateCommandTest : FunSpec({

    val inputDir = createTempDirectory("kommando-test")
    val invoice = inputDir.resolve("rechnung.yaml").also { it.writeText(resource("rechnung.yaml")) }
    val sellerConfig = inputDir.resolve("stammdaten.yaml").also { it.writeText(resource("stammdaten.yaml")) }

    // Der Viewer ist immer ein Fake: `--oeffnen` soll im Build nie ein Fenster aufmachen.
    fun generate(
        typesetter: Typesetter,
        vararg args: String,
        viewer: PdfViewer = FakePdfViewer(),
        output: MutableList<String> = mutableListOf(),
        sellerConfigFile: Path = sellerConfig,
        invoiceFile: Path = invoice,
        // Ohne Passwort, auch wenn die Shell eines gesetzt hat (#706).
        environment: (String) -> String? = { null },
    ): List<String> {
        val command = RechnungsgeneratorCommand({ typesetter }, viewer, environment = environment)
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
        command.parse(arrayOf("erzeuge", invoiceFile.toString(), "-s", sellerConfigFile.toString()) + args)
        return output
    }

    // #226
    context("die Wahl des PDF/A-Prüfers") {
        fun chosen(vararg args: String): PdfAValidator {
            lateinit var seen: PdfAValidator
            val command =
                RechnungsgeneratorCommand({ validator ->
                    seen = validator
                    FakeTypesetter()
                })
            command.context { echoMessage = { _, _, _, _ -> } }
            command.parse(
                arrayOf(
                    "erzeuge",
                    invoice.toString(),
                    "-s",
                    sellerConfig.toString(),
                    "-o",
                    inputDir.resolve("pruefer-${args.size}.pdf").toString(),
                    "--ueberschreiben",
                ) + args,
            )
            return seen
        }

        test("ohne Schalter prüft die eingebaute Bibliothek") {
            chosen() shouldBe BuiltInPdfAValidator
        }

        test("mit --externe-pdfa-pruefung prüft das Programm verapdf") {
            chosen("--externe-pdfa-pruefung").shouldBeInstanceOf<ExternalPdfAValidator>()
        }
    }

    // #625
    context("eigene Designs") {
        val root = createTempDirectory("eigenes-design")

        fun sellerConfigWith(design: String): Path =
            root.resolve("stammdaten-$design.yaml").also { it.writeText(resource("stammdaten.yaml") + "design: $design\n") }

        // Eine Kopie von helsinki, weil der FakeTypesetter eine mit helsinki gesetzte Rechnung liefert (#624).
        fun copyOf(
            design: Design.BuiltIn,
            name: String,
        ) = copyOfBuiltIn(design, root.resolve("designs/$name"))

        test("eine Kopie von helsinki unter eigenem Namen setzt dasselbe wie helsinki") {
            copyOf(Design.HELSINKI, "kopie")
            val own = FakeTypesetter()
            val builtIn = FakeTypesetter()

            generate(own, "-o", root.resolve("kopie.pdf").toString(), sellerConfigFile = sellerConfigWith("kopie"))
            generate(builtIn, "-o", root.resolve("helsinki.pdf").toString(), sellerConfigFile = sellerConfigWith("helsinki"))

            checkNotNull(own.sources).tex shouldBe checkNotNull(builtIn.sources).tex
        }

        test("ein eingebautes Design gleichen Namens sticht, und eine Warnung auf stderr nennt den Ordner") {
            copyOf(Design.PRAG, "helsinki")
            val errors = mutableListOf<String>()
            val command = RechnungsgeneratorCommand({ FakeTypesetter() }, FakePdfViewer())
            command.context { echoMessage = { _, message, _, err -> if (err) errors += message.toString() } }

            command.parse(
                arrayOf(
                    "erzeuge",
                    invoice.toString(),
                    "-s",
                    sellerConfigWith("helsinki").toString(),
                    "-o",
                    root.resolve("verdraengt.pdf").toString(),
                ),
            )

            errors.single() shouldContain root.resolve("designs/helsinki").toString()
            errors.single() shouldContain "nicht geladen"
        }

        test("wählt die Rechnungsdatei ein eingebautes Design, nennt die Warnung das verdrängte eigene (#701)") {
            val ownRoot = createTempDirectory("verdraengt-von-der-rechnung")
            copyOfBuiltIn(Design.PRAG, ownRoot.resolve("designs/helsinki"))
            val pragSellerConfig = ownRoot.resolve("stammdaten.yaml").also { it.writeText(resource("stammdaten.yaml") + "design: prag\n") }
            val choosing = ownRoot.resolve("waehlt-helsinki.yaml").also { it.writeText("design: helsinki\n" + resource("rechnung.yaml")) }
            val errors = mutableListOf<String>()
            val command = RechnungsgeneratorCommand({ FakeTypesetter() }, FakePdfViewer())
            command.context { echoMessage = { _, message, _, err -> if (err) errors += message.toString() } }

            command.parse(
                arrayOf(
                    "erzeuge",
                    choosing.toString(),
                    "-s",
                    pragSellerConfig.toString(),
                    "-o",
                    ownRoot.resolve("verdraengt.pdf").toString(),
                ),
            )

            errors.single() shouldContain
                ownRoot
                    .resolve("designs/helsinki")
                    .toAbsolutePath()
                    .normalize()
                    .toString()
            errors.single() shouldContain "nicht geladen"
        }

        test("die Rechnungsdatei wählt ein anderes Design als die Stammdaten, und es wird gesetzt wie aus ihnen (#701)") {
            val choosing = root.resolve("waehlt-prag.yaml").also { it.writeText("design: prag\n" + resource("rechnung.yaml")) }
            val chosenByInvoice = FakeTypesetter()
            val chosenBySellerConfig = FakeTypesetter()

            generate(
                chosenByInvoice,
                "-o",
                root.resolve("rechnung-waehlt.pdf").toString(),
                sellerConfigFile = sellerConfigWith("helsinki"),
                invoiceFile = choosing,
            )
            generate(
                chosenBySellerConfig,
                "-o",
                root.resolve("stammdaten-waehlen.pdf").toString(),
                sellerConfigFile = sellerConfigWith("prag"),
            )

            checkNotNull(chosenByInvoice.sources).tex shouldBe checkNotNull(chosenBySellerConfig.sources).tex
        }

        test("was unter dateien/ liegt, geht mit in den Satz") {
            copyOf(Design.HELSINKI, "mit-dateien")
            root
                .resolve("designs/mit-dateien/dateien")
                .createDirectories()
                .resolve("marke.tex")
                .writeText("\\tikz{}")
            val typesetter = FakeTypesetter()

            generate(typesetter, "-o", root.resolve("mit-dateien.pdf").toString(), sellerConfigFile = sellerConfigWith("mit-dateien"))

            String(checkNotNull(typesetter.sources).files.getValue("marke.tex")) shouldBe "\\tikz{}"
        }

        // Nicht vor der Rechnungsdatei: Sie kann das Design wählen (#701). Aber vor der Prüfung (#674).
        test("ein Mangel der design.yaml fällt beim Auflösen des Designs auf, vor den Abbrüchen der Rechnung (#674)") {
            copyOf(Design.HELSINKI, "ohne-waehrung")
            val manifest = root.resolve("designs/ohne-waehrung/design.yaml")
            manifest.writeText(manifest.readText().withCurrencies("[]"))
            val rejected = root.resolve("abbruch.yaml").also { it.writeText(resource("rechnung.yaml") + "zahlungsziel-tage: -5\n") }

            val error =
                shouldThrow<InputFileException> {
                    generate(FakeTypesetter(), invoiceFile = rejected, sellerConfigFile = sellerConfigWith("ohne-waehrung"))
                }

            error.message!! shouldContain "waehrungen: Ein Design setzt mindestens eine Währung."
        }

        test("eine Datei unter dateien/ darf keinen Namen tragen, den der Satz selbst belegt, in keiner Schreibweise") {
            // Groß geschrieben landeten sie auf macOS in derselben Datei wie klein geschrieben (#668).
            val reservedNames =
                listOf(Foundation.FILE_NAME, Template.LANGUAGE_FILE_NAME, "logo.tex", "GRUNDLAGE.sty", "Sprache.tex", "Logo.tex")
            reservedNames.forEachIndexed { i, reserved ->
                withClue(reserved) {
                    val name = "belegt-$i"
                    copyOf(Design.HELSINKI, name)
                    root
                        .resolve("designs/$name/dateien")
                        .createDirectories()
                        .resolve(reserved)
                        .writeText("")

                    val error =
                        shouldThrow<InputFileException> {
                            generate(
                                FakeTypesetter(),
                                "-o",
                                root.resolve("$name.pdf").toString(),
                                sellerConfigFile = sellerConfigWith(name),
                            )
                        }

                    error.message!! shouldContain reserved
                }
            }
        }

        test("versteckte Dateien unter dateien/ gehen nicht in den Satz und ändern das PDF nicht (#668)") {
            copyOf(Design.HELSINKI, "mit-ds-store")
            val files = root.resolve("designs/mit-ds-store/dateien").createDirectories()
            files.resolve("marke.tex").writeText("\\tikz{}")
            val without = FakeTypesetter()
            generate(without, "-o", root.resolve("ohne-ds-store.pdf").toString(), sellerConfigFile = sellerConfigWith("mit-ds-store"))

            files.resolve(".DS_Store").writeText("a")
            val with = FakeTypesetter()
            generate(with, "-o", root.resolve("mit-ds-store.pdf").toString(), sellerConfigFile = sellerConfigWith("mit-ds-store"))

            val withSources = checkNotNull(with.sources)
            val withoutSources = checkNotNull(without.sources)
            withSources.files.keys shouldNotContain ".DS_Store"
            withSources.files.keys shouldBe withoutSources.files.keys
            withSources.tex shouldBe withoutSources.tex
        }

        test("ein Verzeichnis unter dateien/ wird abgelehnt") {
            copyOf(Design.HELSINKI, "verschachtelt")
            root.resolve("designs/verschachtelt/dateien/schriften").createDirectories()

            val error =
                shouldThrow<InputFileException> {
                    generate(FakeTypesetter(), "-o", root.resolve("v.pdf").toString(), sellerConfigFile = sellerConfigWith("verschachtelt"))
                }

            error.message!! shouldContain "schriften"
        }

        test("ein Design nur für EUR braucht kein Zeichen einer anderen Währung") {
            copyOf(Design.HELSINKI, "nur-euro")
            val folder = root.resolve("designs/nur-euro")
            val manifest = folder.resolve("design.yaml")
            manifest.writeText(manifest.readText().withCurrencies("[EUR]"))
            folder.listDirectoryEntries("*-*.tex").forEach { file ->
                file.writeText(
                    file.readLines().filterNot { it.startsWith("\\newcommand{\\zeichen") && "zeichenEUR" !in it }.joinToString("\n"),
                )
            }
            val typesetter = FakeTypesetter()

            generate(typesetter, "-o", root.resolve("nur-euro.pdf").toString(), sellerConfigFile = sellerConfigWith("nur-euro"))

            checkNotNull(typesetter.sources).files.getValue(Template.LANGUAGE_FILE_NAME).decodeToString() shouldNotContain "zeichenUSD"
        }

        test("fehlt im PDF eines eigenen Designs eine Pflichtangabe, kommt es nicht ans Ziel, und die Meldung nennt die Lücke") {
            // Das PDF des FakeTypesetter zeigt die Position aus rechnung.yaml, nicht diese: wie ein Design, das sie verschluckt.
            copyOf(Design.HELSINKI, "lueckenhaft")
            val changed =
                root.resolve("geaendert.yaml").also {
                    it.writeText(resource("rechnung.yaml").replace("IT-Beratungsleistungen", "Softwareentwicklung"))
                }
            val target = root.resolve("lueckenhaft.pdf")

            val error =
                shouldThrow<ToolchainException> {
                    generate(
                        FakeTypesetter(),
                        "-o",
                        target.toString(),
                        sellerConfigFile = sellerConfigWith("lueckenhaft"),
                        invoiceFile = changed,
                    )
                }

            error.message!! shouldContain "Das Design lueckenhaft setzt nicht jede Pflichtangabe"
            error.message!! shouldContain "Bezeichnung der Position 1: „Softwareentwicklung“ steht nicht im PDF"
            target.exists() shouldBe false
        }

        test("ein Mangel im eigenen Design nennt die Datei mit ihrem Pfad") {
            copyOf(Design.HELSINKI, "kaputt")
            root.resolve("designs/kaputt/vorlage.tex").writeText("\\documentclass{article}\n")

            val error =
                shouldThrow<InputFileException> {
                    generate(FakeTypesetter(), "-o", root.resolve("kaputt.pdf").toString(), sellerConfigFile = sellerConfigWith("kaputt"))
                }

            error.message!! shouldContain root.resolve("designs/kaputt/vorlage.tex").toString()
        }
    }

    // ADR-0034
    context("--zugferd") {
        test("die Quellen tragen das XML der Rechnung, und das Urteil nennt PDF/A-3u") {
            val typesetter = FakeTypesetter()
            val target = inputDir.resolve("zugferd.pdf")

            val output = generate(typesetter, "-o", target.toString(), "--zugferd")

            String(checkNotNull(typesetter.sources?.einvoice)) shouldBe resource("rechnung-erwartet.xml")
            output shouldContainInOrder listOf(target.toString(), "PDF/A-3u: gültig")
        }

        test("ohne den Schalter tragen die Quellen kein XML") {
            val typesetter = FakeTypesetter()

            generate(typesetter, "-o", inputDir.resolve("ohne-zugferd.pdf").toString())

            checkNotNull(typesetter.sources).einvoice shouldBe null
        }

        test("ein ungültiges PDF/A-3u heißt auch so") {
            val error =
                shouldThrow<ToolchainException> {
                    generate(FakeTypesetter(valid = false), "-o", inputDir.resolve("zugferd-ungueltig.pdf").toString(), "--zugferd")
                }

            error.message!! shouldContain "kein gültiges PDF/A-3u"
        }

        test("ein ungültiges PDF/A-3u nennt zum Ansehen die geprüfte Datei und nicht nur das Verzeichnis") {
            val fake = FakeTypesetter(valid = false)

            val error =
                shouldThrow<ToolchainException> {
                    generate(
                        fake,
                        "-o",
                        inputDir.resolve("zugferd-ansehen.pdf").toString(),
                        "--zugferd",
                        "--arbeitsdateien-behalten",
                    )
                }

            error.message!! shouldContain "Das PDF liegt zum Ansehen unter ${fake.workingDir!!.resolve("${fake.jobName}-zugferd.pdf")}."
        }

        test("auch die Schlussrechnung geht als E-Rechnung, samt ihrer Abschläge") {
            val finalInvoice = inputDir.resolve("schlussrechnung.yaml").also { it.writeText(resource("schlussrechnung.yaml")) }
            val typesetter = FakeTypesetter()

            generate(typesetter, "-o", inputDir.resolve("schluss-zugferd.pdf").toString(), "--zugferd", invoiceFile = finalInvoice)

            String(checkNotNull(typesetter.sources?.einvoice)) shouldBe resource("schlussrechnung-erwartet.xml")
        }
    }

    context("signatur (#706)") {
        val dir = createTempDirectory("kommando-signatur")
        val unsigned = Path.of("src/test/resources/rechnung-a1b.pdf")
        val password: (String) -> String? = { if (it == "RECHNUNGSGENERATOR_SIGNATUR_PASSWORT") TestKeys.PASSWORD else null }

        fun sellerConfigNaming(keyFile: String): Path =
            dir.resolve("stammdaten-$keyFile.yaml").also { it.writeText(resource("stammdaten.yaml") + "signatur: $keyFile\n") }

        fun sellerConfigWith(
            name: String,
            vararg keys: KeyStore.PrivateKeyEntry = arrayOf(TestKeys.entry()),
        ): Path {
            TestKeys.file(dir.resolve(name), *keys)
            return sellerConfigNaming(name)
        }

        fun target(name: String) = dir.resolve("$name.pdf")

        test("ohne signatur bleibt alles wie zuvor, und nach dem Passwort wird nicht gefragt") {
            val asked = mutableListOf<String>()
            val target = target("unsigniert")

            val output =
                generate(FakeTypesetter(), "-o", target.toString(), environment = {
                    asked += it
                    TestKeys.PASSWORD
                })

            target.readBytes().contentEquals(unsigned.readBytes()) shouldBe true
            output.forEach { it shouldNotContain "Signiert" }
            asked.shouldBeEmpty()
        }

        test("mit Schlüssel ist das Ziel signiert, und das geprüfte PDF steht unverändert davor") {
            val target = target("signiert")

            val output =
                generate(
                    FakeTypesetter(),
                    "-o",
                    target.toString(),
                    sellerConfigFile = sellerConfigWith("signatur.p12"),
                    environment = password,
                )

            val bytes = target.readBytes()
            bytes.copyOf(unsigned.readBytes().size).contentEquals(unsigned.readBytes()) shouldBe true
            Loader.loadPDF(bytes).use { it.signatureDictionaries shouldHaveSize 1 }
            output[0] shouldBe target.toString()
            output[1] shouldBe "PDF/A-1b: gültig"
            output[2] shouldStartWith "Signiert mit dem Zertifikat ${TestKeys.SUBJECT}, gültig bis "
        }

        test("ein selbst ausgestelltes Zertifikat ergibt einen Hinweis, ein ausgestelltes nicht") {
            val authority = TestKeys.entry(algorithm = "EC", subject = "CN=Muster-CA")
            val selfIssued = sellerConfigWith("selbst.p12")
            val issued = sellerConfigWith("ausgestellt.p12", TestKeys.entry(issuedBy = authority))

            val withHint =
                generate(FakeTypesetter(), "-o", target("selbst").toString(), sellerConfigFile = selfIssued, environment = password)
            val withoutHint =
                generate(FakeTypesetter(), "-o", target("ausgestellt").toString(), sellerConfigFile = issued, environment = password)

            withHint.single { it.startsWith("Hinweis:") } shouldContain "selbst ausgestellt"
            withoutHint.none { it.startsWith("Hinweis:") } shouldBe true
        }

        test("ist das signierte PDF kein gültiges PDF/A, kommt es nicht ans Ziel") {
            // Der Fake erklärt das nicht konforme PDF für gültig; erst die Prüfung nach dem Signieren urteilt selbst.
            val fake = FakeTypesetter(pdfFile = Path.of("src/test/resources/nicht-konform.pdf"))
            val target = target("nicht-konform")

            val failure =
                shouldThrow<ToolchainException> {
                    generate(
                        fake,
                        "-o",
                        target.toString(),
                        sellerConfigFile = sellerConfigWith("nicht-konform.p12"),
                        environment = password,
                    )
                }

            failure.message!! shouldStartWith "Das signierte PDF ist kein gültiges PDF/A-1b mehr"
            target.exists() shouldBe false
        }

        context("ein unbrauchbarer Schlüssel bricht vor dem Satz ab, und die Meldung nennt Stammdaten und Datei") {
            class Case(
                val name: String,
                val reason: String,
                val environment: (String) -> String? = password,
                val sellerConfig: (String) -> Path,
            )

            val past = Instant.now() - Duration.ofDays(60)
            val future = Instant.now() + Duration.ofDays(60)
            withData(
                nameFn = { it.name },
                Case("die Variable fehlt", "RECHNUNGSGENERATOR_SIGNATUR_PASSWORT", environment = { null }) { sellerConfigWith(it) },
                Case("die Datei fehlt", "Es gibt sie nicht.") { sellerConfigNaming(it) },
                Case("das Passwort passt nicht", "Das Passwort passt nicht.", environment = { "falsch" }) { sellerConfigWith(it) },
                Case("kein Schlüssel", "keinen Schlüssel") { sellerConfigWith(it, keys = emptyArray()) },
                Case("zwei Schlüssel", "2 Schlüssel") { sellerConfigWith(it, TestKeys.entry(), TestKeys.entry(algorithm = "EC")) },
                Case("abgelaufen", "galt nur bis") { sellerConfigWith(it, TestKeys.entry(notBefore = past, notAfter = past)) },
                Case("noch nicht gültig", "gilt erst ab") { sellerConfigWith(it, TestKeys.entry(notBefore = future, notAfter = future)) },
            ) { case ->
                val keyFile = "${case.name.replace(' ', '-')}.p12"
                val config = case.sellerConfig(keyFile)
                val fake = FakeTypesetter()

                val failure =
                    shouldThrow<InputFileException> {
                        generate(fake, "-o", target(case.name).toString(), sellerConfigFile = config, environment = case.environment)
                    }

                failure.message!! shouldContain config.toString()
                failure.message!! shouldContain dir.resolve(keyFile).toString()
                failure.message!! shouldContain case.reason
                fake.sources shouldBe null
            }
        }
    }

    test("das PDF landet am gewünschten Ort, und das Ergebnis steht in der Ausgabe") {
        val target = inputDir.resolve("ergebnis.pdf")

        val output = generate(FakeTypesetter(), "-o", target.toString())

        target.exists() shouldBe true
        target.readText() shouldContain "%PDF"
        output shouldContainInOrder listOf(target.toString(), "PDF/A-1b: gültig")
    }

    test("das Arbeitsverzeichnis wird aufgeräumt") {
        val fake = FakeTypesetter()

        generate(fake, "-o", inputDir.resolve("weg.pdf").toString())

        fake.workingDir!!.exists() shouldBe false
    }

    test("mit --arbeitsdateien-behalten bleibt es stehen und wird genannt") {
        val fake = FakeTypesetter()

        val output = generate(fake, "-o", inputDir.resolve("bleibt.pdf").toString(), "--arbeitsdateien-behalten")

        fake.workingDir!!.exists() shouldBe true
        output.last() shouldContain "Arbeitsdateien:"
    }

    test("ein nicht beschreibbares Ziel nennt die Zieldatei, und nur einmal") {
        // NoSuchFileException trägt in message nur den Pfad.
        val target = inputDir.resolve("gibt-es-nicht").resolve("ergebnis.pdf")

        val error = shouldThrow<CliktError> { generate(FakeTypesetter(), "-o", target.toString()) }

        error.message shouldBe "Die Datei $target konnte nicht geschrieben werden."
    }

    // Hält die Abschrift in einrichten gleich (#327). Ein Ort unter einer Datei
    // braucht keine Dateirechte, die ein Lauf als root überginge.
    test("ein nicht beschreibbares Ziel meldet sich wie bei einrichten") {
        val blocked = inputDir.resolve("blockiert").also { it.writeText("") }
        val generateTarget = blocked.resolve("ergebnis.pdf")
        val setupTarget = blocked.resolve(Root.FOLDER).resolve(Root.SELLER_CONFIG)

        val generateError = shouldThrow<CliktError> { generate(FakeTypesetter(), "-o", generateTarget.toString()) }
        val setupError = shouldThrow<CliktError> { SetupCommand(blocked).parse(emptyArray()) }

        val message = generateError.message!!.replace(generateTarget.toString(), "<ziel>")
        message shouldStartWith "Die Datei <ziel> konnte nicht geschrieben werden: "
        setupError.message!!.replace(setupTarget.toString(), "<ziel>") shouldBe message
    }

    // #300
    test("eine IOException aus dem Satz wird nicht zum Schreibfehler") {
        val error =
            shouldThrow<IOException> {
                generate(FakeTypesetter(ioFailure = "kein Platz im Temp-Verzeichnis"), "-o", inputDir.resolve("nie.pdf").toString())
            }

        error.message shouldBe "kein Platz im Temp-Verzeichnis"
    }

    test("ein ungültiges PDF/A ist ein Fehler der Werkzeuge") {
        // Exitcode und Kanal prüft MainTest (#119).
        val error =
            shouldThrow<ToolchainException> {
                generate(FakeTypesetter(valid = false), "-o", inputDir.resolve("ungueltig.pdf").toString())
            }

        error.message!! shouldContain "kein gültiges PDF/A-1b"
    }

    test("auch ein ungültiges PDF/A lässt kein Arbeitsverzeichnis zurück") {
        val fake = FakeTypesetter(valid = false)

        shouldThrow<ToolchainException> { generate(fake, "-o", inputDir.resolve("ungueltig2.pdf").toString()) }

        fake.workingDir!!.exists() shouldBe false
    }

    test("ein ungültiges PDF/A legt keine Datei an und sagt, wie man es ansieht") {
        val target = inputDir.resolve("nie-da.pdf")

        val error = shouldThrow<ToolchainException> { generate(FakeTypesetter(valid = false), "-o", target.toString()) }

        target.exists() shouldBe false
        error.message!! shouldContain "--arbeitsdateien-behalten"
    }

    test("ein ungültiges PDF/A ersetzt keine vorhandene Datei, auch nicht mit --ueberschreiben") {
        val target = inputDir.resolve("verschickt.pdf").also { it.writeText("das verschickte Original") }

        val error =
            shouldThrow<ToolchainException> {
                generate(FakeTypesetter(valid = false), "-o", target.toString(), "--ueberschreiben")
            }

        target.readText() shouldBe "das verschickte Original"
        error.message!! shouldContain "6.1.2"
    }

    test("eine vorhandene Zieldatei bleibt ohne --ueberschreiben unangetastet") {
        val target = inputDir.resolve("vorhanden.pdf").also { it.writeText("das verschickte Original") }
        val fake = FakeTypesetter()

        val error = shouldThrow<CliktError> { generate(fake, "-o", target.toString()) }

        error.statusCode shouldBe 1
        error.message!! shouldContain "--ueberschreiben"
        target.readText() shouldBe "das verschickte Original"
        // Geprüft wird vor dem Satz.
        fake.workingDir shouldBe null
    }

    test("mit --ueberschreiben wird eine vorhandene Zieldatei ersetzt") {
        val target = inputDir.resolve("entwurf.pdf").also { it.writeText("der erste Entwurf") }

        generate(FakeTypesetter(), "-o", target.toString(), "--ueberschreiben")

        target.readText() shouldContain "%PDF"
    }

    test("der Jobname kommt aus Rechnungsart und -nummer") {
        val fake = FakeTypesetter()

        generate(fake, "-o", inputDir.resolve("jobname.pdf").toString())

        fake.jobName shouldBe "Rechnung-R26-042"
    }

    // Je Test ein eigenes Verzeichnis, denn ohne -o entscheidet die Rechnungsdatei, wo das PDF entsteht.
    context("ohne -o entsteht das PDF neben der Rechnungsdatei (ADR-0018)") {
        fun invoiceFile(name: String) =
            createTempDirectory("ohne-ausgabe").resolve(name).also { it.writeText(resource("rechnung.yaml")) }

        test("im Verzeichnis der Rechnungsdatei und mit ihrem Namen, nicht mit dem aus der Nummer") {
            val file = invoiceFile("R.yaml")
            val fake = FakeTypesetter()

            val output = generate(fake, invoiceFile = file)

            val pdf = file.resolveSibling("R.pdf")
            pdf.readText() shouldContain "%PDF"
            output.first() shouldBe pdf.toString()
            // Der Name des PDF hängt nicht am Jobnamen (ADR-0045).
            fake.jobName shouldBe "Rechnung-R26-042"
        }

        test("aus .yml wird .pdf") {
            val file = invoiceFile("R.yml")

            generate(FakeTypesetter(), invoiceFile = file)

            file.resolveSibling("R.pdf").exists() shouldBe true
        }

        test("eine Datei ohne Endung bekommt .pdf angehängt") {
            val file = invoiceFile("R")

            generate(FakeTypesetter(), invoiceFile = file)

            file.resolveSibling("R.pdf").exists() shouldBe true
        }

        test("die Ausgabe nennt das Ziel so, wie die Rechnungsdatei angegeben wurde") {
            // Mit ../ bis ins Temp-Verzeichnis, aber relativ.
            val file = invoiceFile("R.yaml")
            val relative = Path.of("").toAbsolutePath().relativize(file)

            val output = generate(FakeTypesetter(), invoiceFile = relative)

            output.first() shouldBe relative.resolveSibling("R.pdf").toString()
        }

        test("der Überschreibschutz greift auch hier") {
            val file = invoiceFile("R.yaml")
            val pdf = file.resolveSibling("R.pdf").also { it.writeText("das verschickte Original") }

            val error = shouldThrow<CliktError> { generate(FakeTypesetter(), invoiceFile = file) }

            error.message!! shouldContain "--ueberschreiben"
            pdf.readText() shouldBe "das verschickte Original"
        }
    }

    // Auch nicht mit `--ueberschreiben`: Die Eingabe zu zerstören ist kein Nachbessern.
    context("das Ziel ist nie die Rechnungsdatei") {
        fun invoiceFile(name: String) =
            createTempDirectory("ziel-eingabe").resolve(name).also { it.writeText(resource("rechnung.yaml")) }

        listOf(emptyList(), listOf("--ueberschreiben")).forEach { flags ->
            test("-o auf die Rechnungsdatei bricht ab ${if (flags.isEmpty()) "ohne" else "mit"} --ueberschreiben") {
                val file = invoiceFile("R.yaml")
                val fake = FakeTypesetter()

                val error =
                    shouldThrow<CliktError> {
                        generate(fake, "-o", file.toString(), *flags.toTypedArray(), invoiceFile = file)
                    }

                error.statusCode shouldBe 1
                error.message!! shouldContain "Rechnungsdatei selbst"
                file.readText() shouldBe resource("rechnung.yaml")
                fake.workingDir shouldBe null
            }
        }

        test("auch unter anderer Schreibweise derselben Datei") {
            val file = invoiceFile("R.yaml")

            shouldThrow<CliktError> {
                generate(FakeTypesetter(), "-o", file.resolveSibling("./R.yaml").toString(), "--ueberschreiben", invoiceFile = file)
            }

            file.readText() shouldBe resource("rechnung.yaml")
        }

        test("heißt die Rechnungsdatei selbst .pdf, bricht auch der Lauf ohne -o ab") {
            val file = invoiceFile("R.pdf")

            val error =
                shouldThrow<CliktError> { generate(FakeTypesetter(), "--ueberschreiben", invoiceFile = file) }

            error.message!! shouldContain "Rechnungsdatei selbst"
            file.readText() shouldBe resource("rechnung.yaml")
        }
    }

    test("das PDF trägt das Rechnungsdatum als Erstellungsdatum") {
        val fake = FakeTypesetter()

        generate(fake, "-o", inputDir.resolve("datum.pdf").toString())

        fake.sources!!.creationDate shouldBe LocalDate.of(2026, 8, 14)
    }

    // #202
    test("die Metadaten kommen beim Typesetter an") {
        val fake = FakeTypesetter()

        generate(fake, "-o", inputDir.resolve("metadaten.pdf").toString())

        fake.sources!!.xmpMetadata shouldContain "\\Title{Rechnung R26-042}"
    }

    context("--oeffnen") {
        test("öffnet genau die Zieldatei, und zwar nach der Ausgabe") {
            val target = inputDir.resolve("oeffnen.pdf")
            val output = mutableListOf<String>()
            var outputAtOpen: List<String>? = null
            val viewer = FakePdfViewer(onOpen = { outputAtOpen = output.toList() })

            generate(FakeTypesetter(), "-o", target.toString(), "--oeffnen", viewer = viewer, output = output)

            viewer.opened shouldBe listOf(target)
            output shouldContainInOrder listOf(target.toString(), "PDF/A-1b: gültig")
            outputAtOpen shouldBe output
        }

        test("ohne den Schalter öffnet sich nichts") {
            val viewer = FakePdfViewer()

            generate(FakeTypesetter(), "-o", inputDir.resolve("nicht-oeffnen.pdf").toString(), viewer = viewer)

            viewer.opened shouldBe emptyList()
        }

        test("ein ungültiges PDF/A öffnet sich nicht, auch nicht mit --arbeitsdateien-behalten") {
            val viewer = FakePdfViewer()

            shouldThrow<ToolchainException> {
                generate(
                    FakeTypesetter(valid = false),
                    "-o",
                    inputDir.resolve("ungueltig-oeffnen.pdf").toString(),
                    "--oeffnen",
                    "--arbeitsdateien-behalten",
                    viewer = viewer,
                )
            }

            viewer.opened shouldBe emptyList()
        }

        test("bricht erzeuge an einer vorhandenen Zieldatei ab, öffnet sich auch die nicht") {
            val target = inputDir.resolve("vorhanden-oeffnen.pdf").also { it.writeText("das verschickte Original") }
            val viewer = FakePdfViewer()

            shouldThrow<CliktError> { generate(FakeTypesetter(), "-o", target.toString(), "--oeffnen", viewer = viewer) }

            viewer.opened shouldBe emptyList()
        }

        test("scheitert das Öffnen, bleibt es ein Erfolg – mit einem Hinweis als letzter Zeile") {
            val target = inputDir.resolve("viewer-fehlt.pdf")
            val viewer = FakePdfViewer(result = ViewerResult.Failed("open endete mit Exitcode 1."))

            // Nur die Reihenfolge; Exitcode und Kanal liest MainTest (#153).
            val output = generate(FakeTypesetter(), "-o", target.toString(), "--oeffnen", viewer = viewer)

            target.exists() shouldBe true
            output.last() shouldBe "Hinweis: Das PDF konnte nicht geöffnet werden: open endete mit Exitcode 1."
        }
    }

    context("logo (#198)") {
        val logoDir = createTempDirectory("kommando-logo")
        val logo = logoDir.resolve("logo.tex").also { it.writeText(resource("logo.tex")) }

        fun sellerConfigWithLogo(design: String) =
            logoDir.resolve("stammdaten-$design.yaml").also {
                it.writeText(resource("stammdaten.yaml") + "design: $design\nlogo: logo.tex\n")
            }

        fun target(name: String) = inputDir.resolve("$name.pdf").toString()

        test("jedes Design bekommt das Logo als weitere Datei mit") {
            listOf("helsinki", "prag").forEach { design ->
                withClue(design) {
                    val fake = FakeTypesetter()

                    generate(fake, "-o", target("logo-$design"), sellerConfigFile = sellerConfigWithLogo(design))

                    fake.sources!!.files.keys shouldBe setOf(Foundation.FILE_NAME, Template.LANGUAGE_FILE_NAME, "logo.tex")
                    fake.sources!!
                        .files
                        .getValue("logo.tex")
                        .decodeToString() shouldBe logo.readText()
                }
            }
        }

        test("scheitert der Satz, nennt die Meldung das Logo mit seinem Pfad") {
            val error =
                shouldThrow<ToolchainException> {
                    generate(
                        FakeTypesetter(
                            typesettingFailure = { LatexFailedException("lualatex konnte Rechnung-R26-042.tex nicht übersetzen") },
                        ),
                        "-o",
                        target("logo-kaputt"),
                        sellerConfigFile = sellerConfigWithLogo("prag"),
                    )
                }

            error.message!! shouldContain "nicht übersetzen"
            error.message!! shouldContain "Die Stammdaten nennen ein Logo (${logo.toAbsolutePath()})"
        }

        // Mit dem echten Typesetter: Erst LatexCompiler macht aus der Zeitüberschreitung einen Satzfehler.
        test("hängt der Satz über die Zeitgrenze, nennt die Meldung das Logo mit seinem Pfad (#507)") {
            val hanging = LuaLatexTypesetter(BuiltInPdfAValidator, FakeProcessRunner(FakeProcessRunner.Run(timedOut = true)))

            val error =
                shouldThrow<ToolchainException> {
                    generate(hanging, "-o", target("logo-haengt"), sellerConfigFile = sellerConfigWithLogo("prag"))
                }

            error.message!! shouldContain "lualatex hat nach 2m nicht geantwortet"
            error.message!! shouldContain "Die Stammdaten nennen ein Logo (${logo.toAbsolutePath()})"
        }

        test("auch ein ungültiges PDF/A nennt das Logo, denn es kann daran liegen") {
            val error =
                shouldThrow<ToolchainException> {
                    generate(FakeTypesetter(valid = false), "-o", target("logo-ungueltig"), sellerConfigFile = sellerConfigWithLogo("prag"))
                }

            error.message!! shouldContain "kein gültiges PDF/A-1b"
            error.message!! shouldContain "Die Stammdaten nennen ein Logo"
        }

        // #386, #491
        test("scheitern Prüfer, XML oder Einbetten, nennt die Meldung das Logo nicht, denn daran kann es nicht liegen") {
            listOf(
                "verapdf brach mit Exitcode 7 ab",
                "veraPDF konnte Rechnung-R26-042.pdf nicht prüfen",
                "Das XML der E-Rechnung ist ungültig.",
                "Die E-Rechnung ließ sich nicht in Rechnung-R26-042.pdf einbetten",
            ).forEach { failure ->
                withClue(failure) {
                    val error =
                        shouldThrow<ToolchainException> {
                            generate(
                                FakeTypesetter(failure = failure),
                                "--zugferd",
                                "-o",
                                target("logo-kein-satzfehler"),
                                sellerConfigFile = sellerConfigWithLogo("prag"),
                            )
                        }

                    error.message!! shouldContain failure
                    error.message!! shouldNotContain "Logo"
                }
            }
        }

        test("ohne Logo in den Stammdaten nennt die Meldung keines") {
            val error =
                shouldThrow<ToolchainException> {
                    generate(
                        FakeTypesetter(
                            typesettingFailure = { LatexFailedException("lualatex konnte Rechnung-R26-042.tex nicht übersetzen") },
                        ),
                        "-o",
                        target("ohne-logo-kaputt"),
                    )
                }

            error.message!! shouldNotContain "Logo"
        }
    }

    test("die Hinweise für die eigene Akte stehen nach dem Ergebnis, nicht davor") {
        // Die einfache Bestätigungsabfrage ergibt einen Hinweis für die eigene Akte.
        val austrianInvoice =
            inputDir.resolve("oesterreich.yaml").also {
                it.writeText(
                    resource("rechnung.yaml")
                        .replace("ort: Nürnberg", "ort: Wien\n    land: AT")
                        .replace(
                            "  referenz: BST-2026-0815",
                            """
                            |  umsatzsteuer-id: ATU12345678
                            |  ust-id-geprueft:
                            |    am: 2026-08-01
                            |    verfahren: einfach
                            |    nachweis: BZSt-Protokoll 4711
                            """.trimMargin(),
                        ).replace(
                            "    einzelpreis: 95.00",
                            "    einzelpreis: 95.00\n    ust-satz: 0\n    steuerkategorie: AE",
                        ).replace(
                            "    einzelpreis: 120.00",
                            "    einzelpreis: 120.00\n    ust-satz: 0\n    steuerkategorie: AE",
                        ),
                )
            }

        val output = mutableListOf<String>()
        val command = RechnungsgeneratorCommand({ FakeTypesetter() })
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
        command.parse(
            arrayOf(
                "erzeuge",
                austrianInvoice.toString(),
                "-s",
                sellerConfig.toString(),
                "-o",
                inputDir.resolve("at.pdf").toString(),
            ),
        )

        val result = output.indexOfFirst { it.contains("PDF/A-1b") }
        val hint = output.indexOfFirst { it.startsWith("Hinweis:") }
        (hint > result) shouldBe true
        output[hint] shouldContain "nicht qualifiziert"
    }

    // #507: Die Meldung zitiert Zeilen der .tex, und ohne den Schalter ist sie gelöscht.
    test("scheitert der Satz, sagt die Meldung, wo die Arbeitsdateien liegen oder wie sie liegen bleiben") {
        val typesetter =
            FakeTypesetter(typesettingFailure = { LatexFailedException("lualatex konnte Rechnung-R26-042.tex nicht übersetzen") })

        val withoutFlag =
            shouldThrow<ToolchainException> { generate(typesetter, "-o", inputDir.resolve("satz-ohne.pdf").toString()) }
        val withFlag =
            shouldThrow<ToolchainException> {
                generate(typesetter, "-o", inputDir.resolve("satz-mit.pdf").toString(), "--arbeitsdateien-behalten")
            }

        withoutFlag.message!! shouldContain
            "Mit --arbeitsdateien-behalten bleiben die Arbeitsdateien samt Rechnung-R26-042.tex zum Ansehen liegen."
        withFlag.message!! shouldContain "Die Arbeitsdateien samt Rechnung-R26-042.tex liegen unter ${typesetter.workingDir}."
        typesetter.workingDir!!.exists() shouldBe true
    }

    // #480
    test("was über den Rand steht, ist ein Hinweis nach dem Ergebnis, und das PDF liegt am Ziel") {
        val target = inputDir.resolve("zu-breit.pdf")

        val output = generate(FakeTypesetter(overflowHint = "Etwas steht über den Rand."), "-o", target.toString())

        target.exists() shouldBe true
        output.indexOfFirst { it.contains("PDF/A-1b") } shouldBeLessThan
            output.indexOfFirst { it.startsWith("Hinweis: Etwas steht über den Rand.") }
    }

    // #488: Ohne den Schalter ist die .tex gelöscht, die der Hinweis nennt.
    test("der Hinweis auf den Überstand sagt, wo die .tex liegt oder wie sie liegen bleibt") {
        val typesetter = FakeTypesetter(overflowHint = "In Rechnung-R26-042.tex steht etwas über den Rand.")

        val withoutFlag = generate(typesetter, "-o", inputDir.resolve("ohne.pdf").toString())
        val withFlag = generate(typesetter, "-o", inputDir.resolve("mit.pdf").toString(), "--arbeitsdateien-behalten")

        withoutFlag.single { it.startsWith("Hinweis: In Rechnung-R26-042.tex") } shouldContain
            "Mit --arbeitsdateien-behalten bleibt Rechnung-R26-042.tex zum Ansehen liegen."
        withFlag.single { it.startsWith("Hinweis: In Rechnung-R26-042.tex") } shouldContain
            Regex("""Die Datei liegt unter \S+/Rechnung-R26-042\.tex\.""")
    }

    // #493
    test("verlangte der letzte Lauf noch einen, ist das ein Hinweis nach dem Ergebnis, und das PDF liegt am Ziel") {
        val target = inputDir.resolve("ohne-letzten-lauf.pdf")

        val output = generate(FakeTypesetter(rerunHint = "lualatex verlangte noch einen Lauf."), "-o", target.toString())

        target.exists() shouldBe true
        output.indexOfFirst { it.contains("PDF/A-1b") } shouldBeLessThan
            output.indexOfFirst { it == "Hinweis: lualatex verlangte noch einen Lauf." }
    }

    context("ohne -s kommen die Stammdaten aus der Wurzel (ADR-0015)") {
        // [company] steht später im Satz und zeigt, welche Stammdaten gelesen wurden.
        fun archive(company: String? = null): Path {
            val root = createTempDirectory("wurzel-erzeuge")
            if (company != null) {
                root
                    .resolve(Root.FOLDER)
                    .createDirectories()
                    .resolve(Root.SELLER_CONFIG)
                    .writeText(resource("stammdaten.yaml").replace("Muster IT-Consulting UG (haftungsbeschränkt)", company))
            }
            root
                .resolve("2026")
                .createDirectories()
                .resolve("rechnung.yaml")
                .writeText(resource("rechnung.yaml"))
            return root
        }

        test("gesucht wird von der Rechnungsdatei aus, nicht im Arbeitsverzeichnis") {
            // Im Arbeitsverzeichnis des Testlaufs, dem Projekt, liegt keine Wurzel.
            val root = archive("Wurzelfirma UG")
            val fake = FakeTypesetter()

            val result =
                runCli(
                    "erzeuge",
                    root.resolve("2026/rechnung.yaml").toString(),
                    "-o",
                    root.resolve("ziel.pdf").toString(),
                    typesetter = fake,
                )

            result.exitCode shouldBe 0
            fake.sources!!.tex shouldContain "Wurzelfirma UG"
        }

        test("ohne Wurzel bricht der Lauf ab und nennt den Ausweg") {
            val withoutRoot = archive()

            val result = runCli("erzeuge", withoutRoot.resolve("2026/rechnung.yaml").toString())

            result.exitCode shouldBe 1
            result.out shouldBe ""
            result.err shouldContain Root.FOLDER
            result.err shouldContain "-s"
        }
    }
})

private fun resource(name: String) = Path.of("src/test/resources/$name").readText()
