package de.fluchitconsulting.rechnungsgenerator.pdf

import de.fluchitconsulting.rechnungsgenerator.core.accepted.AcceptedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.pdf.einvoice.CiiWriter
import de.fluchitconsulting.rechnungsgenerator.pdf.render.InvoiceRenderer
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Gap
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.MandatoryDetails
import de.fluchitconsulting.rechnungsgenerator.pdf.sheet.Sheet
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.PdfSources
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.TypesetPdf
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.Typesetter
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAProfile
import java.nio.file.Path

/**
 * Die Strecke von der angenommenen Rechnung zum gesetzten PDF, für jedes Kommando gleich (ADR-0049). Was aus
 * PDF/A-Urteil und Lücken folgt, entscheidet das Kommando.
 */
class InvoicePdf private constructor(
    private val accepted: AcceptedInvoice,
    private val sources: PdfSources,
    val includesLogo: Boolean,
) {
    val profile: PdfAProfile get() = sources.pdfaProfile

    val design: Design get() = accepted.calculated.config.design

    fun typeset(
        typesetter: Typesetter,
        workingDir: Path,
    ): TypesetPdf = typesetter.typeset(workingDir = workingDir, jobName = accepted.fileBaseName, sources = sources)

    /** Was das Pflichtangaben-Netz im gesetzten PDF vermisst. */
    fun gapsIn(pdf: TypesetPdf): List<Gap> =
        MandatoryDetails.gapsIn(Sheet.read(pdf.pdf), accepted.calculated, design.manifest.mandatoryDetailsHints)

    companion object {
        /** Mit [eInvoice] bettet der Satz das XML ein; kann der CiiWriter eine Angabe nicht schreiben, bricht er hier ab. */
        fun of(
            accepted: AcceptedInvoice,
            eInvoice: Boolean,
        ): InvoicePdf {
            val rendered = InvoiceRenderer.render(accepted)
            val sources = if (eInvoice) rendered.sources.withEInvoice(CiiWriter.write(accepted).toByteArray()) else rendered.sources
            return InvoicePdf(accepted, sources, rendered.includesLogo)
        }
    }
}
