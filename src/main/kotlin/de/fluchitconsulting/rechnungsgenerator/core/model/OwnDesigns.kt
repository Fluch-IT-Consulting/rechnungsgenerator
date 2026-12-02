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

    /**
     * Das eingebaute geht vor (ADR-0036); sonst das eigene unter `designs/<name>/`, falls es dort liegt. Dessen
     * `design.yaml` wird dabei gelesen, ein Mangel darin ist eine [InputFileException] (#674).
     */
    fun find(
        sellerConfig: Path,
        name: DesignName,
    ): Design? =
        Design.builtIn(name)
            ?: folderOf(sellerConfig, name).takeIf { it.isDirectory() }?.let { YamlLoader.loadOwnDesign(name, it) }

    fun resolve(
        sellerConfig: Path,
        config: SellerConfig,
    ): SellerConfig {
        val name = config.designName
        val design =
            find(sellerConfig, name)
                ?: throw InputFileException(
                    "Die Stammdaten $sellerConfig nennen unter design '$name'. ${missing(folderOf(sellerConfig, name))}",
                )
        return config.copy(design = design)
    }

    /** Die Warnung, wenn [design] ein eigenes gleichen Namens neben den Stammdaten verdrängt (ADR-0036). */
    fun shadowWarning(
        sellerConfig: Path,
        design: Design,
    ): String? =
        when (design) {
            is Design.BuiltIn -> {
                folderBeside(sellerConfig).resolve(design.name).takeIf { it.isDirectory() }?.let {
                    "Warnung: Das eingebaute Design $design verdrängt das eigene in $it; das eigene wird nicht geladen."
                }
            }
            is Design.Own -> {
                null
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
