package de.fluchitconsulting.rechnungsgenerator.generate.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignManifest
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.SourceText
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.values.Language

/**
 * Ein Design als Ordner: `design.yaml`, `vorlage.tex` und je Sprache eine Sprachdatei wie `de-de.tex` (#621).
 * Die eingebauten liegen in derselben Form im Klassenpfad wie später ein eigenes in der Ablage (#619).
 */
class DesignFolder private constructor(
    val design: Design,
    val manifest: DesignManifest,
    private val read: (String) -> TemplateFile,
) {
    fun template(language: Language): Template {
        if (language !in manifest.languages) {
            throw InputFileException(
                "Das Design $design spricht kein $language. Seine $MANIFEST nennt unter sprachen: " +
                    manifest.languages.joinToString() + ".",
            )
        }
        return Template.of(read(TEMPLATE), read(languageFileOf(language)))
    }

    companion object {
        const val MANIFEST = "design.yaml"

        const val TEMPLATE = "vorlage.tex"

        fun languageFileOf(language: Language): String = "${language.tag.lowercase()}.tex"

        fun builtIn(design: Design): DesignFolder {
            check(design in Design.BUILT_IN) { "$design ist kein eingebautes Design." }
            return of(design) { resource("/designs/${design.name}/$it") }
        }

        /** [read] liefert den Text einer Datei des Ordners, benannt relativ zu ihm. */
        internal fun of(
            design: Design,
            read: (String) -> String,
        ): DesignFolder {
            val file = { name: String -> TemplateFile("${design.name}/$name", read(name)) }
            val manifest = file(MANIFEST)
            return DesignFolder(design, YamlLoader.parseDesignManifest(SourceText(manifest.name, manifest.text)), file)
        }

        private fun resource(path: String): String =
            checkNotNull(DesignFolder::class.java.getResource(path)) { "$path fehlt im Paket" }.readText()
    }
}
