package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import de.fluchitconsulting.rechnungsgenerator.RechnungsgeneratorCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.FakeTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Toolchain
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Path
import kotlin.io.path.copyTo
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
        design: Design,
        name: String,
    ) {
        val target = root.resolve("designs/$name").createDirectories()
        Path
            .of(
                "src/main/resources/designs/$design",
            ).listDirectoryEntries()
            .forEach { it.copyTo(target.resolve(it.name), overwrite = true) }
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

    test("jedes Beispiel zweimal, als PDF/A-1b und als E-Rechnung; was scheitert, nennt Beispiel und Lücke") {
        // Der FakeTypesetter liefert für jedes Beispiel das PDF von rechnung.yaml: Nur dieses besteht.
        copyOf(Design.HELSINKI, "kopie")
        val output = mutableListOf<String>()

        val error =
            shouldThrow<ToolchainException> {
                val command = RechnungsgeneratorCommand({ FakeTypesetter() })
                command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
                command.parse(arrayOf("design", "pruefen", "kopie", "-s", sellerConfig.toString()))
            }

        output shouldContain "rechnung (PDF/A-1b): in Ordnung"
        output shouldContain "rechnung (PDF/A-3u): in Ordnung"
        error.message!! shouldContain "Das Design kopie besteht die Prüfung nicht"
        error.message!! shouldContain "teilrechnung (PDF/A-1b):\n  "
        error.message!! shouldContain "steht nicht im PDF"
    }

    test("ohne Namen das Design aus den Stammdaten") {
        sellerConfig.writeText(Path.of("src/test/resources/stammdaten.yaml").readText() + "design: prag\n")

        val error = shouldThrow<ToolchainException> { check({ FakeTypesetter() }) }

        error.message!! shouldContain "Das Design prag besteht die Prüfung nicht"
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

                command.parse(listOf("pruefen") + args + listOf("-s", stammdaten.toString()))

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

                command.parse(arrayOf("pruefen", "helsinki", "-s", unreadable.toString()))

                output.last() shouldBe "Das Design helsinki besteht die Prüfung."
            }
        }
    }

    test("ein ungültiger Name ist ein Eingabefehler") {
        shouldThrow<InputFileException> { check({ FakeTypesetter() }, "../prag") }.message!! shouldContain "Ungültiger Designname"
    }

    // Mit LuaLaTeX, an einem Beispiel: Jedes Beispiel in prag setzt schon das Netz im Build.
    test("eine Kopie eines eingebauten Designs besteht die Prüfung").config(tags = setOf(Toolchain)) {
        copyOf(Design.PRAG, "eigenes-prag")
        val output = mutableListOf<String>()
        val command = DesignCommand(::LuaLatexTypesetter, examples = listOf("rechnung"))
        command.context { echoMessage = { _, message, _, _ -> output += message.toString() } }

        command.parse(arrayOf("pruefen", "eigenes-prag", "-s", sellerConfig.toString()))

        output shouldContainExactly
            listOf(
                "rechnung (PDF/A-1b): in Ordnung",
                "rechnung (PDF/A-3u): in Ordnung",
                "Das Design eigenes-prag besteht die Prüfung.",
            )
    }
})
