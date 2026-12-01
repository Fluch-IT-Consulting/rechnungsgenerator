package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.PdfSources

/** Keine `data class`: Ihr `equals` verglich die `ByteArray`s nach Identität. */
class RenderedInvoice(
    val sources: PdfSources,
    val includesLogo: Boolean,
)
