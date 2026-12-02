package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.DesignManifest
import de.fluchitconsulting.rechnungsgenerator.core.model.currencySymbolOf
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind

/**
 * Was ein Design vom Programm voraussetzt (#622), als Abdruck: eine Zeile je Bestandteil. Die Versionen und ihre
 * Abdrücke führt `DesignContractVersions`. Eigene Designs sind experimentell; jede Version darf brechen (#619).
 */
object DesignContract {
    fun fingerprint(): List<String> =
        manifestKeys(DesignManifest.serializer().descriptor, "") +
            listOf(
                "zeile ${Foundation.USAGE} direkt nach \\documentclass",
                "zeile ${Template.LANGUAGE_FILE_USAGE}",
            ) +
            TemplateMacro.entries.map { "makro \\${it.macroName} ${it.arity}" } +
            TemplateValue.entries.map { "platzhalter ${it.placeholder}" + if (it.required) " pflicht" else "" } +
            ("zahlungsangabe " + TemplateValue.ZAHLUNGSANGABE.joinToString(" ") { it.placeholder }) +
            namingRule(Currency.entries, Currency::name, "<Code>") { "waehrung <Code> mit \\${currencySymbolOf(it)}" } +
            namingRule(Language.entries, { it.tag.lowercase() }, "<sprache>") { "sprachdatei ${DesignFolder.languageFileOf(it)}" } +
            Foundation.BUILT_IN.macroNames.map { "grundlage \\$it" } +
            Foundation.BUILT_IN.packages.map { "grundlage paket $it" }

    // Die Regel für den Namen statt jedes Namens: Eine neue Währung oder Sprache ändert den Vertrag nicht (#663).
    // Weicht die Regel für einen Eintrag ab, steht er einzeln da, und DesignContractTest wird rot.
    private fun <T> namingRule(
        entries: List<T>,
        key: (T) -> String,
        placeholder: String,
        line: (T) -> String,
    ): List<String> = entries.map { line(it).replace(key(it), placeholder) }.distinct()

    // Die Schlüssel der design.yaml samt Pflicht; ein Wert unter einer Map steht für jeden Eintrag (`*`).
    private fun manifestKeys(
        descriptor: SerialDescriptor,
        prefix: String,
    ): List<String> =
        (0 until descriptor.elementsCount).flatMap { index ->
            val key = prefix + descriptor.getElementName(index)
            val element = descriptor.getElementDescriptor(index)
            val required = !descriptor.isElementOptional(index) && !element.isNullable
            listOf("manifest $key" + if (required) " pflicht" else "") +
                when (element.kind) {
                    StructureKind.CLASS -> manifestKeys(element, "$key.")
                    StructureKind.MAP -> manifestKeys(element.getElementDescriptor(1), "$key.*.")
                    else -> emptyList()
                }
        }
}
