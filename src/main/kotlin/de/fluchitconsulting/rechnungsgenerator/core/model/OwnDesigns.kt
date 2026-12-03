package de.fluchitconsulting.rechnungsgenerator.core.model

import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * Eigene Designs liegen unter `designs/<name>/` oder als `designs/<name>.zip` neben den Stammdaten, relativ zu ihnen wie
 * das Logo (ADR-0046, #625, #698).
 */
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

    /** Wo ein eigenes Design dieses Namens als ZIP läge. */
    fun zipOf(
        sellerConfig: Path,
        name: DesignName,
    ): Path = folderBeside(sellerConfig).resolve(name.value + DesignZip.EXTENSION)

    /**
     * Das eingebaute geht vor (ADR-0036); sonst das eigene unter `designs/<name>/` oder `designs/<name>.zip`, falls es
     * dort liegt. Dessen `design.yaml` wird dabei gelesen, ein Mangel darin ist eine [InputFileException] (#674).
     */
    fun find(
        sellerConfig: Path,
        name: DesignName,
    ): Design? = Design.builtIn(name) ?: findOwn(sellerConfig, name)

    // Ordner und ZIP gleichen Namens: Anders als beim eingebauten verhindert nichts den Konflikt (#698).
    private fun findOwn(
        sellerConfig: Path,
        name: DesignName,
    ): Design.Own? {
        val folder = folderOf(sellerConfig, name).takeIf { it.isDirectory() }
        val zip = zipOf(sellerConfig, name).takeIf { it.isRegularFile() }
        if (folder != null && zip != null) {
            throw InputFileException(
                "Das Design $name liegt zweimal neben den Stammdaten, als $folder und als $zip. Welches gilt, ist " +
                    "nicht ausgemacht; eines von beiden muss weg.",
            )
        }
        return when {
            folder != null -> YamlLoader.loadOwnDesign(name, folder)
            zip != null -> YamlLoader.loadOwnDesign(name, DesignZip.open(name, zip), zip)
            else -> null
        }
    }

    /**
     * Das Design, in dem [invoice] gesetzt wird: ihr eigenes, sonst das der Stammdaten (#701). Aufgelöst wird nur
     * dieses; ein unbrauchbares in den Stammdaten stört eine Rechnung nicht, die ein anderes wählt.
     */
    fun chosen(
        sellerConfig: Path,
        config: SellerConfig,
        invoiceFile: Path,
        invoice: Invoice,
    ): Design =
        when (val name = invoice.design) {
            null -> ofSellerConfig(sellerConfig, config)
            else -> resolve(sellerConfig, name) { "Die Rechnungsdatei $invoiceFile nennt unter design '$name'." }
        }

    /** Das Design der Stammdaten, etwa für `design pruefen` ohne Namen. */
    fun ofSellerConfig(
        sellerConfig: Path,
        config: SellerConfig,
    ): Design {
        val name = config.designName
        return resolve(sellerConfig, name) { "Die Stammdaten $sellerConfig nennen unter design '$name'." }
    }

    private fun resolve(
        sellerConfig: Path,
        name: DesignName,
        source: () -> String,
    ): Design = find(sellerConfig, name) ?: throw InputFileException("${source()} ${missing(sellerConfig, name)}")

    /** Die Warnung, wenn [design] ein eigenes gleichen Namens neben den Stammdaten verdrängt (ADR-0036). */
    fun shadowWarning(
        sellerConfig: Path,
        design: Design,
    ): String? =
        when (design) {
            is Design.BuiltIn -> {
                val name = DesignName.of(design.name)
                val shadowed =
                    listOfNotNull(
                        folderOf(sellerConfig, name).takeIf { it.isDirectory() },
                        zipOf(sellerConfig, name).takeIf { it.isRegularFile() },
                    )
                shadowed.takeIf { it.isNotEmpty() }?.let {
                    "Warnung: Das eingebaute Design $design verdrängt das eigene in ${it.joinToString(" und ")}; " +
                        "das eigene wird nicht geladen."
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
            ?: throw InputFileException("Ein Design '$designName' gibt es nicht. ${missing(sellerConfig, designName)}")
    }

    private fun missing(
        sellerConfig: Path,
        name: DesignName,
    ): String =
        "Eingebaut sind: $builtInNames; ein eigenes Design dieses Namens läge unter ${folderOf(sellerConfig, name)} " +
            "oder als ${zipOf(sellerConfig, name)}, dort ist aber keines."
}
