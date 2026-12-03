package de.fluchitconsulting.rechnungsgenerator.core.rules

import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.testInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.testSellerConfig
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path

/** #625 */
class DesignRulesTest : FunSpec({

    val onlyEuro = Design.Own("nur-euro", Path.of("nur-euro"), Design.PRAG.manifest.copy(currencies = listOf(Currency.EUR)))

    fun findings(
        design: Design,
        currency: Currency,
    ) = CalculatedInvoice(testInvoice(currency = currency), testSellerConfig()).verdict(design).findings

    context("WAEHRUNG_NICHT_IM_DESIGN") {
        test("ein eingebautes Design setzt jede Währung") {
            Design.BUILT_IN.forEach { design ->
                Currency.entries.forEach { currency ->
                    withClue("$design $currency") {
                        findings(design, currency).rules() shouldNotContain Rule.WAEHRUNG_NICHT_IM_DESIGN
                    }
                }
            }
        }

        test("eine Währung, die die design.yaml nicht nennt, bricht ab und nennt, was das Design setzt") {
            val findings = findings(onlyEuro, Currency.USD)

            findings.filter { it.severity == Severity.ABORT }.rules() shouldContain Rule.WAEHRUNG_NICHT_IM_DESIGN
            findings.messageOf(Rule.WAEHRUNG_NICHT_IM_DESIGN) shouldContain "nur EUR"
        }

        test("eine Währung, die sie nennt, besteht") {
            findings(onlyEuro, Currency.EUR).rules() shouldNotContain Rule.WAEHRUNG_NICHT_IM_DESIGN
        }
    }
})
