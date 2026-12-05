package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import de.fluchitconsulting.rechnungsgenerator.RechnungsgeneratorCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.copyOfBuiltIn
import de.fluchitconsulting.rechnungsgenerator.pdf.render.Template
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.DroppedContentException
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.FakeTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LatexFailedException
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.PdfSources
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Toolchain
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** #624 */
class CheckDesignCommandTest : FunSpec({

    val root = createTempDirectory("design-pruefen")
    val sellerConfig =
        root.resolve("stammdaten.yaml").also { it.writeText(Path.of("src/test/resources/stammdaten.yaml").readText()) }

    fun copyOf(
        design: Design.BuiltIn,
        name: String,
    ) = copyOfBuiltIn(design, root.resolve("designs/$name"))

    // Die Sprachdateien und Wörter der übrigen Sprachen bleiben liegen; es zählt, was unter sprachen steht.
    fun copyOf(
        design: Design.BuiltIn,
        name: String,
        languages: String,
        currencies: String,
    ) {
        val manifest = copyOf(design, name).resolve("design.yaml")
        manifest.writeText(
            manifest
                .readText()
                .replace(Regex("(?m)^sprachen: .*$"), "sprachen: $languages")
                .replace(Regex("(?m)^waehrungen: .*$"), "waehrungen: $currencies"),
        )
    }

    fun check(
        typesetter: TypesetterFactory,
        vararg args: String,
    ): List<String> {
        val output = mutableListOf<String>()
        val command = RechnungsgeneratorCommand(typesetter)
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
        command.parse(arrayOf("design", "pruefen", *args, "-s", sellerConfig.toString()))
        return output
    }

    test("die mitgelieferten Beispiele gleichen denen der Tests, Zeichen für Zeichen") {
        Path.of("src/main/resources/beispiele").listDirectoryEntries().forEach { bundled ->
            withClue(bundled.name) { bundled.readText() shouldBe Path.of("src/test/resources/${bundled.name}").readText() }
        }
    }

    test("jedes Beispiel zweimal, als PDF/A-1b und als E-Rechnung; was scheitert, nennt Beispiel, Sprache und Lücke") {
        // Der FakeTypesetter liefert für jedes Beispiel das PDF von rechnung.yaml: Nur dieses besteht.
        copyOf(Design.HELSINKI, "kopie")
        val output = mutableListOf<String>()

        val error =
            shouldThrow<ToolchainException> {
                val command = RechnungsgeneratorCommand({ FakeTypesetter() })
                command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
                command.parse(arrayOf("design", "pruefen", "kopie", "-s", sellerConfig.toString()))
            }

        output shouldContain "rechnung de-DE (PDF/A-1b): in Ordnung"
        output shouldContain "rechnung de-DE (PDF/A-3u): in Ordnung"
        error.message!! shouldContain "Das Design kopie besteht die Prüfung nicht"
        error.message!! shouldContain "teilrechnung de-DE (PDF/A-1b):\n  "
        error.message!! shouldContain "steht nicht im PDF"
    }

    test("jedes Blatt steht im geprüften Design, nicht in dem der Stammdaten (#701)") {
        // Die Stammdaten nennen kein Design, es gilt helsinki.
        val sources = mutableListOf<PdfSources>()
        val typesetter =
            FakeTypesetter(typesettingFailure = {
                sources += it
                null
            })

        shouldThrow<ToolchainException> { check({ typesetter }, "prag") }

        sources.shouldNotBeEmpty()
        sources.forEach { String(it.files.getValue(Template.LANGUAGE_FILE_NAME)) shouldStartWith "%% Die Sprachdatei von prag" }
    }

    test("ein Beispiel ohne Sprache in jeder des Designs, eines in fremder Währung nicht, und je Sprache die Zeichenprobe") {
        copyOf(Design.HELSINKI, "englisch-in-euro", languages = "[en-GB]", currencies = "[EUR]")
        val output = mutableListOf<String>()
        val command = DesignCommand({ FakeTypesetter() })
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }

        shouldThrow<ToolchainException> { command.parse(arrayOf("pruefen", "englisch-in-euro", "-s", sellerConfig.toString())) }

        val inEnglish =
            listOf(
                "rechnung",
                "teilrechnung",
                "abschlagsrechnung",
                "schlussrechnung",
                "stornorechnung",
                "reverse-charge",
                "skonto",
                "viele-positionen",
            )
        output.map { it.substringBefore(":") } shouldContainExactly
            inEnglish.flatMap { listOf("$it en-GB (PDF/A-1b)", "$it en-GB (PDF/A-3u)") } + "Zeichenprobe en-GB (PDF/A-1b)"
    }

    test("passt kein Beispiel in Sprachen und Währungen des Designs, setzt es doch die Zeichenprobe") {
        copyOf(Design.HELSINKI, "nur-franken", languages = "[de-DE]", currencies = "[CHF]")
        val output = mutableListOf<String>()
        val command = DesignCommand({ FakeTypesetter() })
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }

        shouldThrow<ToolchainException> { command.parse(arrayOf("pruefen", "nur-franken", "-s", sellerConfig.toString())) }

        output.map { it.substringBefore(":") } shouldContainExactly listOf("Zeichenprobe de-DE (PDF/A-1b)")
    }

    context("ein Blatt je Sprache vorweg: Scheitert daran lualatex, hört design pruefen auf (#697)") {
        // Deutsch und Englisch, in Euro: Der Vorlauf setzt rechnung de-DE und rechnung en-GB, beide als PDF/A-1b.
        fun failingCheck(
            name: String,
            typesetter: FakeTypesetter,
            examples: List<String> = EXAMPLES,
        ): Pair<List<String>, ToolchainException> {
            copyOf(Design.HELSINKI, name, languages = "[de-DE, en-GB]", currencies = "[EUR]")
            val output = mutableListOf<String>()
            val command = DesignCommand({ typesetter }, examples)
            command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
            val error = shouldThrow<ToolchainException> { command.parse(arrayOf("pruefen", name, "-s", sellerConfig.toString())) }
            return output to error
        }

        fun latexFailure() = LatexFailedException("lualatex konnte Rechnung.tex nicht übersetzen:\n\n! Undefined control sequence.")

        // Die erste Zeile jeder Sprachdatei nennt ihre Sprache.
        fun inEnglish(sources: PdfSources) =
            sources.files
                .getValue("sprache.tex")
                .decodeToString()
                .lineSequence()
                .first()
                .contains("en-GB")

        test("scheitert es in jeder Sprache, endet es nach dem ersten Blatt und nennt Blatt und Meldung einmal") {
            var sheets = 0

            val (output, error) =
                failingCheck(
                    "kaputt",
                    FakeTypesetter(typesettingFailure = {
                        sheets++
                        latexFailure()
                    }),
                )

            sheets shouldBe 1
            output shouldBe emptyList()
            error.message!! shouldContain "Das Design kaputt besteht die Prüfung nicht. Schon rechnung de-DE (PDF/A-1b) lässt sich"
            error.message!!.split("Undefined control sequence") shouldHaveSize 2
        }

        test("scheitert es nur an einer Sprachdatei, endet es mit dem Vorlauf, ohne die übrigen Blätter zu setzen") {
            val (output, error) =
                failingCheck("englisch-kaputt", FakeTypesetter(typesettingFailure = { if (inEnglish(it)) latexFailure() else null }))

            output shouldContainExactly listOf("rechnung de-DE (PDF/A-1b): in Ordnung")
            error.message!! shouldContain "Schon rechnung en-GB (PDF/A-1b) lässt sich nicht setzen"
        }

        test("ein LaTeX-Fehler nach dem Vorlauf wird mit ungültigem PDF/A gesammelt, und es setzt weiter") {
            val typesetter =
                FakeTypesetter(valid = false, typesettingFailure = { if (it.einvoice != null) latexFailure() else null })

            val (output, error) = failingCheck("e-rechnung-kaputt", typesetter, examples = listOf("rechnung"))

            // Die Zeilen in der Reihenfolge des Satzes, die Befunde in der geplanten.
            output.map { it.substringBefore(":") } shouldContainExactly
                listOf(
                    "rechnung de-DE (PDF/A-1b)",
                    "rechnung en-GB (PDF/A-1b)",
                    "rechnung de-DE (PDF/A-3u)",
                    "rechnung en-GB (PDF/A-3u)",
                    "Zeichenprobe de-DE (PDF/A-1b)",
                    "Zeichenprobe en-GB (PDF/A-1b)",
                )
            val message = error.message!!
            message shouldContain "rechnung de-DE (PDF/A-3u):\n  lualatex konnte Rechnung.tex nicht übersetzen"
            message shouldContain "rechnung de-DE (PDF/A-1b):\n  "
            message shouldContain "Datei ist keine PDF/A"
            message.indexOf("rechnung de-DE (PDF/A-3u):") shouldBeLessThan message.indexOf("rechnung en-GB (PDF/A-1b):")
        }

        test("überlaufende Zeilen und fehlende Zeichen brechen nicht ab, auch im Vorlauf nicht") {
            val typesetter = FakeTypesetter(typesettingFailure = { DroppedContentException("Diese Zeichen fehlten im PDF") })

            val (output, error) = failingCheck("zeichen-fehlen", typesetter, examples = listOf("rechnung"))

            output shouldHaveSize 6
            output.forEach { it shouldContain "1 Befund(e)" }
            error.message!!.split("Diese Zeichen fehlten im PDF") shouldHaveSize 7
        }
    }

    test("ohne Namen das Design aus den Stammdaten") {
        sellerConfig.writeText(Path.of("src/test/resources/stammdaten.yaml").readText() + "design: prag\n")

        val error = shouldThrow<ToolchainException> { check({ FakeTypesetter() }) }

        error.message!! shouldContain "Das Design prag besteht die Prüfung nicht"
    }

    // #706: Ohne Namen, denn nur dann liest design pruefen die Stammdaten. Die Datei gibt es nicht.
    test("ohne Namen läuft es mit einer Signatur in den Stammdaten, ohne Passwort") {
        val stammdaten =
            createTempDirectory("mit-signatur").resolve("stammdaten.yaml").also {
                it.writeText(Path.of("src/test/resources/stammdaten.yaml").readText() + "signatur: fehlt.p12\n")
            }
        val output = mutableListOf<String>()
        val command = DesignCommand({ FakeTypesetter() }, examples = listOf("rechnung"))
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }

        // Der FakeTypesetter setzt jedes Blatt als deutsche rechnung: Es zählt, dass geprüft wird.
        shouldThrow<ToolchainException> { command.parse(arrayOf("pruefen", "-s", stammdaten.toString())) }

        output shouldContain "rechnung de-DE (PDF/A-1b): in Ordnung"
    }

    test("verdrängt ein eingebautes Design ein eigenes, nennt eine Warnung auf stderr dessen Ordner, mit und ohne Namen") {
        val stammdaten =
            createTempDirectory("verdraengt").resolve("stammdaten.yaml").also {
                it.writeText(Path.of("src/test/resources/stammdaten.yaml").readText() + "design: helsinki\n")
            }
        val shadowed = stammdaten.resolveSibling("designs/helsinki").createDirectories()

        listOf(listOf("helsinki"), emptyList()).forEach { args ->
            withClue(args) {
                val errors = mutableListOf<String>()
                val command = DesignCommand({ FakeTypesetter() }, examples = listOf("rechnung"))
                command.context { echoMessage = { _, message, _, err -> if (err) errors += message.toString() } }

                // Der FakeTypesetter setzt jedes Blatt als deutsche rechnung: Hier zählt nur die Warnung.
                shouldThrow<ToolchainException> { command.parse(listOf("pruefen") + args + listOf("-s", stammdaten.toString())) }

                errors.single() shouldContain "verdrängt das eigene in $shadowed"
            }
        }
    }

    test("ein Design, das es nicht gibt, nennt, wo es liegen müsste, und nicht die Stammdaten") {
        val error = shouldThrow<InputFileException> { check({ FakeTypesetter() }, "fehlt") }

        error.message!! shouldContain "Ein Design 'fehlt' gibt es nicht"
        error.message!! shouldContain root.resolve("designs/fehlt").toString()
        error.message!! shouldNotContain "Stammdaten"
    }

    test("mit Namen zählt von den Stammdaten nur der Ort, auch wenn sie sich nicht lesen lassen") {
        unreadableSellerConfigs.forEach { (case, text) ->
            withClue(case) {
                val unreadable = createTempDirectory("unlesbar").resolve("stammdaten.yaml").also { it.writeText(text) }
                val output = mutableListOf<String>()
                val command = DesignCommand({ FakeTypesetter() }, examples = listOf("rechnung"))
                command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }

                // Der FakeTypesetter setzt jedes Blatt als deutsche rechnung: Es zählt, dass geprüft wird.
                shouldThrow<ToolchainException> { command.parse(arrayOf("pruefen", "helsinki", "-s", unreadable.toString())) }

                output shouldContain "rechnung de-DE (PDF/A-1b): in Ordnung"
            }
        }
    }

    test("ein ungültiger Name ist ein Eingabefehler") {
        shouldThrow<InputFileException> { check({ FakeTypesetter() }, "../prag") }.message!! shouldContain "Ungültiger Designname"
    }

    // Mit LuaLaTeX, an einem Beispiel: Jedes Beispiel in prag setzt schon das Netz im Build.
    test("eine Kopie eines eingebauten Designs, nur englisch und in Euro, besteht die Prüfung").config(tags = setOf(Toolchain)) {
        copyOf(Design.PRAG, "eigenes-prag", languages = "[en-GB]", currencies = "[EUR]")
        val output = mutableListOf<String>()
        val command = DesignCommand(::LuaLatexTypesetter, examples = listOf("rechnung"))
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }

        command.parse(arrayOf("pruefen", "eigenes-prag", "-s", sellerConfig.toString()))

        output shouldContainExactly
            listOf(
                "rechnung en-GB (PDF/A-1b): in Ordnung",
                "rechnung en-GB (PDF/A-3u): in Ordnung",
                "Zeichenprobe en-GB (PDF/A-1b): in Ordnung",
                "Das Design eigenes-prag besteht die Prüfung.",
            )
    }
})
