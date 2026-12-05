package de.fluchitconsulting.rechnungsgenerator.core.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.YamlException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.notExists
import kotlin.io.path.readBytes
import kotlin.io.path.readText

/** Eine Eingabedatei ist nicht zu lesen; die Meldung nennt Datei und Grund. */
class InputFileException(message: String) : Exception(message)

/** Eine Eingabe samt dem Namen, unter dem jede Meldung sie nennt: ein Pfad oder, im Klassenpfad, ein Name. */
class SourceText(
    val name: String,
    val text: String,
)

// kaml im strikten Modus: Ein unbekannter Schlüssel ist ein Fehler, ein Tippfehler fällt so auf.
object YamlLoader {
    private val yaml = Yaml.default

    // Nur für den Kopf eines Manifests, dessen übrige Schlüssel ein anderer Vertrag sein dürfen.
    private val lenientYaml = Yaml(configuration = YamlConfiguration(strictMode = false))

    /** Ohne Logo und Signatur: Ohne Datei gibt es kein Verzeichnis, gegen das ihr Ort gälte. */
    fun parseSellerConfig(text: String): SellerConfig {
        val config = decodeSellerConfig(text)
        if (config.logoFile != null) {
            throw SerializationException("logo: Ein Logo lässt sich nur mit loadSellerConfig lesen, das den Ort der Stammdaten kennt.")
        }
        if (config.signingKeyFile != null) {
            throw SerializationException(
                "signatur: Ein Schlüssel lässt sich nur mit loadSellerConfig finden, das den Ort der Stammdaten kennt.",
            )
        }
        return config
    }

    fun parseInvoice(text: String): Invoice = decode(Invoice.serializer(), text)

    fun loadSellerConfig(path: Path): SellerConfig {
        val config = read(path, parse = ::decodeSellerConfig)
        return config.copy(
            logo = config.logoFile?.let { readLogo(path, it) },
            signingKey = config.signingKeyFile?.let { besideSellerConfig(path, it) },
        )
    }

    fun loadInvoice(path: Path): Invoice = read(path, parse = ::parseInvoice)

    fun parseDesignManifest(
        design: DesignName,
        source: SourceText,
    ): DesignManifest = parse(source) { decodeDesignManifest(design, it) }

    fun loadBuiltInManifest(design: DesignName): DesignManifest {
        val name = "$design/${Design.MANIFEST}"
        val text = packagedResource("/designs/$name").readText()
        return parseDesignManifest(design, SourceText(name, text))
    }

    /** Fehlt die `design.yaml`, sagt die Meldung es wie bei den anderen Dateien des Designs (#675). */
    fun loadOwnDesign(
        name: DesignName,
        folder: Path,
        zip: Path? = null,
    ): Design.Own {
        val file = folder.resolve(Design.MANIFEST)
        val described = Design.Own.describe(folder, zip, file)
        if (file.notExists()) throw InputFileException("Dem Design $name fehlt $described.")
        return Design.Own(name.value, folder, read(file, described) { decodeDesignManifest(name, it) }, zip)
    }

    /** Jeder Fehler nennt die Datei: kaml nennt nur den Schlüssel, und `erzeuge` liest zwei Dateien. */
    private fun <T> read(
        path: Path,
        name: String = path.toString(),
        parse: (String) -> T,
    ): T {
        val text =
            try {
                path.readText()
            } catch (e: IOException) {
                throw InputFileException("Die Datei $name konnte nicht gelesen werden: ${reasonFor(e)}.")
            }
        return parse(SourceText(name, text), parse)
    }

    private fun <T> parse(
        source: SourceText,
        parse: (String) -> T,
    ): T =
        try {
            parse(source.text)
        } catch (e: SerializationException) {
            throw InputFileException("Die Datei ${source.name} konnte nicht gelesen werden:\n${e.message}")
        }

