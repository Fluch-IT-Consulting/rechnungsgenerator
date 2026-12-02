package de.fluchitconsulting.rechnungsgenerator.pdf.sheet

import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Discount
import de.fluchitconsulting.rechnungsgenerator.core.model.Invoice
import de.fluchitconsulting.rechnungsgenerator.core.model.InvoiceVariable
import de.fluchitconsulting.rechnungsgenerator.core.model.MandatoryDetailsHints
import de.fluchitconsulting.rechnungsgenerator.core.model.SellerConfig
import de.fluchitconsulting.rechnungsgenerator.core.text.TextTemplate
import de.fluchitconsulting.rechnungsgenerator.core.text.TextValue
import de.fluchitconsulting.rechnungsgenerator.core.text.VariableResolver
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import java.time.format.DateTimeFormatter

/**
 * Das Pflichtangaben-Netz (#623): prüft am zurückgelesenen Blatt, ob dasteht, was nach §14 Abs. 4 und 5 UStG und
 * §35a GmbHG dastehen muss. Es kennt keine Schreibweise eines Designs: Erwartet wird aus der gerechneten Rechnung,
 * formatiert in [Spelling] und nicht mit `DateFormat`, und jede Schreibweise gilt, die ein Design wählen darf. Was es
 * über das Design wissen muss und am PDF nicht ablesen kann, steht unter `pruefung` in dessen `design.yaml`.
 */
object MandatoryDetails {
    /** Leer, wenn alles dasteht. */
    fun gapsIn(
        sheet: Sheet,
        calculated: CalculatedInvoice,
        hints: MandatoryDetailsHints,
    ): List<Gap> {
        val facts = Facts(calculated, hints)
        return Gaps(sheet, sheet.without(facts.freeText)).apply { verify(facts) }.found
    }
}

/**
 * Sammelt, statt beim ersten Fund abzubrechen: Wer ein Design schreibt, soll jede Lücke auf einmal sehen. Was nicht
 * dastehen darf, sucht es in [withoutFreeText]: Im Freitext der Rechnung setzt nicht das Design das Wort (#665).
 */
private class Gaps(
    val sheet: Sheet,
    val withoutFreeText: Sheet,
) {
    val found = mutableListOf<Gap>()

    fun expect(
        condition: Boolean,
        gap: () -> Gap,
    ) {
        if (!condition) found += gap()
    }

    fun shows(
        detail: String,
        vararg spellings: String,
    ) = expect(sheet.contains(*spellings)) { Gap(detail, Gap.Kind.Missing, spellings.quoted()) }

    fun lacks(
        detail: String,
        vararg spellings: String,
    ) = expect(!withoutFreeText.contains(*spellings)) { Gap(detail, Gap.Kind.Unexpected, spellings.quoted()) }

    fun showsOnPage(
        page: Int,
        detail: String,
        vararg spellings: String,
    ) = expect(page in sheet.pagesWith(*spellings)) { Gap(detail, Gap.Kind.MissingOnPage(page), spellings.quoted()) }

    fun lacksOnPage(
        page: Int,
        detail: String,
        vararg spellings: String,
    ) = expect(page !in withoutFreeText.pagesWith(*spellings)) { Gap(detail, Gap.Kind.UnexpectedOnPage(page), spellings.quoted()) }

    /** Die Seite, auf der eine der [spellings] vollständig steht, sonst eine Lücke und null. */
    fun wholeOnSomePage(
        detail: String,
        vararg spellings: String,
    ): Int? {
        val page = spellings.firstNotNullOfOrNull { sheet.pageWith(it) }
        expect(page != null) { Gap(detail, Gap.Kind.Incomplete, spellings.quoted()) }
        return page
    }

    private fun Array<out String>.quoted(): String = joinToString(" oder ") { "„$it“" }
}

private fun Gaps.verify(facts: Facts) {
    verifyParties(facts)
    verifyDateAndNumber(facts)
    verifyItems(facts)
    verifyDiscounts(facts)
    verifyZeitraum(facts)
    verifyVatGroups(facts)
    verifyConversion(facts)
    verifyPrepayments(facts)
    verifyRegister(facts)
    verifyMandatoryNote(facts)
    verifyPaymentTerm(facts)
    verifySkonto(facts)
    verifySettled(facts)
    if (sheet.pages == 1) verifySinglePage(facts) else verifyFollowingPages(facts)
}

