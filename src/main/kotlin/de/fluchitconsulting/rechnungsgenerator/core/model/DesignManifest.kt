package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import de.fluchitconsulting.rechnungsgenerator.core.serialization.stringSerializer
import de.fluchitconsulting.rechnungsgenerator.core.text.TextTemplate
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `design.yaml`: was ein Design über sich sagt, das die Vorlage nicht verrät (#621). */
@Serializable
data class DesignManifest(
    // Die Version des Vertrags, für die das Design geschrieben ist (#622).
    @SerialName("vertrag") val contract: Int,
    @SerialName("sprachen") val languages: List<Language>,
    // Eine Rechnung in einer anderen Währung lehnt WAEHRUNG_NICHT_IM_DESIGN ab (#625).
    @SerialName("waehrungen") val currencies: List<Currency>,
    @SerialName("pruefung") val mandatoryDetailsHints: MandatoryDetailsHints,
)

/** Das Makro, mit dem jede Sprachdatei das Zeichen einer Währung unter `waehrungen` setzt, ohne Backslash (ADR-0038). */
fun currencySymbolOf(currency: Currency): String = "zeichen${currency.name}"

/** Was das Pflichtangaben-Netz über ein Design wissen muss und am PDF nicht ablesen kann. */
@Serializable
data class MandatoryDetailsHints(
    // Der Satz zum Zahlungsziel steht direkt vor dem Schlusssatz, wie in prag; helsinki setzt das Datum in den Kopf.
    @SerialName("zahlungszielsatz-vor-schlusssatz") val paymentTermBeforeClosingLine: Boolean = false,
    @SerialName("woerter") val words: Map<Language, DesignWords>,
)

/**
 * Die Beschriftungen eines Designs: Dass eine Angabe *fehlt*, zeigt sich nur an ihrer Beschriftung, denn die IBAN
 * etwa steht auch im Fuß. Geschrieben, wie PDFBox den Text zurückliest (#623): Versalien als Versalien, ein
 * gesperrtes Wort am Stück.
 */
@Serializable
data class DesignWords(
    @SerialName("faelligkeit") val dueDateLabel: String,
    @SerialName("bankverbindung") val bankHeading: String? = null,
    @SerialName("rabatt") val discountHeading: String,
    @SerialName("fortsetzung") val continuationNote: String,
    @SerialName("seitenzahl") val pageNumber: PageNumberText,
    @SerialName("gruss") val greeting: String? = null,
    @SerialName("einzelpreis") val columnHeading: String,
)

enum class PageNumberVariable {
    SEITE,
    SEITEN,
}

/** `Seite <<SEITE>> von <<SEITEN>>`: Beide Platzhalter muss es geben, sonst prüfte das Netz die Zählung nicht. */
@Serializable(with = PageNumberTextSerializer::class)
class PageNumberText(
    val raw: String,
) {
    private val template: TextTemplate<PageNumberVariable> =
        try {
            TextTemplate.parse(raw)
        } catch (e: IllegalArgumentException) {
            throw InvalidValueException("${e.message} Bekannt sind <<SEITE>> und <<SEITEN>>.")
        }

    init {
        val used = template.map({ null }, { it }).filterNotNull().toSet()
        if (used != PageNumberVariable.entries.toSet()) {
            throw InvalidValueException("Die Seitenzahl braucht <<SEITE>> und <<SEITEN>>, sie hat aber '$raw'.")
        }
    }

    fun of(
        page: Int,
        pages: Int,
    ): String =
        template
            .map({ it }) {
                when (it) {
                    PageNumberVariable.SEITE -> page.toString()
                    PageNumberVariable.SEITEN -> pages.toString()
                }
            }.joinToString("")

    override fun equals(other: Any?): Boolean = other is PageNumberText && raw == other.raw

    override fun hashCode(): Int = raw.hashCode()

    override fun toString(): String = raw
}

object PageNumberTextSerializer :
    KSerializer<PageNumberText> by stringSerializer(
        name = "PageNumberText",
        encode = PageNumberText::raw,
        decode = ::PageNumberText,
    )
