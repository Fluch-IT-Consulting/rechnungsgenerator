package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import de.fluchitconsulting.rechnungsgenerator.core.serialization.stringSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import java.nio.file.Path

/**
 * Gewählt in den Stammdaten, abweichend in der Rechnungsdatei (ADR-0050). Ein Design ist ein Ordner mit `design.yaml`,
 * Vorlage und Sprachdateien; [name] ist der Name des Ordners (#621). Ein eingebautes liegt im Klassenpfad, ein eigenes
 * unter [Own.folder] (#625), auch in einem ZIP (#698).
 */
sealed class Design {
    abstract val name: String

    // Gelesen, wo das Design entsteht, und nicht erst in einer Regel (#674).
    abstract val manifest: DesignManifest

    final override fun toString(): String = name

    class BuiltIn internal constructor(
        override val name: String,
        override val manifest: DesignManifest,
    ) : Design()

    /** [folder] liegt im ZIP-Dateisystem von [zip], wenn das Design als ZIP kam (#698). */
    data class Own(
        override val name: String,
        val folder: Path,
        override val manifest: DesignManifest,
        val zip: Path? = null,
    ) : Design() {
        /** [file] aus [folder], wie eine Meldung sie nennt: im ZIP als `…/havana.zip: vorlage.tex` (#698). */
        fun describe(file: Path): String = describe(folder, zip, file)

        companion object {
            fun describe(
                folder: Path,
                zip: Path?,
                file: Path,
            ): String = if (zip == null) file.toString() else "$zip: ${folder.relativize(file)}"
        }
    }

    companion object {
        const val MANIFEST = "design.yaml"

        val HELSINKI = loadBuiltIn("helsinki")

        val PRAG = loadBuiltIn("prag")

        /** Die Designs im Paket, je ein Ordner unter `/designs/` im Klassenpfad. */
        val BUILT_IN: List<BuiltIn> = listOf(HELSINKI, PRAG)

        fun builtIn(name: DesignName): BuiltIn? = BUILT_IN.find { it.name == name.value }

        private fun loadBuiltIn(name: String): BuiltIn = BuiltIn(name, YamlLoader.loadBuiltInManifest(DesignName.of(name)))
    }
}

/** Ein Design, wie Stammdaten oder Kommandozeile es nennen; welches es ist, entscheidet [OwnDesigns.find]. */
@Serializable(with = DesignNameSerializer::class)
@JvmInline
value class DesignName private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        // Nur, was als Ordnername überall gilt und kein Pfad ist: kein `/`, kein `..`.
        private val NAME = Regex("[a-z0-9][a-z0-9_-]*")

        // Nicht über Design.HELSINKI: Design liest beim Laden seine Manifeste und braucht dafür DesignName.
        val HELSINKI = DesignName("helsinki")

        fun of(name: String): DesignName {
            val normalized = name.trim().lowercase()
            if (!NAME.matches(normalized)) {
                throw InvalidValueException(
                    "Ungültiger Designname '$name'. Ein Design heißt wie sein Ordner: Kleinbuchstaben, Ziffern, - und _.",
                )
            }
            return DesignName(normalized)
        }
    }
}

object DesignNameSerializer :
    KSerializer<DesignName> by stringSerializer(
        name = "DesignName",
        encode = DesignName::value,
        decode = DesignName::of,
    )