/** Was mehrere Abschnitte von [verify] lesen, einmal berechnet: Die Folgeseiten prüfen dieselben Werte wie die erste. */
private class Facts(
    val calculated: CalculatedInvoice,
    val hints: MandatoryDetailsHints,
) {
    val invoice = calculated.invoice
    val config = calculated.config
    val words = hints.words.getValue(invoice.language)
    val spelling = Spelling(invoice.language, invoice.currency)
    val dueDate = calculated.dueDate
    val bankHeading = words.bankHeading

    // Die Werte nicht über den InvoiceVariableResolver holen: Ein falsches
    // Datum von ihm sähe das Netz sonst als richtig an.
    val mandatoryNote =
        invoice.type.mandatoryNote(invoice.language)?.let { template ->
            val values =
                VariableResolver<InvoiceVariable> { variable ->
                    val original = checkNotNull(invoice.cancelled) { "<<$variable>> ohne Ursprungsrechnung" }
                    when (variable) {
                        InvoiceVariable.URSPRUNGSNUMMER -> TextValue.Text(original.invoiceNumber)
                        InvoiceVariable.URSPRUNGSDATUM -> TextValue.Date(original.issueDate)
                    }
                }
            listOf(template.plainText(values, spelling.short), template.plainText(values, spelling.long))
        }

    // Die Frist rechnet das Netz selbst, wie die Werte des Pflichtsatzes.
    val skonto = invoice.skonto.map { stufe -> spelling.rate(stufe.rate) to spelling.date(invoice.issueDate.plusDays(stufe.days.toLong())) }

    // An den Beträgen und nicht an `dueDate`: Ein Zahlungsziel, obwohl nichts
    // offen ist, sähe der Zweig in verifyPaymentTerm als Forderung an.
    val settled = calculated.prepayments.isNotEmpty() && calculated.remainingAmount.isZero()
    val settledNote = settledNote(invoice.language)

    val freeText = freeTextOf(invoice) + freeTextOf(config, invoice.language)
}

// §14 Abs. 4 Nr. 1 und 2 UStG
private fun Gaps.verifyParties(facts: Facts) {
    with(facts) {
        // Nr. 1. Ohne Geschäftsführung ist der vollständige Name die Person,
        // nicht die Firmierung.
        shows("Rechnungssteller", config.companyName)
        if (config.managingDirector == null) shows("Name des Inhabers", config.ownerName)
        shows("Anschrift Rechnungssteller", config.address.street)
        shows("Ort Rechnungssteller", "${config.address.postalCode} ${config.address.city}")
        shows("Kunde", invoice.customer.name)
        shows("Anschrift Kunde", invoice.customer.address.street)
        // Getrennt: Die Reihenfolge hängt am Land des Kunden (#521).
        shows("Ort Kunde", invoice.customer.address.city)
        invoice.customer.address.postalCode
            ?.let { shows("Postleitzahl Kunde", it) }
        // BT-48, Pflicht bei AE und K (§14a Abs. 1 UStG).
        invoice.customer.vatId?.let { shows("USt-IdNr. des Kunden", it.value, it.formatted()) }

        // Nr. 2: eine von beiden genügt.
        shows(
            "Steuernummer oder USt-IdNr.",
            *listOfNotNull(config.vatId.value, config.vatId.formatted(), config.taxNumber?.value).toTypedArray(),
        )
    }
}

// §14 Abs. 4 Nr. 3 und 4 UStG
private fun Gaps.verifyDateAndNumber(facts: Facts) {
    with(facts) {
        shows("Rechnungsdatum", *spelling.date(invoice.issueDate))
        shows("Rechnungsnummer", invoice.number)
    }
}

