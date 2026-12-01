package de.fluchitconsulting.rechnungsgenerator.pdf

import de.fluchitconsulting.rechnungsgenerator.core.accepted.accepted
import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.pdf.typesetting.FakeTypesetter
import de.fluchitconsulting.rechnungsgenerator.toolchain.validation.PdfAProfile
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.io.path.createTempDirectory

/** ADR-0029, Nachtrag vom 01.12.2026: der Eingang der Strecke, ohne LuaLaTeX. */
class InvoicePdfTest : FunSpec({

    val accepted =
        CalculatedInvoice(
            YamlLoader.loadInvoice(Path.of("src/test/resources/rechnung.yaml")),
            YamlLoader.loadSellerConfig(Path.of("src/test/resources/stammdaten.yaml")),
        ).accepted()

    test("ohne E-Rechnung ein PDF/A-1b ohne XML, mit ihr ein PDF/A-3u mit XML") {
        val typesetter = FakeTypesetter()

        InvoicePdf
            .of(
                accepted,
                eInvoice = false,
            ).also { it.profile shouldBe PdfAProfile.PDFA_1B }
            .typeset(typesetter, createTempDirectory())
        typesetter.sources!!.einvoice.shouldBeNull()

        InvoicePdf.of(accepted, eInvoice = true).also { it.profile shouldBe PdfAProfile.PDFA_3U }.typeset(typesetter, createTempDirectory())
        typesetter.sources!!.einvoice.shouldNotBeNull()
    }

    test("gesetzt unter dem Dateinamen der Rechnung; das Netz fragt das gesetzte PDF") {
        val typesetter = FakeTypesetter()
        val invoicePdf = InvoicePdf.of(accepted, eInvoice = false)

        val typesetPdf = invoicePdf.typeset(typesetter, createTempDirectory())

        typesetter.jobName shouldBe accepted.fileBaseName
        invoicePdf.gapsIn(typesetPdf).shouldBeEmpty()
    }
})
