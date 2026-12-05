package de.fluchitconsulting.rechnungsgenerator.generate

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import de.fluchitconsulting.rechnungsgenerator.core.accepted.AcceptedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.accepted.Verdict
import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.OwnDesigns
import de.fluchitconsulting.rechnungsgenerator.core.model.Root
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.rules.RejectedException
import de.fluchitconsulting.rechnungsgenerator.pdf.InvoicePdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetPdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesettingException
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.ExternalTool
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.VeraPdf
import de.fluchitconsulting.rechnungsgenerator.toolchain.signing.PdfSigner
import de.fluchitconsulting.rechnungsgenerator.toolchain.signing.SigningKey
import de.fluchitconsulting.rechnungsgenerator.toolchain.signing.SigningKeyException
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.BuiltInPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.ExternalPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.ValidationResult
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.exists
import kotlin.io.path.isSameFileAs
import kotlin.io.path.nameWithoutExtension

// Nie aus den Stammdaten und nie vom Terminal: Der rechnung-Skill ruft erzeuge ohne Terminal auf (#706).
private const val SIGNING_PASSWORD = "RECHNUNGSGENERATOR_SIGNATUR_PASSWORT"

/**
 * `rechnungsgenerator erzeuge`. Typesetter, Viewer und Umgebung kommen herein, damit ein Test alles danach ohne
 * Werkzeuge prüft.
 */
