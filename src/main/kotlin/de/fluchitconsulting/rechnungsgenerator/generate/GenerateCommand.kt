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
import de.fluchitconsulting.rechnungsgenerator.core.model.Root
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.rules.RejectedException
import de.fluchitconsulting.rechnungsgenerator.generate.einvoice.CiiWriter
import de.fluchitconsulting.rechnungsgenerator.generate.render.InvoiceRenderer
import de.fluchitconsulting.rechnungsgenerator.generate.sheet.MandatoryDetails
import de.fluchitconsulting.rechnungsgenerator.generate.sheet.Sheet
import de.fluchitconsulting.rechnungsgenerator.generate.typesetting.LuaLatexTypesetter
import de.fluchitconsulting.rechnungsgenerator.generate.typesetting.TypesetPdf
import de.fluchitconsulting.rechnungsgenerator.generate.typesetting.TypesetterFactory
import de.fluchitconsulting.rechnungsgenerator.generate.typesetting.TypesettingException
import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.ExternalTool
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.VeraPdf
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.BuiltInPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.ExternalPdfAValidator
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAValidator
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.exists
import kotlin.io.path.isSameFileAs
import kotlin.io.path.nameWithoutExtension

/** `rechnungsgenerator erzeuge`. Typesetter und Viewer kommen herein, damit ein Test alles danach ohne Werkzeuge prüft. */
class GenerateCommand(
    private val typesetterFor: TypesetterFactory = ::LuaLatexTypesetter,
    private val viewer: PdfViewer = SystemPdfViewer,
) : CoreCliktCommand(name = "erzeuge") {
    override fun help(context: Context) =
        "Erzeugt aus einer YAML-Rechnung ein geprüftes PDF/A-1b, mit --zugferd eine E-Rechnung als PDF/A-3u."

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

        val config = YamlLoader.loadSellerConfig(configFile ?: Root.of(invoiceFile).sellerConfig)
        config.shadowedDesign?.let {
            echo(
                "Warnung: Das eingebaute Design ${config.design} verdrängt das eigene in $it; das eigene wird nicht geladen.",
                err = true,
            )
        }
        val invoice = YamlLoader.loadInvoice(invoiceFile)

        // Alle Abbrüche auf einmal: Wer fünf Fehler hat, soll nicht fünfmal starten (#49).
        val acceptedInvoice =
            when (val verdict = AcceptedInvoice.check(CalculatedInvoice(invoice, config))) {
                is Verdict.Accepted -> verdict.invoice
                is Verdict.Rejected -> throw RejectedException(verdict.aborts)
            }
        val einvoice = if (zugferd) CiiWriter.write(acceptedInvoice).toByteArray() else null

        // Eine angenommene Rechnung hat immer einen Jobnamen (#150); aus ihm bildet pdfx die DocumentID (#297).
        val jobName = acceptedInvoice.fileBaseName
        // Geprüft vor dem Satz: Ein Lauf, dessen Ergebnis nirgends hin darf, wäre vergeudet.
        val target = protectedTarget()

        val rendered = InvoiceRenderer.render(acceptedInvoice)
        // Im Protokoll heißt das Logo nur logo.tex; den eingetragenen Pfad kennt allein dieses Kommando (#198).
        val logoNote =
            config.logo
                ?.takeIf { rendered.includesLogo }
                ?.let { "\n\nDie Stammdaten nennen ein Logo (${it.source}); ein Fehler darin bricht den Satz ebenfalls ab." }
                .orEmpty()

        WorkFiles.create(jobName, keep = keepWorkFiles).use { workFiles ->
            val typesetPdf =
                try {
                    val sources = einvoice?.let(rendered.sources::withEInvoice) ?: rendered.sources
                    typesetter.typeset(workingDir = workFiles.dir, jobName = jobName, sources = sources)
                } catch (e: TypesettingException) {
                    throw ToolchainException("${e.message}\n\n${workFiles.dirNote()}$logoNote", e)
                }
            // Ein ungültiges PDF/A kommt nicht ans Ziel, auch nicht mit --ueberschreiben, und endet mit Exitcode 1.
            requireValidPdfA(typesetPdf, target, workFiles, logoNote)
            requireMandatoryDetails(typesetPdf, acceptedInvoice, target, workFiles)
            copyToTarget(typesetPdf.pdf, target)
            report(target, typesetPdf, acceptedInvoice, workFiles)
            // Zuletzt und nur für ein gültiges PDF am Ziel. Ein Fehlschlag ist ein Hinweis, der Exitcode bleibt 0.
            openIfAsked(target)
        }
    }

    private fun validator(): PdfAValidator =
        if (externalPdfACheck) ExternalPdfAValidator(VeraPdf(ExternalTool)) else BuiltInPdfAValidator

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
        acceptedInvoice: AcceptedInvoice,
        target: Path,
        workFiles: WorkFiles,
    ) {
        val design = acceptedInvoice.calculated.config.design
        if (design.isBuiltIn) return
        val gaps = MandatoryDetails.gapsIn(Sheet.read(typesetPdf.pdf), acceptedInvoice.calculated, design.manifest.check)
        if (gaps.isEmpty()) return
        throw ToolchainException(
            "Das Design $design setzt nicht jede Pflichtangabe dieser Rechnung, das PDF wurde nicht nach $target " +
                "geschrieben:\n" + gaps.joinToString("\n") { "  $it" } + "\n${workFiles.pdfNote(typesetPdf.pdf)}",
        )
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
        typesetPdf: TypesetPdf,
        acceptedInvoice: AcceptedInvoice,
        workFiles: WorkFiles,
    ) {
        echo("$target")
        echo(typesetPdf.validation.describe())
        // Hinweise nach dem Ergebnis, damit sie nicht wie ein Fehler wirken.
        acceptedInvoice.hints.forEach { echo("Hinweis: ${it.describe()}") }
        typesetPdf.overflowHint?.let { echo("Hinweis: $it\n\n${workFiles.texNote()}") }
        typesetPdf.rerunHint?.let { echo("Hinweis: $it") }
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
