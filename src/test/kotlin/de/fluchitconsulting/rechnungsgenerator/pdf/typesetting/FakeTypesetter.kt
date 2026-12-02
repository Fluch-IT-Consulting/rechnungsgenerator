package de.fluchitconsulting.rechnungsgenerator.pdf.typesetting

import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAViolation
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.ValidationResult
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.copyTo

/** Merkt sich seinen Aufruf: Das Arbeitsverzeichnis legt das Kommando selbst an und nennt es niemandem. */
class FakeTypesetter(
    private val valid: Boolean = true,
    // Je Blatt, denn design pruefen setzt viele, und ein Fehler kann an einer Sprache hängen (#697).
    private val typesettingFailure: (PdfSources) -> TypesettingException? = { null },
    // Ein Werkzeug scheitert, aber nicht am Satz: Prüfer, XML, Einbetten (#491).
    private val failure: String? = null,
    // Bricht den Vertrag der Naht absichtlich (#300).
    private val ioFailure: String? = null,
    private val overflowHint: String? = null,
    private val rerunHint: String? = null,
    // Ein echtes PDF, weil erzeuge bei einem eigenen Design den Text zurückliest (#624): rechnung.yaml mit helsinki.
    private val pdfFile: Path = Path.of("src/test/resources/rechnung-a1b.pdf"),
) : Typesetter {
    var workingDir: Path? = null
    var jobName: String? = null

    // Als Ganzes, damit keine Quelle fehlt (#202).
    var sources: PdfSources? = null

    override fun checkAvailable() = Unit

    override fun typeset(
        workingDir: Path,
        jobName: String,
        sources: PdfSources,
    ): TypesetPdf {
        this.workingDir = workingDir
        this.jobName = jobName
        this.sources = sources
        typesettingFailure(sources)?.let { throw it }
        if (failure != null) throw ToolchainException(failure)
        if (ioFailure != null) throw IOException(ioFailure)
        // Der Name, den LuaLatexTypesetter dem eingebetteten PDF gibt (#390).
        val name = if (sources.einvoice == null) "$jobName.pdf" else "$jobName-zugferd.pdf"
        val pdf = workingDir.resolve(name).also { pdfFile.copyTo(it) }
        val violations =
            if (valid) {
                emptyList()
            } else {
                listOf(PdfAViolation("ISO 19005-1:2005", "6.1.2", "1", "Datei ist keine PDF/A", "so nicht"))
            }
        return TypesetPdf(pdf, ValidationResult(sources.pdfaProfile, valid, violations), overflowHint, rerunHint)
    }
}
