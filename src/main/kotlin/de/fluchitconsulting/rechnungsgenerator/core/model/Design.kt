package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import de.fluchitconsulting.rechnungsgenerator.core.serialization.stringSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import java.nio.file.Path

/**
 * Gewählt in den Stammdaten (ADR-0011). Ein Design ist ein Ordner mit `design.yaml`, Vorlage und Sprachdateien;
 * [name] ist der Name des Ordners (#621). Ein eingebautes liegt im Klassenpfad, ein eigenes unter [folder] (#625).
 * Ein eigenes ohne [folder] ist erst genannt: Wo es liegt, weiß nur `YamlLoader.loadSellerConfig`.
 */
@Serializable(with = DesignSerializer::class)
class Design private constructor(
    val name: String,
    val folder: Path?,
) {
    val isBuiltIn: Boolean get() = folder == null && BUILT_IN.any { it.name == name }

    /** Gelesen beim ersten Zugriff; ein Mangel darin ist ein Eingabefehler wie einer der Stammdaten. */
    val manifest: DesignManifest by lazy { YamlLoader.loadDesignManifest(this) }

    override fun equals(other: Any?): Boolean = other is Design && name == other.name && folder == other.folder

    override fun hashCode(): Int = name.hashCode()

    override fun toString(): String = name

    companion object {
        const val MANIFEST = "design.yaml"

        val HELSINKI = Design("helsinki", null)

        val PRAG = Design("prag", null)

        /** Die Designs im Paket, je ein Ordner unter `/designs/` im Klassenpfad. */
        val BUILT_IN: List<Design> = listOf(HELSINKI, PRAG)

        // Nur, was als Ordnername überall gilt und kein Pfad ist: kein `/`, kein `..`.
        private val NAME = Regex("[a-z0-9][a-z0-9_-]*")

        /** Ein eingebautes Design sticht ein eigenes gleichen Namens (#619). */
        fun named(name: String): Design {
            val normalized = name.trim().lowercase()
            if (!NAME.matches(normalized)) {
                throw InvalidValueException(
                    "Ungültiger Designname '$name'. Ein Design heißt wie sein Ordner: Kleinbuchstaben, Ziffern, - und _.",
                )
            }
            return BUILT_IN.find { it.name == normalized } ?: Design(normalized, null)
        }

        fun own(
            name: String,
            folder: Path,
        ): Design = Design(name, folder)
    }
}

object DesignSerializer :
    KSerializer<Design> by stringSerializer(
        name = "Design",
        encode = Design::name,
        decode = Design::named,
    )