// §14 Abs. 4 Nr. 5 UStG
private fun Gaps.verifyItems(facts: Facts) {
    with(facts) {
        invoice.items.forEachIndexed { i, item ->
            shows("Bezeichnung der Position ${i + 1}", item.name)
            shows("Menge der Position ${i + 1}", spelling.quantity(item.quantity))
        }
        // Keine Pflichtangaben (#14), aber nur der Einzelpreis trägt mehr als zwei
        // Nachkommastellen (ADR-0043).
        calculated.lines.forEachIndexed { i, line ->
            shows("Einzelpreis der Position ${i + 1}", spelling.price(line.item.unitPrice))
            shows("Betrag der Position ${i + 1}", spelling.amount(line.net))
        }
    }
}

// Keine Pflichtangabe, weil schon im Entgelt berücksichtigt (Nr. 7); die
// Spalte steht trotzdem genau dann, wenn eine Position einen Rabatt hat (#213).
private fun Gaps.verifyDiscounts(facts: Facts) {
    with(facts) {
        calculated.lines.forEachIndexed { i, line ->
            when (val discount = line.item.discount) {
                null -> {}
                is Discount.Rate -> {
                    shows("Rabatt der Position ${i + 1}", *spelling.rate(discount.rate))
                }
                is Discount.Amount -> {
                    shows("Rabatt der Position ${i + 1}", spelling.amount(discount.amount))
                }
            }
        }
        if (invoice.items.any { it.discount != null }) {
            shows("Kopf der Rabattspalte", words.discountHeading)
        } else {
            lacks("Kopf der Rabattspalte", words.discountHeading)
        }
    }
}

// §14 Abs. 4 Nr. 6 UStG
private fun Gaps.verifyZeitraum(facts: Facts) {
    with(facts) {
        shows("Leistungszeitraum", *spelling.zeitraum(invoice.servicePeriod.start, invoice.servicePeriod.end))
        invoice.receivedOn?.let { shows("Tag der Vereinnahmung", *spelling.date(it)) }
    }
}

// §14 Abs. 4 Nr. 7 und 8 UStG, bei Befreiung der Hinweis statt Satz und Steuer
// (#218). Befreit heißt: mit Grund, nicht Steuer null – Z zeigt Satz und Steuer.
private fun Gaps.verifyVatGroups(facts: Facts) {
    with(facts) {
        calculated.vatGroups.forEach { group ->
            val name = "Steuergruppe ${group.category} ${group.rate}"
            shows("$name: Entgelt", spelling.amount(group.base))
            val reason = group.exemptionReason
            if (reason == null) {
                shows("$name: Satz", *spelling.rate(group.rate))
                shows("$name: Steuerbetrag", spelling.amount(group.amount))
            } else {
                shows("$name: Hinweis auf die Steuerbefreiung", reason)
            }
        }
    }
}

// Art. 230 MwStSystRL (#418); Zeichen und Stellung prüft der Sonderfall.
private fun Gaps.verifyConversion(facts: Facts) {
    with(facts) {
        calculated.vatTotalInEuro?.let { euro ->
            val conversion = checkNotNull(invoice.conversion)
            shows("Umsatzsteuer in Euro", spelling.amount(euro))
            shows("Umrechnungskurs", spelling.quantity(conversion.rate.value))
            shows("Monat des Kurses", spelling.month(conversion.month))
        }
    }
}

// §14 Abs. 5 Satz 2 UStG
private fun Gaps.verifyPrepayments(facts: Facts) {
    with(facts) {
        calculated.prepayments.forEach { abschlag ->
            val number = abschlag.prepayment.invoiceNumber
            shows("Abschlag $number", number)
            shows("Abschlag $number: Entgelt", spelling.amount(abschlag.net))
            shows("Abschlag $number: Steuer", spelling.amount(abschlag.vat))
        }
    }
}

// §35a GmbHG, soweit die Stammdaten die Angaben führen.
private fun Gaps.verifyRegister(facts: Facts) {
    with(facts) {
        config.registerCourt?.let { shows("Registergericht", it) }
        config.registerNumber?.let { shows("Handelsregisternummer", it) }
        config.managingDirector?.let { shows("Geschäftsführer", it) }
    }
}

private fun Gaps.verifyMandatoryNote(facts: Facts) {
    with(facts) {
        mandatoryNote?.let { shows("Pflichtsatz", *it.toTypedArray()) }
    }
}

