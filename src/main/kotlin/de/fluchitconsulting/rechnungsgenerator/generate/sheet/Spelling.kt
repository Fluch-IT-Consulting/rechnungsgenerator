package de.fluchitconsulting.rechnungsgenerator.generate.sheet

import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import de.fluchitconsulting.rechnungsgenerator.core.values.Money
import de.fluchitconsulting.rechnungsgenerator.core.values.Percent
import de.fluchitconsulting.rechnungsgenerator.core.values.Price
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Jede Schreibweise, die ein Design wählen darf, unabhängig von `DateFormat`.
 *
 * Das Minuszeichen ist U+2212, nicht der Bindestrich des JDK (#320). Beträge
 * ohne Währungszeichen, außer negativ im Englischen: `−€200.00` (#409); ganz
 * mit Zeichen in [withSymbol].
 */
internal class Spelling(
    private val language: Language,
    currency: Currency,
) {
    // Samt Abstand, wie es vor der Zahl steht: Sonst ginge `PLN1,000.00` durch (#479).
    private val symbol =
        when (currency) {
            Currency.EUR -> {
                "€"
            }
            Currency.USD -> {
                "$"
            }
            Currency.GBP -> {
                "£"
            }
            Currency.PLN, Currency.CZK, Currency.RON, Currency.SEK, Currency.NOK, Currency.CHF -> {
                when (language) {
                    Language.GERMAN -> currency.name
                    Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> "${currency.name} "
                }
            }
        }

    private val symbols =
        when (language) {
            Language.GERMAN -> DecimalFormatSymbols(Locale.GERMANY)
            Language.BRITISH_ENGLISH -> DecimalFormatSymbols(Locale.UK)
            Language.AMERICAN_ENGLISH -> DecimalFormatSymbols(Locale.US)
        }.apply { minusSign = '\u2212' }

    val short: DateTimeFormatter =
        when (language) {
            Language.GERMAN -> DateTimeFormatter.ofPattern("dd.MM.yyyy", language.locale)
            Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> DateTimeFormatter.ofPattern("yyyy-MM-dd", language.locale)
        }
    val long: DateTimeFormatter =
        when (language) {
            Language.GERMAN -> DateTimeFormatter.ofPattern("d. MMMM yyyy", language.locale)
            Language.BRITISH_ENGLISH -> DateTimeFormatter.ofPattern("d MMMM yyyy", language.locale)
            Language.AMERICAN_ENGLISH -> DateTimeFormatter.ofPattern("MMMM d, yyyy", language.locale)
        }
    private val month = DateTimeFormatter.ofPattern("MMMM", language.locale)
    private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", language.locale)

    private fun number(
        value: BigDecimal,
        minFraction: Int,
    ): String =
        DecimalFormat("#,##0", symbols)
            .apply {
                minimumFractionDigits = minFraction
                maximumFractionDigits = maxOf(value.stripTrailingZeros().scale(), minFraction)
            }.format(value)

    fun amount(money: Money): String =
        when (language) {
            Language.GERMAN -> {
                number(money.value, minFraction = 2)
            }
            Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> {
                if (money.isNegative()) withSymbol(money) else number(money.value, minFraction = 2)
            }
        }

    fun withSymbol(money: Money): String {
        val digits = number(money.value.abs(), minFraction = 2)
        val minus = if (money.isNegative()) "\u2212" else ""
        return when (language) {
            Language.GERMAN -> "$minus$digits $symbol"
            Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> "$minus$symbol$digits"
        }
    }

    fun price(price: Price): String = number(price.value, minFraction = 2)

    fun quantity(value: BigDecimal): String = number(value, minFraction = 0)

    fun rate(percent: Percent): Array<String> {
        val formatted = number(percent.valueAsPercentage, minFraction = 0)
        return arrayOf("$formatted %", "$formatted%")
    }

    fun date(value: LocalDate): Array<String> = arrayOf(short.format(value), long.format(value))

    fun month(value: YearMonth): String = monthYear.format(value)

    /** Das Zahlungsziel als Frist ab Rechnungsdatum statt als Datum (#211). */
    fun term(days: Int): Array<String> =
        when (language) {
            Language.GERMAN -> {
                when (days) {
                    0 -> arrayOf("sofort fällig")
                    1 -> arrayOf("1 Tag nach Rechnungsdatum")
                    else -> arrayOf("$days Tage nach Rechnungsdatum")
                }
            }
            Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> {
                when (days) {
                    0 -> arrayOf("due immediately")
                    1 -> arrayOf("1 day after the invoice date")
                    else -> arrayOf("$days days after the invoice date")
                }
            }
        }

    /** Ganze Kalendermonate auch als Monate (§31 Abs. 4 UStDV, UStAE 14.8 Abs. 1 und 4), ein Tag als Datum (#525). */
    fun zeitraum(
        start: LocalDate,
        end: LocalDate,
    ): Array<String> {
        if (start == end) return arrayOf(short.format(start))
        val until =
            when (language) {
                Language.GERMAN -> "bis"
                Language.BRITISH_ENGLISH, Language.AMERICAN_ENGLISH -> "to"
            }
        val days = listOf("–", "-", until).map { "${short.format(start)} $it ${short.format(end)}" }
        val wholeMonths = start.dayOfMonth == 1 && end == end.withDayOfMonth(end.lengthOfMonth())
        if (!wholeMonths) return days.toTypedArray()
        val months =
            if (YearMonth.from(start) == YearMonth.from(end)) {
                listOf(monthYear.format(start))
            } else {
                listOf(
                    "${month.format(start)} $until ${monthYear.format(end)}",
                    "${monthYear.format(start)} $until ${monthYear.format(end)}",
                )
            }
        return (days + months).toTypedArray()
    }
}
