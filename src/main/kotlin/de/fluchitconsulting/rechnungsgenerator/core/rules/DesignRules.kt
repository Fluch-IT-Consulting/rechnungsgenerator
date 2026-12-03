package de.fluchitconsulting.rechnungsgenerator.core.rules

import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.currencySymbolOf

/**
 * Was das gewählte Design setzen kann, sagt seine `design.yaml` (#625). Ein Design ohne die Währung der Rechnung
 * setzte ihr Zeichen still nicht (#409).
 */
internal object DesignRules {
    fun check(
        calculated: CalculatedInvoice,
        design: Design,
    ): List<Finding> {
        val currency = calculated.invoice.currency
        val currencies = design.manifest.currencies
        return listOfNotNull(
            Finding(
                Rule.WAEHRUNG_NICHT_IM_DESIGN,
                Subject.WholeInvoice,
                "Das Design $design setzt keine Rechnung in $currency, seine design.yaml nennt unter waehrungen " +
                    "nur ${currencies.joinToString()}. Bitte dort $currency samt \\${currencySymbolOf(currency)} in jeder " +
                    "Sprachdatei ergänzen oder ein anderes Design wählen.",
            ).takeUnless { currency in currencies },
        )
    }
}
