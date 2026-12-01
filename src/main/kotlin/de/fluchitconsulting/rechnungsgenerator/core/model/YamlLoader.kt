package de.fluchitconsulting.rechnungsgenerator.core.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.YamlException
import de.fluchitconsulting.rechnungsgenerator.core.serialization.InvalidValueException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.nio.file.Path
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

    /** Ohne Logo und eigenes Design: Ohne Datei gibt es kein Verzeichnis, gegen das ihr Ort gälte. */
    fun parseSellerConfig(text: String): SellerConfig {
        val config = decodeSellerConfig(text)
        if (config.logoFile != null) {
            throw SerializationException("logo: Ein Logo lässt sich nur mit loadSellerConfig lesen, das den Ort der Stammdaten kennt.")
        }
        if (!config.design.isBuiltIn) {
            throw SerializationException(
                "design: Unbekanntes Design '${config.design.name}'. Eingebaut sind: ${OwnDesigns.builtInNames}. " +
                    "Ein eigenes Design lässt sich nur mit loadSellerConfig lesen, das den Ort der Stammdaten kennt.",
            )
        }
        return config
    }

    fun parseInvoice(text: String): Invoice = decode(Invoice.serializer(), text)

    fun loadSellerConfig(path: Path): SellerConfig {
        val config = OwnDesigns.resolve(path, read(path, ::decodeSellerConfig))
        val logoFile = config.logoFile ?: return config
        return config.copy(logo = readLogo(path, logoFile))
    }

    fun loadInvoice(path: Path): Invoice = read(path, ::parseInvoice)

    /**
     * Ein Design gesucht wie das in den Stammdaten unter [sellerConfig] eingetragene, aber nach [name] (#624): ein
     * eingebautes oder eines unter `designs/<name>/` neben ihnen.
     */
    fun loadDesign(
        sellerConfig: Path,
        name: String,
    ): Design {
        val design =
            try {
                Design.named(name)
            } catch (e: InvalidValueException) {
                throw InputFileException(e.message!!)
            }
        return OwnDesigns.resolve(sellerConfig, read(sellerConfig, ::decodeSellerConfig).copy(design = design)).design
    }

    fun parseDesignManifest(
        design: Design,
        source: SourceText,
    ): DesignManifest = parse(source) { decodeDesignManifest(design, it) }

    /** Ein eingebautes Design aus dem Klassenpfad, ein eigenes aus seinem Ordner. */
    fun loadDesignManifest(design: Design): DesignManifest {
        design.folder?.let { folder -> return read(folder.resolve(Design.MANIFEST)) { decodeDesignManifest(design, it) } }
        check(design.isBuiltIn) { "Das Design $design ist weder eingebaut noch gefunden." }
        val name = "${design.name}/${Design.MANIFEST}"
        val text = checkNotNull(YamlLoader::class.java.getResource("/designs/$name")) { "$name fehlt im Paket" }.readText()
        return parseDesignManifest(design, SourceText(name, text))
    }

    /** Jeder Fehler nennt die Datei: kaml nennt nur den Schlüssel, und `erzeuge` liest zwei Dateien. */
    private fun <T> read(path: Path, parse: (String) -> T): T {
        val text =
            try {
                path.readText()
            } catch (e: IOException) {
                throw InputFileException("Die Datei $path konnte nicht gelesen werden: ${reasonFor(e)}.")
            }
        return parse(SourceText(path.toString(), text), parse)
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
        design: Design,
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
        val missing = manifest.languages.filterNot { it in manifest.check.words }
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
    ): T =
        try {
            lenientYaml.decodeFromString(deserializer, text)
        } catch (e: YamlException) {
            throw SerializationException(YamlErrors.describe(e), e)
        }

    private fun decodeSellerConfig(text: String): SellerConfig = decode(SellerConfig.serializer(), text)

    /** `decodeFromString` in zwei Schritten: Dazwischen sehen [ControlCharacters] und [BlankValues] den Knotenbaum. */
    private fun <T> decode(
        deserializer: DeserializationStrategy<T>,
        text: String,
    ): T =
        try {
            decodeChecked(deserializer, text)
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

    /** Relativ zu den Stammdaten, nicht zum Arbeitsverzeichnis. Jede Meldung nennt beide Dateien. */
    private fun readLogo(
        sellerConfig: Path,
        logoFile: String,
    ): Logo {
        val source =
            sellerConfig
                .toAbsolutePath()
                .parent
                .resolve(logoFile)
                .normalize()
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

    /** Die zwei häufigen Fälle tragen als Meldung nur den Pfad. */
    private fun reasonFor(e: IOException): String =
        when (e) {
            // Die vollen Namen, weil kotlin.io gleichnamige Ausnahmen mitbringt.
            is java.nio.file.NoSuchFileException -> "es gibt sie nicht"
            is java.nio.file.AccessDeniedException -> "keine Leseberechtigung"
            else -> e.message ?: e.toString()
        }
}
