package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.enumSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/**
 * Gewählt in den Stammdaten (ADR-0011). Ein Design ist ein Ordner mit `design.yaml`, Vorlage und Sprachdateien;
 * [name] ist der Name des Ordners (#621). Die Menge ist offen, damit eigene Designs dazukommen können (#619).
 */
@Serializable(with = DesignSerializer::class)
class Design private constructor(
    val name: String,
) {
    override fun equals(other: Any?): Boolean = other is Design && name == other.name

    override fun hashCode(): Int = name.hashCode()

    override fun toString(): String = name

    companion object {
        val HELSINKI = Design("helsinki")

        val PRAG = Design("prag")

        /** Die Designs im Paket, je ein Ordner unter `/designs/` im Klassenpfad. */
        val BUILT_IN: List<Design> = listOf(HELSINKI, PRAG)
    }
}

object DesignSerializer :
    KSerializer<Design> by enumSerializer(
        name = "Design",
        values = Design.BUILT_IN,
        unknown = "Unbekanntes Design",
        normalize = { it.trim().lowercase() },
        keyOf = Design::name,
    )
