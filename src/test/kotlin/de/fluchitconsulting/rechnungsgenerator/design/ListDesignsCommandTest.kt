package de.fluchitconsulting.rechnungsgenerator.design

import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import de.fluchitconsulting.rechnungsgenerator.RechnungsgeneratorCommand
import de.fluchitconsulting.rechnungsgenerator.core.model.ownDesignZip
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** #626 */
class ListDesignsCommandTest : FunSpec({

    lateinit var sellerConfig: Path

    beforeEach {
        sellerConfig =
            createTempDirectory("design-liste").resolve("stammdaten.yaml").also {
                it.writeText(Path.of("src/test/resources/stammdaten.yaml").readText())
            }
    }

    fun run(vararg command: String): List<String> {
        val output = mutableListOf<String>()
        val root = RechnungsgeneratorCommand()
        root.context { echoMessage = { _, message, _, _ -> output += message.toString() } }
        root.parse(arrayOf("design", *command, "-s", sellerConfig.toString()))
        return output
    }

    val designs = { sellerConfig.toAbsolutePath().parent.resolve("designs") }

    test("ohne eigene Designs die eingebauten mit Sprachen und Währungen") {
        run("liste") shouldContainExactly
            listOf(
                "Eingebaut:",
                "  helsinki: Sprachen de-DE, en-GB, en-US; Währungen EUR, USD, GBP, PLN, CZK, RON, SEK, NOK, CHF",
                "  prag: Sprachen de-DE, en-GB, en-US; Währungen EUR, USD, GBP, PLN, CZK, RON, SEK, NOK, CHF",
                "Eigene unter ${designs()}:",
                "  keine; design neu <name> legt eines an.",
            )
    }

    test("ein eigenes wie ein eingebautes; was nicht geladen wird, sagt warum, statt die Liste abzubrechen") {
        run("neu", "mein", "--von", "prag")
        designs().resolve("prag").createDirectories()
        designs().resolve("Gross Geschrieben").createDirectories()
        designs()
            .resolve("kaputt")
            .createDirectories()
            .resolve("design.yaml")
            .writeText("vertrag: 99\n")

        val own = run("liste").dropWhile { !it.startsWith("Eigene") }.drop(1)

        own.size shouldBe 4
        own[0] shouldBe "  Gross Geschrieben: wird nicht geladen, kein gültiger Designname"
        own[1] shouldStartWith "  kaputt: fehlerhaft. "
        own[2] shouldStartWith "  mein: Sprachen de-DE, en-GB, en-US; Währungen EUR"
        own[3] shouldBe "  prag: wird nicht geladen, das eingebaute Design gleichen Namens geht vor"
    }

    test("ein ZIP wie einen Ordner, mit der Herkunft dahinter; Konflikt und ungültiger Name als Fehler des Designs (#698)") {
        ownDesignZip(sellerConfig, "havana")
        run("neu", "doppelt", "--von", "prag")
        ownDesignZip(sellerConfig, "doppelt")
        ownDesignZip(sellerConfig, "Havana Design")
        designs().resolve("notizen.txt").writeText("kein Design")

        val own = run("liste").dropWhile { !it.startsWith("Eigene") }.drop(1)

        own.size shouldBe 3
        own[0] shouldBe "  Havana Design.zip: wird nicht geladen, kein gültiger Designname"
        own[1] shouldStartWith "  doppelt und doppelt.zip: fehlerhaft. Das Design doppelt liegt zweimal neben den Stammdaten"
        own[2] shouldBe "  havana: Sprachen de-DE, en-GB, en-US; Währungen EUR, USD, GBP, PLN, CZK, RON, SEK, NOK, CHF (havana.zip)"
    }
})
