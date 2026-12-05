package de.fluchitconsulting.rechnungsgenerator.toolchain.signing

import de.fluchitconsulting.rechnungsgenerator.core.accepted.accepted
import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.execute
import de.fluchitconsulting.rechnungsgenerator.pdf.einvoice.CiiWriter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Toolchain
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.ToolchainRun
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.ExternalTool
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.VeraPdf
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.ExternalPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAProfile
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.Enabled
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.apache.pdfbox.Loader
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.text.Charsets.UTF_8

// Übersprungen, nicht bestanden: Beide Programme braucht der Build sonst nicht.
private val withPdfsig =
    if (ExternalTool.canRun("pdfsig")) Enabled.enabled else Enabled.disabled("Das Programm pdfsig fehlt (brew install poppler).")

private val withVerapdf =
    if (ExternalTool.canRun("verapdf")) Enabled.enabled else Enabled.disabled("Das Programm verapdf fehlt (brew install verapdf).")

/**
 * #706: erzeuge mit Schlüssel, mit den echten Werkzeugen. Nicht in pdf.typesetting: Dort verschöbe die Klasse die
 * Zuteilung der schweren Klassen auf die Forks (maxParallelForks in build.gradle.kts).
 */
class SignedInvoiceTest : FunSpec({
    tags(Toolchain)

    val dir = createTempDirectory("signierte-rechnung")
    val run = ToolchainRun(dir)
    val stammdaten = Path.of("src/test/resources/stammdaten.yaml")
    val withKey =
        dir.resolve("stammdaten.yaml").also { it.writeText(stammdaten.readText() + "signatur: signatur.p12\n") }
    TestKeys.file(dir.resolve("signatur.p12"))
    val password: (String) -> String? = { if (it == "RECHNUNGSGENERATOR_SIGNATUR_PASSWORT") TestKeys.PASSWORD else null }

    val flags = mapOf(PdfAProfile.PDFA_1B to emptyList(), PdfAProfile.PDFA_3U to listOf("--zugferd"))

    // Je Profil ein Lauf, den alle Tests fragen.
    val signed =
        flags.mapValues { (profile, flags) ->
            lazy { run.generate("rechnung", "signiert-${profile.cliFlag}", sellerConfig = withKey, flags = flags, environment = password) }
        }

    fun pdfsig(pdf: Path): String {
        val log = dir.resolve("${pdf.fileName}.pdfsig.txt")
        val process =
            ProcessBuilder("pdfsig", pdf.toString())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start()
        process.waitFor(30, TimeUnit.SECONDS) shouldBe true
        return log.readText()
    }

    context("das Ziel ist signiert und ein gültiges PDF/A") {
        withData(nameFn = { it.label }, flags.keys) { profile ->
            val (target, output) = signed.getValue(profile).value

            output shouldContain "${profile.label}: gültig"
            Loader.loadPDF(target.toFile()).use { it.signatureDictionaries shouldHaveSize 1 }
        }
    }

    context("auch für veraPDF ist es ein gültiges PDF/A").config(enabledOrReasonIf = { withVerapdf }) {
        withData(nameFn = { it.label }, flags.keys) { profile ->
            val validation = ExternalPdfAValidator(VeraPdf(ExternalTool)).validate(signed.getValue(profile).value.first, profile)

            withClue(validation.describe()) { validation.valid shouldBe true }
        }
    }

    context("pdfsig hält die Signatur für gültig").config(enabledOrReasonIf = { withPdfsig }) {
        withData(nameFn = { it.label }, flags.keys) { profile ->
            pdfsig(signed.getValue(profile).value.first) shouldContain "Signature Validation: Signature is Valid."
        }
    }

    // Dann bleibt der Abgleich über die Prüfsumme am unsignierten Teil möglich (ADR-0045).
    context("das PDF eines Laufs ohne Schlüssel steht Byte für Byte am Anfang des signierten") {
        withData(nameFn = { it.label }, flags.keys) { profile ->
            val (unsigned, _) = run.generate("rechnung", "unsigniert-${profile.cliFlag}", flags = flags.getValue(profile))
            val bytes = unsigned.readBytes()

            signed
                .getValue(profile)
                .value.first
                .readBytes()
                .copyOf(bytes.size)
                .contentEquals(bytes) shouldBe true
        }
    }

    test("xml liest das XML aus der signierten E-Rechnung") {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val target = signed.getValue(PdfAProfile.PDFA_3U).value.first

        val exitCode = execute(arrayOf("xml", target.toString()), PrintStream(out, true, UTF_8), PrintStream(err, true, UTF_8))

        withClue(err.toString(UTF_8)) {
            exitCode shouldBe 0
            err.toString(UTF_8) shouldBe ""
        }
        val written =
            CiiWriter
                .write(
                    CalculatedInvoice(
                        YamlLoader.loadInvoice(Path.of("src/test/resources/rechnung.yaml")),
                        YamlLoader.loadSellerConfig(stammdaten),
                    ).accepted(),
                ).toByteArray()
        out.toByteArray().contentEquals(written) shouldBe true
    }
})
