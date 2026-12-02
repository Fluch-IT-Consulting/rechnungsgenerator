package de.fluchitconsulting.rechnungsgenerator.design

import java.nio.file.Path
import kotlin.io.path.readText

/** Stammdaten, an denen `YamlLoader.loadSellerConfig` scheitert; `design neu` und `design pruefen <name>` nicht (#673). */
internal val unreadableSellerConfigs: Map<String, String> =
    mapOf(
        "unbekannter-schluessel" to Path.of("src/test/resources/stammdaten.yaml").readText() + "unbekannt: ja\n",
        // Gleich nach `einrichten` stehen die Pflichtfelder leer da.
        "vorlage" to checkNotNull(object {}.javaClass.getResource("/stammdaten-vorlage.yaml")).readText(),
    )