class GenerateCommand(
    private val typesetterFor: TypesetterFactory = ::LuaLatexTypesetter,
    private val viewer: PdfViewer = SystemPdfViewer,
    private val environment: (String) -> String? = System::getenv,
) : CoreCliktCommand(name = "erzeuge") {
    override fun help(context: Context) =
        "Erzeugt aus einer YAML-Rechnung ein geprüftes PDF/A-1b, mit --zugferd eine E-Rechnung als PDF/A-3u. Nennen " +
            "die Stammdaten unter signatur einen Schlüssel, ist das PDF signiert."

    private val invoiceFile by argument("rechnung.yaml", help = "Die Rechnungsdatei").path(mustExist = true, canBeDir = false)

    // Ohne Angabe von der Rechnungsdatei aus gesucht (ADR-0015), ohne Rückfall aufs Arbeitsverzeichnis.
    private val configFile by option(
        "-s",
        "--stammdaten",
        help = "Stammdaten des Rechnungsstellers; ohne Angabe aus der Wurzel über der Rechnungsdatei",
    ).path(mustExist = true, canBeDir = false)

    // Relativ zum Arbeitsverzeichnis wie -s; nur die Vorgabe hängt an der Rechnungsdatei (ADR-0018).
    private val outputFile by option(
        "-o",
        "--ausgabe",
        help = "Zieldatei; ohne Angabe neben der Rechnungsdatei, mit .pdf statt ihrer Endung",
    ).path(canBeDir = false)

    private val keepWorkFiles by option("--arbeitsdateien-behalten", help = "Das .tex und die LaTeX-Hilfsdateien nicht löschen")
        .flag()

    private val overwrite by option("--ueberschreiben", help = "Eine vorhandene Zieldatei ersetzen – zum Nachbessern eines Entwurfs")
        .flag()

    private val openAfterwards by option("--oeffnen", help = "Die fertige Rechnung im PDF-Viewer des Systems öffnen")
        .flag()

    private val zugferd by option(
        "--zugferd",
        help = "Eine E-Rechnung erzeugen: ZUGFeRD im Profil EXTENDED, das XML eingebettet in ein PDF/A-3u",
    ).flag()

    private val externalPdfACheck by option(
        "--externe-pdfa-pruefung",
        help = "Das installierte Programm verapdf prüfen lassen statt der eingebauten Bibliothek",
    ).flag()

    // Ziel, Überschreibschutz und das Urteil über das PDF/A sind Regeln der Rechnung und stehen trotzdem hier: Es
    // gibt nur einen Weg zu einer Rechnungsdatei. Mit einem zweiten müssen sie heraus (#359). Eine IOException
    // fängt nur, wer weiß, was geschrieben werden sollte (#300).
    override fun run() {
        val typesetter = typesetterFor(validator())

        // Erst die Werkzeuge prüfen: Ein Abbruch mitten im Satz wäre schwerer zu deuten.
        typesetter.checkAvailable()

        val sellerConfig = configFile ?: Root.of(invoiceFile).sellerConfig
        val config = YamlLoader.loadSellerConfig(sellerConfig)
        // Vor dem Satz: Ein Schlüssel, der sich nicht öffnen lässt, ist ein Fehler der Eingaben wie ein fehlendes Logo.
        val signingKey = config.signingKey?.let { openSigningKey(sellerConfig, it) }
        val invoice = YamlLoader.loadInvoice(invoiceFile)
        val design = OwnDesigns.chosen(sellerConfig, config, invoiceFile, invoice)
        OwnDesigns.shadowWarning(sellerConfig, design)?.let { echo(it, err = true) }

        // Alle Abbrüche auf einmal: Wer fünf Fehler hat, soll nicht fünfmal starten (#49).
        val acceptedInvoice =
            when (val verdict = AcceptedInvoice.check(CalculatedInvoice(invoice, config), design)) {
                is Verdict.Accepted -> verdict.invoice
                is Verdict.Rejected -> throw RejectedException(verdict.aborts)
            }
        val invoicePdf = InvoicePdf.of(acceptedInvoice, eInvoice = zugferd)

        // Eine angenommene Rechnung hat immer einen Jobnamen (#150); aus ihm bildet pdfx die DocumentID (#297).
        val jobName = acceptedInvoice.fileBaseName
        // Geprüft vor dem Satz: Ein Lauf, dessen Ergebnis nirgends hin darf, wäre vergeudet.
        val target = protectedTarget()

        // Im Protokoll heißt das Logo nur logo.tex; den eingetragenen Pfad kennt allein dieses Kommando (#198).
        val logoNote =
            config.logo
                ?.takeIf { invoicePdf.includesLogo }
                ?.let { "\n\nDie Stammdaten nennen ein Logo (${it.source}); ein Fehler darin bricht den Satz ebenfalls ab." }
                .orEmpty()

        WorkFiles.create(jobName, keep = keepWorkFiles).use { workFiles ->
            val typesetPdf =
                try {
                    invoicePdf.typeset(typesetter, workFiles.dir)
                } catch (e: TypesettingException) {
                    throw ToolchainException("${e.message}\n\n${workFiles.dirNote()}$logoNote", e)
                }
            // Ein ungültiges PDF/A kommt nicht ans Ziel, auch nicht mit --ueberschreiben, und endet mit Exitcode 1.
            requireValidPdfA(typesetPdf, target, workFiles, logoNote)
            requireMandatoryDetails(typesetPdf, invoicePdf, target, workFiles)
            // Signiert wird erst, was beide Prüfungen bestanden hat (#706).
            val finished = signingKey?.let { signed(typesetPdf, it, target, workFiles) } ?: Finished(typesetPdf)
            copyToTarget(finished.pdf, target)
            report(target, finished, acceptedInvoice, workFiles)
            // Zuletzt und nur für ein gültiges PDF am Ziel. Ein Fehlschlag ist ein Hinweis, der Exitcode bleibt 0.
            openIfAsked(target)
        }
    }

    // Für das gesetzte und das signierte PDF dieselbe Wahl (#706).
    private fun validator(): PdfAValidator =
        if (externalPdfACheck) ExternalPdfAValidator(VeraPdf(ExternalTool)) else BuiltInPdfAValidator

    private fun openSigningKey(
        sellerConfig: Path,
        file: Path,
    ): SigningKey {
        val named = "Die Stammdaten $sellerConfig nennen unter signatur die Datei $file."
        val password =
            environment(SIGNING_PASSWORD)
                ?: throw InputFileException(
                    "$named Ihr Passwort steht in der Umgebungsvariablen $SIGNING_PASSWORD, und die ist nicht gesetzt.",
                )
        return try {
            SigningKey.open(file, password.toCharArray())
        } catch (e: SigningKeyException) {
            throw InputFileException("$named ${e.message}")
        }
    }

    private fun protectedTarget(): Path {
        // resolveSibling hält einen relativen Pfad relativ, so nennt die Ausgabe das Ziel wie die Eingabe (ADR-0018).
        val target = outputFile ?: invoiceFile.resolveSibling("${invoiceFile.nameWithoutExtension}.pdf")
        // Vor dem Überschreibschutz. isSameFileAs statt Pfadvergleich: ./R.yaml, ein Symlink und r.YAML auf macOS.
        if (target.exists() && target.isSameFileAs(invoiceFile)) {
            throw CliktError(
                "Die Zieldatei $target ist die Rechnungsdatei selbst und wird nie ersetzt, auch nicht mit " +
                    "--ueberschreiben. Mit -o ein anderes Ziel angeben.",
            )
        }
        if (target.exists() && !overwrite) {
            throw CliktError(
                "Die Datei $target gibt es schon. Eine verschickte Rechnung wird nicht ersetzt; " +
                    "zum Nachbessern eines Entwurfs --ueberschreiben angeben.",
            )
        }
        return target
    }

    private fun requireValidPdfA(
        typesetPdf: TypesetPdf,
        target: Path,
        workFiles: WorkFiles,
        logoNote: String,
    ) {
        if (!typesetPdf.validation.valid) {
            val profile = typesetPdf.validation.profile.label
            throw ToolchainException(
                "Das erzeugte PDF ist kein gültiges $profile und wurde nicht nach $target geschrieben.\n" +
                    "${typesetPdf.validation.describe()}\n${workFiles.pdfNote(typesetPdf.pdf)}$logoNote",
            )
        }
    }

    // Ein eigenes Design kann eine Pflichtangabe unsichtbar setzen; die eingebauten hält das Netz im Build (#624).
    private fun requireMandatoryDetails(
        typesetPdf: TypesetPdf,
        invoicePdf: InvoicePdf,
        target: Path,
        workFiles: WorkFiles,
    ) {
        val design =
            when (val design = invoicePdf.design) {
                is Design.BuiltIn -> return
                is Design.Own -> design
            }
        val gaps = invoicePdf.gapsIn(typesetPdf)
        if (gaps.isEmpty()) return
        throw ToolchainException(
            "Das Design $design setzt nicht jede Pflichtangabe dieser Rechnung, das PDF wurde nicht nach $target " +
                "geschrieben:\n" + gaps.joinToString("\n") { "  ${it.describe()}" } + "\n${workFiles.pdfNote(typesetPdf.pdf)}",
        )
    }

    // Das signierte PDF noch einmal, mit derselben Wahl des Prüfers und gegen dasselbe Profil.
    private fun signed(
        typesetPdf: TypesetPdf,
        key: SigningKey,
        target: Path,
        workFiles: WorkFiles,
    ): Finished {
        val pdf = typesetPdf.pdf.resolveSibling("${typesetPdf.pdf.nameWithoutExtension}-signiert.pdf")
        PdfSigner.sign(typesetPdf.pdf, key, pdf)
        val validation = validator().validate(pdf, typesetPdf.validation.profile)
        if (!validation.valid) {
            throw ToolchainException(
                "Das signierte PDF ist kein gültiges ${validation.profile.label} mehr und wurde nicht nach $target " +
                    "geschrieben.\n${validation.describe()}\n${workFiles.pdfNote(pdf)}",
            )
        }
        return Finished(typesetPdf, pdf, validation, key)
    }

    private fun copyToTarget(
        pdf: Path,
        target: Path,
    ) {
        // Derselbe Wortlaut wie bei einrichten, gehalten von einem Test (#327). Den Grund trägt eine
        // FileSystemException in reason, message nennt nur den Pfad.
        try {
            pdf.copyTo(target, overwrite = overwrite)
        } catch (e: IOException) {
            val reason = if (e is FileSystemException) e.reason else e.message
            throw CliktError("Die Datei $target konnte nicht geschrieben werden" + (reason?.let { ": $it" } ?: "."))
        }
    }

    private fun report(
        target: Path,
        finished: Finished,
        acceptedInvoice: AcceptedInvoice,
        workFiles: WorkFiles,
    ) {
        echo("$target")
        echo(finished.validation.describe())
        finished.signedWith?.let { echo("Signiert mit dem Zertifikat ${it.describe()}.") }
        // Hinweise nach dem Ergebnis, damit sie nicht wie ein Fehler wirken.
        acceptedInvoice.hints.forEach { echo("Hinweis: ${it.describe()}") }
        if (finished.signedWith?.selfIssued == true) {
            echo(
                "Hinweis: Das Zertifikat ist selbst ausgestellt. Ein Reader zeigt, dass die Rechnung unverändert ist, " +
                    "kann aber nicht bestätigen, von wem sie stammt.",
            )
        }
        finished.typeset.overflowHint?.let { echo("Hinweis: $it\n\n${workFiles.texNote()}") }
        finished.typeset.rerunHint?.let { echo("Hinweis: $it") }
        workFiles.summary?.let { echo(it) }
    }

    private fun openIfAsked(target: Path) {
        if (openAfterwards) {
            when (val result = viewer.open(target)) {
                ViewerResult.Opened -> Unit
                is ViewerResult.Failed -> echo("Hinweis: Das PDF konnte nicht geöffnet werden: ${result.reason}")
            }
        }
    }
}

/** Was ans Ziel kommt: das gesetzte PDF oder, mit Schlüssel, das signierte, jedes geprüft (#706). */
private class Finished(
    val typeset: TypesetPdf,
    val pdf: Path = typeset.pdf,
    val validation: ValidationResult = typeset.validation,
    val signedWith: SigningKey? = null,
)
