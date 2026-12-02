package de.fluchitconsulting.rechnungsgenerator.pdf.render

import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.model.DesignZip
import de.fluchitconsulting.rechnungsgenerator.core.model.InputFileException
import de.fluchitconsulting.rechnungsgenerator.core.model.packagedResource
import de.fluchitconsulting.rechnungsgenerator.core.values.Language
import java.io.IOException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.io.path.CopyActionResult
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyToRecursively
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes

/**
 * Ein Design als Ordner: `design.yaml`, `vorlage.tex` und je Sprache eine Sprachdatei wie `de-de.tex` (#621). * Die eingebauten liegen in derselben Form im Klassenpfad wie ein eigenes in der Ablage (#625).
 */
class DesignFolder private constructor(
    val design: Design,
    private val load: (String) -> TemplateFile,
    private val files: Map<String, ByteArray> = emptyMap(),
) {
    // Das Manifest liest nur YamlLoader, einmal je Design (#675).
    private val manifest get() = design.manifest

    fun template(language: Language): Template {
        if (language !in manifest.languages) {
            throw InputFileException(
                "Das Design $design spricht kein $language. Seine ${Design.MANIFEST} nennt unter sprachen: " +
                    manifest.languages.joinToString() + ".",
            )
        }
        return Template.of(load(TEMPLATE), load(languageFileOf(language)), files, manifest.currencies)
    }

    companion object {
        const val TEMPLATE = "vorlage.tex"

        /** Schriften und TikZ-Fragmente eines eigenen Designs; sie liegen beim Satz neben der Vorlage (#625). */
        const val FILES = "dateien"

        // Diese Namen belegt der Satz selbst; eine gleichnamige Datei des Designs ersetzte sie still.
        private val RESERVED = setOf(Foundation.FILE_NAME, Template.LANGUAGE_FILE_NAME)

        fun languageFileOf(language: Language): String = "${language.tag.lowercase()}.tex"

        fun of(design: Design): DesignFolder =
            when (design) {
                is Design.BuiltIn -> builtIn(design)
                is Design.Own -> fromFolder(design)
            }

        fun builtIn(design: Design.BuiltIn): DesignFolder = of(design) { packagedResource(pathInPackage(design, it)).readText() }

        /** Ein eingebautes Datei für Datei aus dem Paket, ein eigenes mit allem, was in seinem Ordner liegt (#626). */
        @OptIn(ExperimentalPathApi::class)
        fun copy(
            design: Design,
            target: Path,
        ) {
            when (design) {
                is Design.BuiltIn -> {
                    filesOf(design).forEach { target.resolve(it).writeBytes(packagedResource(pathInPackage(design, it)).readBytes()) }
                }
                is Design.Own -> {
                    if (design.zip == null) {
                        design.folder.copyToRecursively(target, followLinks = false, overwrite = true)
                    } else {
                        copyFromZip(design.folder, target)
                    }
                }
            }
        }

        // Aus dem ZIP wird ein Ordner, ohne das, was der Finder beim Packen dazulegt (#698).
        @OptIn(ExperimentalPathApi::class)
        private fun copyFromZip(
            folder: Path,
            target: Path,
        ) {
            folder.copyToRecursively(target, followLinks = false) { source, destination ->
                if (source != folder && DesignZip.isIgnored(source)) {
                    CopyActionResult.SKIP_SUBTREE
                } else {
                    source.copyToIgnoringExistingDirectory(destination, followLinks = false)
                }
            }
        }

        private fun filesOf(design: Design): List<String> =
            listOf(Design.MANIFEST, TEMPLATE) + design.manifest.languages.map(::languageFileOf)

        private fun pathInPackage(
            design: Design.BuiltIn,
            name: String,
        ): String = "/designs/${design.name}/$name"

        /** [load] liefert den Text einer Datei des Ordners, benannt relativ zu ihm. */
        internal fun of(
            design: Design,
            files: Map<String, ByteArray> = emptyMap(),
            load: (String) -> String,
        ): DesignFolder {
            val file = { name: String -> TemplateFile(pathOf(design, name), load(name)) }
            return DesignFolder(design, file, files)
        }

        private fun pathOf(
            design: Design,
            name: String,
        ): String =
            when (design) {
                is Design.BuiltIn -> "${design.name}/$name"
                is Design.Own -> design.describe(design.folder.resolve(name))
            }

        private fun fromFolder(design: Design.Own): DesignFolder =
            of(design, filesIn(design, design.folder.resolve(FILES))) { name ->
                val file = design.folder.resolve(name)
                try {
                    file.readText()
                } catch (e: NoSuchFileException) {
                    throw InputFileException("Dem Design $design fehlt ${design.describe(file)}.")
                } catch (e: IOException) {
                    throw InputFileException(
                        "Die Datei ${design.describe(file)} des Designs $design konnte nicht gelesen werden: ${e.message}",
                    )
                }
            }

        private fun filesIn(
            design: Design.Own,
            folder: Path,
        ): Map<String, ByteArray> {
            if (!folder.isDirectory()) return emptyMap()
            val described = design.describe(folder)
            // Eine .DS_Store legt Finder von sich aus an; mit im Satz änderte sie die Bytes des PDF (#668).
            val entries = folder.listDirectoryEntries().filterNot { it.name.startsWith(".") }.sortedBy { it.name }
            entries.firstOrNull { !it.isRegularFile() }?.let {
                throw InputFileException(
                    "Das Design $design hat unter $described ein Verzeichnis ${design.describe(it)}; dort liegen nur Dateien.",
                )
            }
            entries.firstOrNull { isReserved(it.name) }?.let {
                throw InputFileException(
                    "Das Design $design bringt ${design.describe(it)} mit. Den Namen belegt der Satz selbst " +
                        "(${RESERVED.joinToString()}, logo.*); die Datei braucht einen anderen.",
                )
            }
            sameButForCase(entries.map { it.name })?.let { (first, second) ->
                throw InputFileException(
                    "Das Design $design bringt unter $described $first und $second mit. Sie unterscheiden sich nur in Groß- " +
                        "und Kleinschreibung und wären beim Satz auf macOS dieselbe Datei.",
                )
            }
            return entries.associate { it.name to it.readBytes() }
        }

        // Ohne Groß- und Kleinschreibung: Auf macOS ist Sprache.tex im Arbeitsordner dieselbe Datei wie sprache.tex.
        private fun isReserved(name: String): Boolean = name.lowercase().let { it in RESERVED || it.startsWith("logo.") }

        /** Das erste Paar Namen, die sich nur in Groß- und Kleinschreibung unterscheiden, oder `null`. */
        internal fun sameButForCase(names: List<String>): Pair<String, String>? =
            names
                .groupBy { it.lowercase() }
                .values
                .firstOrNull { it.size > 1 }
                ?.let { it[0] to it[1] }
    }
}
