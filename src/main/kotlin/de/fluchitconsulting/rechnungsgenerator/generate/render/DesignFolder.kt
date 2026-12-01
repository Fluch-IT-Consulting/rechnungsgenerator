package de.fluchitconsulting.rechnungsgenerator.generate.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignManifest
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.SourceText
import de.fluchitconsulting.rechnungsgenerator.core.model.YamlLoader
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import java.io.IOException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText

/**
 * Ein Design als Ordner: `design.yaml`, `vorlage.tex` und je Sprache eine Sprachdatei wie `de-de.tex` (#621).
 * Die eingebauten liegen in derselben Form im Klassenpfad wie ein eigenes in der Ablage (#625).
 */
class DesignFolder private constructor(
    val design: Design,
    val manifest: DesignManifest,
    private val read: (String) -> TemplateFile,
    private val files: Map<String, ByteArray> = emptyMap(),
) {
    fun template(language: Language): Template {
        if (language !in manifest.languages) {
            throw InputFileException(
                "Das Design $design spricht kein $language. Seine $MANIFEST nennt unter sprachen: " +
                    manifest.languages.joinToString() + ".",
            )
        }
        return Template.of(read(TEMPLATE), read(languageFileOf(language)), files)
    }

    companion object {
        const val MANIFEST = "design.yaml"

        const val TEMPLATE = "vorlage.tex"

        /** Schriften und TikZ-Fragmente eines eigenen Designs; sie liegen beim Satz neben der Vorlage (#625). */
        const val FILES = "dateien"

        // Diese Namen belegt der Satz selbst; eine gleichnamige Datei des Designs ersetzte sie still.
        private val RESERVED = setOf(Foundation.FILE_NAME, Template.LANGUAGE_FILE_NAME)

        fun languageFileOf(language: Language): String = "${language.tag.lowercase()}.tex"

        fun of(design: Design): DesignFolder = design.folder?.let { fromFolder(design, it) } ?: builtIn(design)

        fun builtIn(design: Design): DesignFolder {
            check(design.isBuiltIn) { "$design ist kein eingebautes Design." }
            return of(design) { resource("/designs/${design.name}/$it") }
        }

        /** [read] liefert den Text einer Datei des Ordners, benannt relativ zu ihm. */
        internal fun of(
            design: Design,
            files: Map<String, ByteArray> = emptyMap(),
            read: (String) -> String,
        ): DesignFolder {
            val file = { name: String -> TemplateFile(design.folder?.resolve(name)?.toString() ?: "${design.name}/$name", read(name)) }
            val source = file(MANIFEST)
            val manifest = YamlLoader.parseDesignManifest(SourceText(source.name, source.text))
            checkContract(design, manifest.contract)
            return DesignFolder(design, manifest, file, files)
        }

        // Keine Kompatibilitätsschicht: Ein Design für einen anderen Vertrag bricht, mit den Änderungen (#619).
        private fun checkContract(
            design: Design,
            contract: Int,
        ) {
            if (contract == DesignContract.VERSION) return
            val old =
                DesignContract.fingerprintOf(contract)?.takeIf { contract < DesignContract.VERSION }
                    ?: throw InputFileException(
                        "Das Design $design verlangt unter vertrag die Version $contract, dieses Programm kennt " +
                            "Version ${DesignContract.VERSION}. Ein neueres Programm oder ein angepasstes Design hilft.",
                    )
            throw InputFileException(
                "Das Design $design ist für Vertrag $contract geschrieben, dieses Programm erwartet Vertrag " +
                    "${DesignContract.VERSION}. Seitdem hat sich geändert:\n" +
                    DesignContract.changesSince(old).joinToString("\n") { "  $it" },
            )
        }

        private fun fromFolder(
            design: Design,
            folder: Path,
        ): DesignFolder =
            of(design, filesIn(design, folder.resolve(FILES))) { name ->
                val file = folder.resolve(name)
                try {
                    file.readText()
                } catch (e: NoSuchFileException) {
                    throw InputFileException("Dem Design $design fehlt $file.")
                } catch (e: IOException) {
                    throw InputFileException("Die Datei $file des Designs $design konnte nicht gelesen werden: ${e.message}")
                }
            }

        private fun filesIn(
            design: Design,
            folder: Path,
        ): Map<String, ByteArray> {
            if (!folder.isDirectory()) return emptyMap()
            val entries = folder.listDirectoryEntries().sortedBy { it.name }
            entries.firstOrNull { !it.isRegularFile() }?.let {
                throw InputFileException("Das Design $design hat unter $folder ein Verzeichnis $it; dort liegen nur Dateien.")
            }
            entries.firstOrNull { it.name in RESERVED || it.name.startsWith("logo.") }?.let {
                throw InputFileException(
                    "Das Design $design bringt $it mit. Den Namen belegt der Satz selbst " +
                        "(${RESERVED.joinToString()}, logo.*); die Datei braucht einen anderen.",
                )
            }
            return entries.associate { it.name to it.readBytes() }
        }

        private fun resource(path: String): String =
            checkNotNull(DesignFolder::class.java.getResource(path)) { "$path fehlt im Paket" }.readText()
    }
}
