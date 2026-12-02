package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import java.nio.file.Path
import kotlin.io.path.isDirectory

/** Eigene Designs liegen unter `designs/<name>/` neben den Stammdaten, relativ zu ihnen wie das Logo (ADR-0046, #625). */
internal object OwnDesigns {
    const val FOLDER = "designs"

    val builtInNames: String get() = Design.BUILT_IN.joinToString { it.name }

    /** Ein ungültiger Name ist ein Eingabefehler, gleich ob er in den Stammdaten oder auf der Kommandozeile steht. */
    fun named(name: String): DesignName =
        try {
            DesignName.of(name)
        } catch (e: InvalidValueException) {
            throw InputFileException(e.message!!)
        }

    /** Der Ordner, in dem je ein Unterordner ein eigenes Design ist. */
    fun folderBeside(sellerConfig: Path): Path =
        sellerConfig
            .toAbsolutePath()
            .parent
            .resolve(FOLDER)
            .normalize()

    /** Wo ein eigenes Design dieses Namens läge, ob es dort liegt oder nicht. */
    fun folderOf(
        sellerConfig: Path,
        name: DesignName,
    ): Path = folderBeside(sellerConfig).resolve(name.value)

    /** Das eingebaute geht vor (ADR-0036); sonst das eigene unter `designs/<name>/`, falls es dort liegt. */
    fun find(
        sellerConfig: Path,
        name: DesignName,
    ): Design? =
        Design.builtIn(name)
            ?: folderOf(sellerConfig, name).takeIf { it.isDirectory() }?.let { Design.Own(name.value, it) }

    fun resolve(
        sellerConfig: Path,
        config: SellerConfig,
    ): SellerConfig {
        val name = config.designName
        val folder = folderOf(sellerConfig, name)
        return when (val design = find(sellerConfig, name)) {
            is Design.BuiltIn -> config.copy(design = design, shadowedDesign = folder.takeIf { it.isDirectory() })
            is Design.Own -> config.copy(design = design)
            null -> throw InputFileException("Die Stammdaten $sellerConfig nennen unter design '$name'. ${missing(folder)}")
        }
    }

    /** Ein Design nach seinem Namen, etwa von der Kommandozeile; von den Stammdaten zählt nur ihr Ort (#673). */
    fun designNamed(
        sellerConfig: Path,
        name: String,
    ): Design {
        val designName = named(name)
        return find(sellerConfig, designName)
            ?: throw InputFileException("Ein Design '$designName' gibt es nicht. ${missing(folderOf(sellerConfig, designName))}")
    }

    private fun missing(folder: Path): String =
        "Eingebaut sind: $builtInNames; ein eigenes Design dieses Namens läge unter $folder, dort ist aber keines."
}