    // Das Netz prüft jede Sprache, die das Design spricht; ohne ihre Wörter erkennte es keine fehlende Angabe.
    private fun decodeDesignManifest(
        design: DesignName,
        text: String,
    ): DesignManifest {
        DesignContractVersions.check(design, decodeLenient(ContractHeader.serializer(), text).contract)
        val manifest = decode(DesignManifest.serializer(), text)
        if (manifest.languages.isEmpty()) {
            throw SerializationException("sprachen: Ein Design spricht mindestens eine Sprache.")
        }
        if (manifest.currencies.isEmpty()) {
            throw SerializationException("waehrungen: Ein Design setzt mindestens eine Währung.")
        }
        val missing = manifest.languages.filterNot { it in manifest.mandatoryDetailsHints.words }
        if (missing.isNotEmpty()) {
            throw SerializationException("pruefung.woerter: Es fehlen die Wörter für ${missing.joinToString()}.")
        }
        return manifest
    }

    @Serializable
    private class ContractHeader(
        @SerialName("vertrag") val contract: Int,
    )

    private fun <T> decodeLenient(
        deserializer: DeserializationStrategy<T>,
        text: String,
    ): T = describingYamlErrors { lenientYaml.decodeFromString(deserializer, text) }

    private fun decodeSellerConfig(text: String): SellerConfig = decode(SellerConfig.serializer(), text)

    /** `decodeFromString` in zwei Schritten: Dazwischen sehen [ControlCharacters] und [BlankValues] den Knotenbaum. */
    private fun <T> decode(
        deserializer: DeserializationStrategy<T>,
        text: String,
    ): T = describingYamlErrors { decodeChecked(deserializer, text) }

    private inline fun <T> describingYamlErrors(decode: () -> T): T =
        try {
            decode()
        } catch (e: YamlException) {
            throw SerializationException(YamlErrors.describe(e), e)
        }

    private fun <T> decodeChecked(
        deserializer: DeserializationStrategy<T>,
        text: String,
    ): T {
        val root = yaml.parseToYamlNode(text)
        val found = ControlCharacters.findIn(root)
        if (found.isNotEmpty()) {
            throw SerializationException(
                "Steuerzeichen gehören weder ins PDF noch in die E-Rechnung:\n" +
                    found.joinToString("\n") { "  $it" } +
                    "\nSie entstehen in doppelten Anführungszeichen aus Escapes wie \\x0B oder \\r. " +
                    "Tabulator und Zeilenumbruch sind erlaubt.",
            )
        }
        val blank = BlankValues.findIn(root)
        if (blank.isNotEmpty()) {
            throw SerializationException(
                "Ein leerer Wert nennt nichts:\n" +
                    blank.joinToString("\n") { "  $it" } +
                    "\nIst nichts gemeint, entfällt der Schlüssel ganz; ein Pflichtfeld braucht einen Wert.",
            )
        }
        return yaml.decodeFromYamlNode(deserializer, root)
    }

    /** Jede Meldung nennt beide Dateien. */
    private fun readLogo(
        sellerConfig: Path,
        logoFile: String,
    ): Logo {
        val source = besideSellerConfig(sellerConfig, logoFile)
        val named = "Die Stammdaten $sellerConfig nennen unter logo die Datei $source"
        if (!Logo.isAllowed(source)) {
            throw InputFileException("$named. ${Logo.unsupported(source)}")
        }
        val content =
            try {
                source.readBytes()
            } catch (e: IOException) {
                throw InputFileException("$named, und sie konnte nicht gelesen werden: ${reasonFor(e)}.")
            }
        return Logo(source, content)
    }

    /** Relativ zu den Stammdaten, nicht zum Arbeitsverzeichnis. */
    private fun besideSellerConfig(
        sellerConfig: Path,
        entry: String,
    ): Path =
        sellerConfig
            .toAbsolutePath()
            .parent
            .resolve(entry)
            .normalize()

    /** Die zwei häufigen Fälle tragen als Meldung nur den Pfad. */
    private fun reasonFor(e: IOException): String =
        when (e) {
            // Die vollen Namen, weil kotlin.io gleichnamige Ausnahmen mitbringt.
            is java.nio.file.NoSuchFileException -> "es gibt sie nicht"
            is java.nio.file.AccessDeniedException -> "keine Leseberechtigung"
            else -> e.message ?: e.toString()
        }
}