private fun Gaps.verifyPaymentTerm(facts: Facts) {
    with(facts) {
        if (dueDate != null) {
            shows("Zahlungsziel", *spelling.date(dueDate), *spelling.term(calculated.paymentTermDays))
            bankHeading?.let { shows("Überschrift der Bankverbindung", it) }
            shows("IBAN", config.bank.iban.formatted())
            shows("BIC", config.bank.bic.value)
        } else {
            lacks("Beschriftung des Zahlungsziels", words.dueDateLabel)
            bankHeading?.let { lacks("Überschrift der Bankverbindung", it) }
        }
    }
}

// §14 Abs. 4 Satz 1 Nr. 7 UStG
private fun Gaps.verifySkonto(facts: Facts) {
    with(facts) {
        skonto.forEach { (rate, term) ->
            shows("Skontosatz", *rate)
            shows("Skontofrist", *term)
        }
    }
}

private fun Gaps.verifySettled(facts: Facts) {
    with(facts) {
        if (settled) {
            shows("Satz zum ausgeglichenen Restbetrag", settledNote)
            lacks("Beschriftung des Zahlungsziels", words.dueDateLabel)
            bankHeading?.let { lacks("Überschrift der Bankverbindung", it) }
        } else {
            lacks("Satz zum ausgeglichenen Restbetrag", settledNote)
        }
    }
}

private fun Gaps.verifySinglePage(facts: Facts) {
    with(facts) {
        lacks("Seitenzahl", words.pageNumber.of(1, 1))
        lacks("Fortsetzungshinweis", words.continuationNote)
    }
}

// Die Folgeseiten (ADR-0039).
private fun Gaps.verifyFollowingPages(facts: Facts) {
    for (page in 1..sheet.pages) verifyPage(page, facts)
    verifyColumnHeadings(facts)
    verifyClosingLine(facts)
    verifyExemptionReasonsOnPages(facts)
    verifyPaymentOnPages(facts)
}

// Vom Register nur die Nummer: Das Gericht heißt wie ein Ort und stünde meist
// schon mit der Anschrift da.
private fun Gaps.verifyPage(
    page: Int,
    facts: Facts,
) {
    with(facts) {
        if (page < sheet.pages) {
            showsOnPage(page, "Fortsetzungshinweis", words.continuationNote)
        } else {
            lacksOnPage(page, "Fortsetzungshinweis", words.continuationNote)
        }
        showsOnPage(page, "Rechnungssteller im Fuß", config.companyName)
        showsOnPage(page, "USt-IdNr. im Fuß", config.vatId.value, config.vatId.formatted())
        showsOnPage(page, "Anschrift im Fuß", config.address.street)
        showsOnPage(page, "Ort im Fuß", "${config.address.postalCode} ${config.address.city}")
        config.registerNumber?.let { showsOnPage(page, "Handelsregisternummer im Fuß", it) }
        showsOnPage(page, "IBAN im Fuß", config.bank.iban.formatted())
        showsOnPage(page, "BIC im Fuß", config.bank.bic.value)
        if (page == 1) return
        showsOnPage(page, "Seitenzahl", words.pageNumber.of(page, sheet.pages))
        showsOnPage(page, "Rechnungsnummer", invoice.number)
        showsOnPage(page, "Rechnungsdatum", *spelling.date(invoice.issueDate))
    }
}

// #318
private fun Gaps.verifyColumnHeadings(facts: Facts) {
    with(facts) {
        invoice.items
            .mapNotNull { sheet.pageWith(it.name) }
            .distinct()
            .forEach { showsOnPage(it, "Spaltenkopf", words.columnHeading) }
        sheet.pageWith(invoice.items.last().name)?.let {
            showsOnPage(it, "Gesamtbetrag bei der letzten Position", spelling.amount(calculated.grossTotal))
        }
    }
}

private fun Gaps.verifyClosingLine(facts: Facts) {
    with(facts) {
        val closingLine = invoice.note ?: config.closingLine(invoice.language)
        val page = wholeOnSomePage("Schlusssatz", closingLine) ?: return
        words.greeting?.let { greeting ->
            showsOnPage(page, "Grußformel beim Schlusssatz", greeting)
            showsOnPage(page, "Name beim Schlusssatz", config.ownerName)
        }
        // Ohne Skonto ist die Zahlungsfrist der Satz direkt vor dem Schlusssatz.
        val paymentTermLast = dueDate != null && invoice.skonto.isEmpty()
        if (hints.paymentTermBeforeClosingLine && paymentTermLast) {
            showsOnPage(page, "Zahlungsfrist beim Schlusssatz", words.dueDateLabel)
        }
    }
}

