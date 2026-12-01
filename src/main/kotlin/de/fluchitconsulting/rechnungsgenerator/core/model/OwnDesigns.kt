package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import java.nio.file.Path
import kotlin.io.path.isDirectory

/** Eigene Designs liegen unter `designs/<name>/` neben den Stammdaten, relativ zu ihnen wie das Logo (ADR-0046, #625). */
internal object OwnDesigns {
    const val FOLDER = "designs"

    val builtInNames: String get() = Design.BUILT_IN.joinToString { it.name }

    /** Ein ungültiger Name ist ein Eingabefehler, gleich ob er in den Stammdaten oder auf der Kommandozeile steht. */
    fun named(name: String): Design =
        try {
            Design.named(name)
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

    fun resolve(
        sellerConfig: Path,
        config: SellerConfig,
    ): SellerConfig {
        val design = config.design
        val folder = folderBeside(sellerConfig).resolve(design.name)
        if (design.isBuiltIn) {
            return if (folder.isDirectory()) config.copy(shadowedDesign = folder) else config
        }
        if (!folder.isDirectory()) {
            throw InputFileException(
                "Die Stammdaten $sellerConfig nennen unter design '${design.name}'. Eingebaut sind: $builtInNames; " +
                    "ein eigenes Design dieses Namens läge unter $folder, dort ist aber keines.",
            )
        }
        return config.copy(design = Design.own(design.name, folder))
    }
}
