package de.fluchitconsulting.rechnungsgenerator.toolchain.signing

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.nio.file.Path
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.time.Duration
import java.time.Instant
import java.util.Date
import kotlin.io.path.outputStream

/** Schlüssel samt selbst ausgestelltem Zertifikat, erzeugt im Test: Im Repository liegt keiner (#706). */
object TestKeys {
    const val PASSWORD = "test-passwort"

    const val SUBJECT = "CN=Musterfirma GmbH, O=Musterfirma GmbH, C=DE"

    // Einmal je Art: Ein RSA-Schlüssel kostet in der Erzeugung spürbar, ein Zertifikat nicht.
    private val keyPairs = mutableMapOf<String, KeyPair>()

    private val signatureAlgorithms = mapOf("RSA" to "SHA256withRSA", "EC" to "SHA256withECDSA", "Ed25519" to "Ed25519")

    fun keyPair(algorithm: String): KeyPair =
        synchronized(keyPairs) {
            keyPairs.getOrPut(algorithm) {
                KeyPairGenerator
                    .getInstance(algorithm)
                    .apply {
                        if (algorithm == "RSA") {
                            initialize(2048)
                        } else if (algorithm == "EC") {
                            initialize(256)
                        }
                    }.generateKeyPair()
            }
        }

    fun entry(
        algorithm: String = "RSA",
        notBefore: Instant = Instant.now() - Duration.ofDays(1),
        notAfter: Instant = Instant.now() + Duration.ofDays(30),
        subject: String = SUBJECT,
    ): KeyStore.PrivateKeyEntry {
        val pair = keyPair(algorithm)
        val name = X500Name(subject)
        val holder =
            JcaX509v3CertificateBuilder(
                name,
                BigInteger.valueOf(notBefore.epochSecond),
                Date.from(notBefore),
                Date.from(notAfter),
                name,
                pair.public,
            ).build(JcaContentSignerBuilder(signatureAlgorithms.getValue(algorithm)).build(pair.private))
        val certificate: X509Certificate = JcaX509CertificateConverter().getCertificate(holder)
        return KeyStore.PrivateKeyEntry(pair.private, arrayOf(certificate))
    }

    /** Eine PKCS#12-Datei wie die von `keytool -genkeypair`: ein Passwort für Datei und Schlüssel. */
    fun file(
        file: Path,
        vararg keys: KeyStore.PrivateKeyEntry = arrayOf(entry()),
        trusted: List<X509Certificate> = emptyList(),
        password: String = PASSWORD,
    ): Path {
        val store = KeyStore.getInstance("PKCS12").apply { load(null, null) }
        keys.forEachIndexed {
            index,
            key,
            ->
            store.setKeyEntry("rechnung-$index", key.privateKey, password.toCharArray(), key.certificateChain)
        }
        trusted.forEachIndexed { index, certificate -> store.setCertificateEntry("vertraut-$index", certificate) }
        file.outputStream().use { store.store(it, password.toCharArray()) }
        return file
    }

    fun open(file: Path): SigningKey = SigningKey.open(file, PASSWORD.toCharArray())
}

val KeyStore.PrivateKeyEntry.x509: X509Certificate get() = certificate as X509Certificate
