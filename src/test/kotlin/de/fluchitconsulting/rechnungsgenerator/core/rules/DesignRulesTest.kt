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
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** #625 */
class DesignRulesTest : FunSpec({

    val onlyEuro =
        createTempDirectory("nur-euro").let { folder ->
            val manifest = Path.of("src/main/resources/designs/prag/design.yaml").readText()
            folder.resolve(Design.MANIFEST).writeText(manifest.replace(Regex("waehrungen: \\[.*]"), "waehrungen: [EUR]"))
            Design.own("nur-euro", folder)
        }

    fun calculated(
        design: Design,
        currency: Currency,
    ) = CalculatedInvoice(testInvoice(currency = currency), testSellerConfig().copy(design = design))

    context("WAEHRUNG_NICHT_IM_DESIGN") {
        test("ein eingebautes Design setzt jede Währung") {
            Design.BUILT_IN.forEach { design ->
                Currency.entries.forEach { currency ->
                    withClue("$design $currency") {
                        calculated(design, currency).rules() shouldNotContain Rule.WAEHRUNG_NICHT_IM_DESIGN
                    }
                }
            }
        }

        test("eine Währung, die die design.yaml nicht nennt, bricht ab und nennt, was das Design setzt") {
            val invoice = calculated(onlyEuro, Currency.USD)

            invoice.aborts().rules() shouldContain Rule.WAEHRUNG_NICHT_IM_DESIGN
            invoice.messageOf(Rule.WAEHRUNG_NICHT_IM_DESIGN) shouldContain "nur EUR"
        }

        test("eine Währung, die sie nennt, besteht") {
            calculated(onlyEuro, Currency.EUR).rules() shouldNotContain Rule.WAEHRUNG_NICHT_IM_DESIGN
        }
    }
})
