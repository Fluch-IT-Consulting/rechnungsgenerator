package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.currencySymbolOf
import de.fluchitconsulting.rechnungsgenerator.core.values.Currency

/** Eine Datei eines Designs; ihr Name steht in jeder Meldung, die sie betrifft. */
class TemplateFile(
    val name: String,
    val text: String,
) {
    /** Was TeX liest: Kommentarzeilen geleert, nicht gestrichen, damit jede Zeilennummer die der Datei bleibt. */
    internal val read: String =
        text.lines().joinToString("\n") { if (it.trimStart().startsWith("%")) "" else it }

    internal fun lineAt(index: Int): Int = read.substring(0, index).count { it == '\n' } + 1
}

/** Ein Mangel der Vorlage; ohne Zeile betrifft er die ganze Datei. */
internal class TemplateProblem(
    private val file: TemplateFile,
    private val line: Int?,
    private val message: String,
) {
    fun describe(): String = file.name + line?.let { ", Zeile $it" }.orEmpty() + ": " + message
}

/** Die statischen Prüfungen einer Vorlage samt Sprachdatei (ADR-0042, ADR-0022, ADR-0037). */
internal object TemplateCheck {
    private val NEWCOMMAND = Regex("""\\newcommand\{\\([a-zA-Z]+)}(?:\[(\d+)])?""")

    private class Definition(
        val file: TemplateFile,
        val line: Int,
        val arity: Int,
    )

    fun problemsOf(
        template: TemplateFile,
        languageFile: TemplateFile,
        currencies: Collection<Currency>,
    ): List<TemplateProblem> =
        foundation(template) +
            languageFileUsage(template) +
            placeholdersIn(languageFile) +
            currencySymbols(languageFile, currencies) +
            macros(template, languageFile) +
            unknownPlaceholders(template) +
            requiredPlaceholders(template)

    // Ohne Grundlage übersetzte eine Vorlage weiter, nur das Rundungsverbot von siunitx fehlte still (ADR-0022).
    private fun foundation(template: TemplateFile): List<TemplateProblem> {
        val lines = template.read.lines()
        val classLine = lines.indexOfFirst { it.startsWith("\\documentclass") }
        val next = lines.withIndex().drop(classLine + 1).firstOrNull { it.value.isNotBlank() }
        if (classLine >= 0 && next?.value?.trim() == Foundation.USAGE) return emptyList()
        val line = (next?.index ?: classLine).takeIf { classLine >= 0 }?.plus(1)
        return listOf(
            TemplateProblem(
                template,
                line,
                "Die Vorlage lädt die Grundlage nicht direkt nach \\documentclass. Die erste Zeile danach muss " +
                    "${Foundation.USAGE} sein, denn die Grundlage lädt pdfx.",
            ),
        )
    }

    private fun languageFileUsage(template: TemplateFile): List<TemplateProblem> =
        listOfNotNull(
            TemplateProblem(
                template,
                null,
                "Die Vorlage lädt ihre Sprachdatei nicht. Sie braucht eine Zeile ${Template.LANGUAGE_FILE_USAGE}.",
            ).takeUnless { template.read.lines().any { it.trim() == Template.LANGUAGE_FILE_USAGE } },
        )

    private fun placeholdersIn(languageFile: TemplateFile): List<TemplateProblem> =
        PLACEHOLDER
            .findAll(languageFile.read)
            .map {
                TemplateProblem(
                    languageFile,
                    languageFile.lineAt(it.range.first),
                    "Die Sprachdatei enthält ${it.value}. Werte der Rechnung setzt die Vorlage, die Sprachdatei nur Wörter.",
                )
            }.toList()

    // Ein fehlendes Währungszeichen setzte still nichts: `\csname` macht aus einem unbekannten Namen `\relax` (#409).
    private fun currencySymbols(
        languageFile: TemplateFile,
        currencies: Collection<Currency>,
    ): List<TemplateProblem> {
        val defined = NEWCOMMAND.findAll(languageFile.read).map { it.groupValues[1] }.toSet()
        return currencies
            .map(::currencySymbolOf)
            .filterNot { it in defined }
            .map { TemplateProblem(languageFile, null, "Die Sprachdatei kennt kein \\$it. Sie braucht \\newcommand{\\$it}.") }
    }

    private fun macros(
        template: TemplateFile,
        languageFile: TemplateFile,
    ): List<TemplateProblem> {
        val defined = definitionsIn(template) + definitionsIn(languageFile)
        return TemplateMacro.entries.mapNotNull { macro ->
            val definition = defined[macro.macroName]
            when {
                definition == null -> {
                    TemplateProblem(
                        template,
                        null,
                        "Der Renderer ruft \\${macro.macroName} auf, aber weder Vorlage noch Sprachdatei definieren es.",
                    )
                }

                definition.arity != macro.arity -> {
                    TemplateProblem(
                        definition.file,
                        definition.line,
                        "\\${macro.macroName} nimmt hier ${definition.arity} Argumente, der Renderer übergibt ${macro.arity}.",
                    )
                }

                else -> {
                    null
                }
            }
        }
    }

    private fun definitionsIn(file: TemplateFile): Map<String, Definition> =
        NEWCOMMAND.findAll(file.read).associate {
            it.groupValues[1] to Definition(file, file.lineAt(it.range.first), it.groupValues[2].toIntOrNull() ?: 0)
        }

    // Ein Platzhalter ohne Wert stünde sonst gesetzt in einem gültigen PDF/A (#30).
    private fun unknownPlaceholders(template: TemplateFile): List<TemplateProblem> {
        val known = TemplateValue.entries.map { it.name }.toSet()
        return PLACEHOLDER
            .findAll(template.read)
            .filterNot { it.groupValues[1] in known }
            .map {
                TemplateProblem(
                    template,
                    template.lineAt(it.range.first),
                    "Die Vorlage enthält ${it.value}, und das kennt der Renderer nicht.",
                )
            }.toList()
    }

    private fun requiredPlaceholders(template: TemplateFile): List<TemplateProblem> {
        val missing =
            TemplateValue.entries
                .filter { it.required && it.placeholder !in template.read }
                .map { TemplateProblem(template, null, "Die Vorlage setzt ${it.placeholder} nicht, und das darf keine Vorlage weglassen.") }
        val payment =
            TemplateProblem(
                template,
                null,
                "Die Vorlage sagt nichts über die Zahlung: Sie setzt keinen von " +
                    TemplateValue.ZAHLUNGSANGABE.joinToString(", ") { it.placeholder } +
                    ", und einen davon muss jede Vorlage setzen.",
            ).takeUnless { TemplateValue.ZAHLUNGSANGABE.any { it.placeholder in template.read } }
        return missing + listOfNotNull(payment)
    }
}
