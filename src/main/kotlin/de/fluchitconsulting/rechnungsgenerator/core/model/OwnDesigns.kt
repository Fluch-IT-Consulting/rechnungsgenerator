package de.fluchitconsulting.rechnungsgenerator.core.model

import java.nio.file.Path
import kotlin.io.path.isDirectory

/** Eigene Designs liegen unter `designs/<name>/` neben den Stammdaten, relativ zu ihnen wie das Logo (ADR-0012, #625). */
internal object OwnDesigns {
    const val FOLDER = "designs"

    val builtInNames: String get() = Design.BUILT_IN.joinToString { it.name }

    fun resolve(
        sellerConfig: Path,
        config: SellerConfig,
    ): SellerConfig {
        val design = config.design
        val folder =
            sellerConfig
                .toAbsolutePath()
                .parent
                .resolve(FOLDER)
                .resolve(design.name)
                .normalize()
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
