package de.fluchitconsulting.rechnungsgenerator.core.model

/**
 * Die Versionen des Vertrags der Designs (#622), je ein Abdruck unter `/vertrag/<n>.txt`. Den der jetzigen baut
 * `DesignContract` aus dem Programm; DesignContractTest hält beide gleich.
 */
object DesignContractVersions {
    // Steigt mit jedem neuen Abdruck; die früheren bleiben, wie sie sind.
    const val CURRENT = 0

    /** Der Abdruck einer früheren oder der jetzigen Version; `null` für eine, die dieses Programm nicht kennt. */
    fun fingerprintOf(version: Int): List<String>? =
        DesignContractVersions::class.java
            .getResource("/vertrag/$version.txt")
            ?.readText()
            ?.lines()
            ?.filter { it.isNotBlank() }

    /** Was seit [old] dazugekommen und was weggefallen ist, je eine Zeile. */
    fun changes(
        old: List<String>,
        current: List<String>,
    ): List<String> = current.filterNot { it in old }.map { "neu: $it" } + old.filterNot { it in current }.map { "entfällt: $it" }

    /**
     * Vor allem anderen im Manifest: Ein Design für einen früheren Vertrag erfährt so, was sich geändert hat, und
     * nicht nur, welcher Schlüssel fehlt. Keine Kompatibilitätsschicht, jede Version darf brechen (#619).
     */
    internal fun check(
        design: DesignName,
        contract: Int,
    ) {
        if (contract == CURRENT) return
        val old =
            fingerprintOf(contract)?.takeIf { contract < CURRENT }
                ?: throw InputFileException(
                    "Das Design $design verlangt unter vertrag die Version $contract, dieses Programm kennt " +
                        "Version $CURRENT. Ein neueres Programm oder ein angepasstes Design hilft.",
                )
        throw InputFileException(
            "Das Design $design ist für Vertrag $contract geschrieben, dieses Programm erwartet Vertrag $CURRENT. " +
                "Seitdem hat sich geändert:\n" + changes(old, checkNotNull(fingerprintOf(CURRENT))).joinToString("\n") { "  $it" },
        )
    }
}