private fun Gaps.verifyExemptionReasonsOnPages(facts: Facts) {
    with(facts) {
        calculated.vatGroups.forEach { group ->
            val reason = group.exemptionReason ?: return@forEach
            wholeOnSomePage("Befreiungsgrund", reason)?.let { showsOnPage(it, "Entgelt beim Befreiungsgrund", spelling.amount(group.base)) }
        }
    }
}

private fun Gaps.verifyPaymentOnPages(facts: Facts) {
    with(facts) {
        mandatoryNote?.let { wholeOnSomePage("Pflichtsatz", *it.toTypedArray()) }
        if (settled) wholeOnSomePage("Satz zum ausgeglichenen Restbetrag", settledNote)
        if (skonto.isNotEmpty()) {
            val common =
                skonto
                    .flatMap { (rate, term) -> listOf(sheet.pagesWith(*rate), sheet.pagesWith(*term)) }
                    .reduce { a, b -> a intersect b }
            expect(common.isNotEmpty()) {
                Gap("Skonto", Gap.Kind.Scattered, skonto.joinToString(", ") { (rate, term) -> "„${rate.first()}“ bis „${term.first()}“" })
            }
        }
        if (dueDate != null) {
            wholeOnSomePage("Beschriftung des Zahlungsziels", words.dueDateLabel)?.let { dueDatePage ->
                showsOnPage(
                    dueDatePage,
                    "Zahlungsziel bei seiner Beschriftung",
                    *spelling.date(dueDate),
                    *spelling.term(calculated.paymentTermDays),
                )
            }
        }
    }
}

// Was der Rechnungssteller selbst schreibt (#665). Fehlt hier ein Feld, lehnt das
// Netz eine Rechnung ab, in deren Feld ein Wort des Designs steht.
private fun freeTextOf(invoice: Invoice): List<String> {
    val customer = invoice.customer
    val items = invoice.items.flatMap { listOfNotNull(it.name, it.description, it.note, it.taxExemptionReason) }
    return items + invoice.prepayments.map { it.invoiceNumber } +
        listOfNotNull(
            invoice.number,
            invoice.salesOrderReference,
            invoice.introduction,
            invoice.note,
            invoice.cancelled?.invoiceNumber,
            customer.name,
            customer.contactPoint,
            customer.address.street,
            customer.address.postalCode,
            customer.address.city,
            customer.buyerIdentifier,
            customer.buyerReference,
        )
}

private fun freeTextOf(
    config: SellerConfig,
    language: Language,
): List<String> =
    listOfNotNull(
        config.companyName,
        config.ownerName,
        config.address.street,
        config.address.postalCode,
        config.address.city,
        config.email,
        config.phone,
        config.website,
        config.bank.accountHolder,
        config.bank.bankName,
        config.registerCourt,
        config.registerNumber,
        config.managingDirector,
        config.closingLine(language),
    )

// Abgeschrieben, nicht aus `DeductionBlocks` gelesen: Wird das Netz hier rot,
// ist das eine Frage wie bei den Vergleichsdateien.
private fun settledNote(language: Language): String =
    when (language) {
        Language.GERMAN -> {
            "Der Rechnungsbetrag ist durch die vereinnahmten Abschläge ausgeglichen; es verbleibt kein Restbetrag."
        }
        Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> {
            "The invoice amount is settled by the advance payments received; no balance remains."
        }
    }

private fun <V> TextTemplate<V>.plainText(
    resolver: VariableResolver<V>,
    dateFormat: DateTimeFormatter,
): String =
    map(
        text = { it },
        variable = { variable ->
            when (val value = resolver.resolve(variable)) {
                is TextValue.Text -> value.text
                is TextValue.Date -> dateFormat.format(value.date)
            }
        },
    ).joinToString("")
