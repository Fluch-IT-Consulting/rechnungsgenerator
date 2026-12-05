package de.fluchitconsulting.rechnungsgenerator.toolchain.signing

import java.io.IOException
import java.nio.file.Path
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.PrivateKey
import java.security.UnrecoverableKeyException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.X509Certificate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import javax.security.auth.x500.X500Principal
import kotlin.io.path.inputStream

/** Warum sich ein Schlüssel nicht öffnen lässt, als Satz über die Datei. Wer sie nennt, sagt der Aufrufer. */
class SigningKeyException(message: String) : Exception(message)

/** Ein privater Schlüssel samt Zertifikat aus einer PKCS#12-Datei, geprüft auf alles, woran das Signieren scheiterte. */
class SigningKey private constructor(
    internal val privateKey: PrivateKey,
    internal val chain: List<X509Certificate>,
) {
    val certificate: X509Certificate get() = chain.first()

    /** Ein Reader kann dann die Identität nicht bestätigen, nur dass das Dokument unverändert ist. */
    val selfIssued: Boolean get() = certificate.subjectX500Principal == certificate.issuerX500Principal

    internal val signatureAlgorithm: String get() = SIGNATURE_ALGORITHMS.getValue(privateKey.algorithm)

    /** Wem das Zertifikat gehört und bis wann es gilt. */
    fun describe(): String = "${certificate.subjectX500Principal.getName(
        X500Principal.RFC1779,
    )}, gültig bis ${dateOf(certificate.notAfter)}"

    companion object {
        private val SIGNATURE_ALGORITHMS = mapOf("RSA" to "SHA256withRSA", "EC" to "SHA256withECDSA")

        private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.systemDefault())

        /** Alles, was hier scheitert, soll vor dem Satz scheitern: Wirft [SigningKeyException]. */
        fun open(
            file: Path,
            password: CharArray,
            at: Instant = Instant.now(),
        ): SigningKey {
            val store = load(file, password)
            val alias = singleKeyIn(store)
            val key =
                try {
                    store.getKey(alias, password) as PrivateKey
                } catch (_: UnrecoverableKeyException) {
                    throw SigningKeyException("Das Passwort passt nicht zum Schlüssel $alias.")
                }
            if (key.algorithm !in SIGNATURE_ALGORITHMS) {
                val supported = SIGNATURE_ALGORITHMS.keys.joinToString(" oder ")
                throw SigningKeyException("Ihr Schlüssel ist ein ${key.algorithm}-Schlüssel; signieren lässt sich mit $supported.")
            }
            val chain = store.getCertificateChain(alias).map { it as X509Certificate }
            checkValidity(chain.first(), at)
            return SigningKey(key, chain)
        }

        private fun load(
            file: Path,
            password: CharArray,
        ): KeyStore {
            val store = KeyStore.getInstance("PKCS12")
            try {
                file.inputStream().use { store.load(it, password) }
            } catch (e: IOException) {
                throw SigningKeyException(reasonFor(e))
            } catch (e: GeneralSecurityException) {
                throw SigningKeyException("Sie ist keine lesbare PKCS#12-Datei: ${e.message}.")
            }
            return store
        }

        private fun reasonFor(e: IOException): String =
            when {
                // Die vollen Namen, weil kotlin.io gleichnamige Ausnahmen mitbringt.
                e is java.nio.file.NoSuchFileException -> "Es gibt sie nicht."
                e is java.nio.file.AccessDeniedException -> "Sie lässt sich nicht lesen: keine Leseberechtigung."
                // So meldet der PKCS#12-Leser des JDK ein falsches Passwort.
                e.cause is UnrecoverableKeyException -> "Das Passwort passt nicht."
                else -> "Sie ist keine lesbare PKCS#12-Datei: ${e.message}."
            }

        // Nur Einträge mit privatem Schlüssel: Ein Zertifikat ohne Schlüssel kann nicht signieren.
        private fun singleKeyIn(store: KeyStore): String {
            val aliases = store.aliases().toList().filter { store.entryInstanceOf(it, KeyStore.PrivateKeyEntry::class.java) }
            return when (aliases.size) {
                0 -> throw SigningKeyException("Sie enthält keinen Schlüssel samt Zertifikat.")
                1 -> aliases.single()
                else -> throw SigningKeyException(
                    "Sie enthält ${aliases.size} Schlüssel (${aliases.sorted().joinToString()}); erwartet ist genau einer.",
                )
            }
        }

        private fun checkValidity(
            certificate: X509Certificate,
            at: Instant,
        ) {
            try {
                certificate.checkValidity(Date.from(at))
            } catch (_: CertificateExpiredException) {
                throw SigningKeyException("Ihr Zertifikat galt nur bis ${dateOf(certificate.notAfter)}.")
            } catch (_: CertificateNotYetValidException) {
                throw SigningKeyException("Ihr Zertifikat gilt erst ab ${dateOf(certificate.notBefore)}.")
            }
        }

        private fun dateOf(date: Date): String = DATE.format(date.toInstant())
    }
}
