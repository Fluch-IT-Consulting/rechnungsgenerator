package de.fluchitconsulting.rechnungsgenerator.generate.render

import de.fluchitconsulting.rechnungsgenerator.core.values.Currency
import de.fluchitconsulting.rechnungsgenerator.core.values.Language

/**
 * Was ein Design vom Programm voraussetzt (#622), als Abdruck: eine Zeile je Bestandteil. Der Abdruck jeder
 * Version liegt unter `/vertrag/<n>.txt`, damit eine Meldung nennen kann, was sich seit der Version eines Designs
 * geändert hat. Eigene Designs sind experimentell; jede Version darf brechen (#619).
 */
object DesignContract {
    // Ändert sich der Abdruck, bleibt DesignContractTest rot, bis VERSION steigt und sein Abdruck daliegt.
    const val VERSION = 0

    fun fingerprint(): List<String> =
        listOf(
            "zeile ${Foundation.USAGE} direkt nach \\documentclass",
            "zeile ${Template.LANGUAGE_FILE_USAGE}",
        ) +
            TemplateMacro.entries.map { "makro \\${it.macroName} ${it.arity}" } +
            TemplateValue.entries.map { "platzhalter ${it.placeholder}" + if (it.required) " pflicht" else "" } +
            ("zahlungsangabe " + TemplateValue.ZAHLUNGSANGABE.joinToString(" ") { it.placeholder }) +
            Currency.entries.map { "waehrungszeichen \\${currencySymbolOf(it)}" } +
            Language.entries.map { "sprachdatei ${DesignFolder.languageFileOf(it)}" } +
            Foundation.BUILT_IN.macroNames.map { "grundlage \\$it" } +
            Foundation.BUILT_IN.packages.map { "grundlage paket $it" }

    /** Der Abdruck einer früheren oder der jetzigen Version; `null` für eine, die dieses Programm nicht kennt. */
    fun fingerprintOf(version: Int): List<String>? =
        DesignContract::class.java
            .getResource("/vertrag/$version.txt")
            ?.readText()
            ?.lines()
            ?.filter { it.isNotBlank() }

    /** Was seit [old] dazugekommen und was weggefallen ist, je eine Zeile. */
    fun changesSince(old: List<String>): List<String> {
        val current = fingerprint()
        return current.filterNot { it in old }.map { "neu: $it" } + old.filterNot { it in current }.map { "entfällt: $it" }
    }
}

internal fun currencySymbolOf(currency: Currency): String = "zeichen${currency.name}"
