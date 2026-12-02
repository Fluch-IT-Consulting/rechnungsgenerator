package de.fluchitconsulting.rechnungsgenerator.core.model

import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/** Die Ordner der eingebauten Designs im Repository, je einer unter `<name>/`. */
val builtInDesignSources: Path = Path.of("src/main/resources/designs")

/** Eine Kopie von [design] unter [target], Datei für Datei, wie `design neu` sie anlegt. */
fun copyOfBuiltIn(
    design: Design.BuiltIn,
    target: Path,
): Path {
    target.createDirectories()
    builtInDesignSources.resolve(design.name).listDirectoryEntries().forEach { it.copyTo(target.resolve(it.name), overwrite = true) }
    return target
}

fun manifestTextOf(design: Design.BuiltIn): String = builtInDesignSources.resolve(design.name).resolve(Design.MANIFEST).readText()

/** Der Text einer `design.yaml` mit anderen `waehrungen`, etwa `[EUR]` oder `[]`. */
fun String.withCurrencies(currencies: String): String = replace(Regex("waehrungen: \\[.*]"), "waehrungen: $currencies")
