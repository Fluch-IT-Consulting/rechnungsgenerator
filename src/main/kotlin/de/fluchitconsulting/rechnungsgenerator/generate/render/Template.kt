package de.fluchitconsulting.rechnungsgenerator.generate.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.values.Language

internal val PLACEHOLDER = Regex("<<([A-Z_]+)>>")

/**
 * Eine geprüfte Vorlage samt Sprachdatei (ADR-0017, ADR-0025). Gebaut wird nur über [of]; ein Mangel der Vorlage
 * ist ein Eingabefehler, denn ein Design kann auch von außen kommen. Liefert der Renderer falsche Werte, ist das
 * dagegen ein Fehler im Programm und ein [check].
 */
class Template private constructor(
    private val source: String,
    private val languageFile: String,
) {
    fun uses(value: TemplateValue): Boolean = value.placeholder in source

    val files: Map<String, ByteArray>
        get() =
            mapOf(
                Foundation.FILE_NAME to Foundation.BUILT_IN.content,
                LANGUAGE_FILE_NAME to languageFile.toByteArray(),
            )

    /**
     * Setzt die Werte in einem Durchgang ein: Ein Wert mit `<<…>>` darin ist Inhalt, nacheinander ersetzt fände
     * der nächste Schritt ihn wieder. Die Lambda-Variante von `Regex.replace` setzt wörtlich ein, `\` und `$1`
     * sind dort keine Rückverweise.
     *
     * Ein Platzhalter ohne Wert stünde sonst gesetzt in einem gültigen PDF/A (#30). Nur diese Richtung: Einen
     * Wert zu übergehen, ist einem Design erlaubt (#188).
     */
    fun fillIn(values: Map<TemplateValue, Latex>): String {
        checkLineBreaks(values)

        val byName = values.mapKeys { (key, _) -> key.name }

        // Geprüft wird die Vorlage, nicht das Ergebnis: Dort kann ein Platzhalter als Inhalt stehen.
        PLACEHOLDER.findAll(source).firstOrNull { it.groupValues[1] !in byName }?.let {
            error("Die Vorlage enthält ${it.value}, aber der Renderer liefert dafür keinen Wert.")
        }

        return PLACEHOLDER.replace(source) { byName.getValue(it.groupValues[1]).tex }
    }

    /**
     * Zeilenwechsel stehen als Makro in der Vorlage (ADR-0017). Geprüft wird das Ergebnis, damit kein Weg an der
     * Regel vorbeiführt: Eine Zeile, die mit `[` beginnt, bräche nach einem rohen `\\` den Satz ab.
     */
    private fun checkLineBreaks(values: Map<TemplateValue, Latex>) {
        values.forEach { (key, value) ->
            check("\\\\" !in value.tex) {
                "Der Renderer liefert für ${key.placeholder} ein rohes \\\\. Zeilenwechsel stehen in der Vorlage, " +
                    "der Renderer ruft sie als Makro aus TemplateMacro auf."
            }
        }
    }

    companion object {
        const val LANGUAGE_FILE_NAME = "sprache.tex"

        const val LANGUAGE_FILE_USAGE = "\\input{sprache}"

        fun of(design: Design, language: Language): Template =
            of(
                resource("${design.label}.tex", "Vorlage"),
                resource(languageFileOf(design, language), "Sprachdatei"),
            )

        fun languageFileOf(design: Design, language: Language): String = "${design.label}-${language.tag.lowercase()}.tex"

        private fun resource(name: String, what: String): TemplateFile {
            val path = "/templates/$name"
            return TemplateFile(name, checkNotNull(Template::class.java.getResource(path)) { "$what $path fehlt" }.readText())
        }

        /** Nennt jeden Mangel mit Datei und Zeile auf einmal: Wer ein Design schreibt, soll nicht einzeln nachbessern. */
        fun of(source: TemplateFile, languageFile: TemplateFile): Template {
            val problems = TemplateCheck.problemsOf(source, languageFile)
            if (problems.isNotEmpty()) {
                throw InputFileException(
                    "Die Vorlage ${source.name} lässt sich nicht verwenden:\n" + problems.joinToString("\n") { "  " + it.describe() },
                )
            }
            return Template(withoutCommentLines(source.text), languageFile.text)
        }
    }
}

/**
 * Streicht die Zeilen, die mit `%` beginnen: Sonst machte jede geänderte Kommentarzeile die Vergleichsdateien
 * rot. Nachgestellte `%` bleiben – in einer Makrodefinition unterdrücken sie den Zwischenraum, und `\%` ist gar
 * keiner.
 */
internal fun withoutCommentLines(source: String): String =
    source
        .lines()
        .filterNot { it.trimStart().startsWith("%") }
        .joinToString("\n")
