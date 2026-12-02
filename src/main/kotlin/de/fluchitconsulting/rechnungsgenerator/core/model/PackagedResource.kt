package de.fluchitconsulting.rechnungsgenerator.core.model

import java.net.URL

/** Eine Datei im Paket. Fehlt sie, ist das Paket kaputt, kein Eingabefehler: deshalb `checkNotNull`. */
fun packagedResource(path: String): URL = checkNotNull(PackagedResource::class.java.getResource(path)) { "$path fehlt im Paket" }

private object PackagedResource
