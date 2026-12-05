package de.fluchitconsulting.rechnungsgenerator.toolchain.signing

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Path
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.time.Duration
import java.time.Instant
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

class SigningKeyTest : FunSpec({

    val dir = createTempDirectory("schluessel")

    fun file(
        name: String,
        vararg keys: KeyStore.PrivateKeyEntry = arrayOf(TestKeys.entry()),
        trusted: List<X509Certificate> = emptyList(),
    ): Path = TestKeys.file(dir.resolve(name), *keys, trusted = trusted)

    fun failure(
        file: Path,
        password: String = TestKeys.PASSWORD,
    ): String = shouldThrow<SigningKeyException> { SigningKey.open(file, password.toCharArray()) }.message!!

    test("eine Datei mit genau einem Schlüssel samt Zertifikat lässt sich öffnen") {
        val entry = TestKeys.entry()
        val key = TestKeys.open(file("ein-schluessel.p12", entry))

        key.certificate shouldBe entry.certificate
        key.selfIssued shouldBe true
        key.describe() shouldStartWith "CN=Musterfirma GmbH, O=Musterfirma GmbH, C=DE, gültig bis "
    }

    test("ein Zertifikat ohne Schlüssel neben dem Schlüssel zählt nicht") {
        val entry = TestKeys.entry()
        val other = TestKeys.entry(algorithm = "EC", subject = "CN=Andere Stelle")

        TestKeys.open(file("mit-vertrautem.p12", entry, trusted = listOf(other.x509))).certificate shouldBe entry.certificate
    }

    test("ein Zertifikat, das eine andere Stelle ausgestellt hat, ist nicht selbst ausgestellt") {
        val authority = TestKeys.entry(algorithm = "EC", subject = "CN=Muster-CA")

        TestKeys.open(file("ausgestellt.p12", TestKeys.entry(issuedBy = authority))).selfIssued shouldBe false
    }

    test("auch ein EC-Schlüssel lässt sich öffnen") {
        TestKeys.open(file("ec.p12", TestKeys.entry(algorithm = "EC"))).signatureAlgorithm shouldBe "SHA256withECDSA"
    }

    context("was vor dem Satz abbricht") {
        test("die Datei fehlt") {
            failure(dir.resolve("fehlt.p12")) shouldBe "Es gibt sie nicht."
        }

        test("das Passwort passt nicht") {
            failure(file("passwort.p12"), password = "falsch") shouldBe "Das Passwort passt nicht."
        }

        test("die Datei ist keine PKCS#12-Datei") {
            val text = dir.resolve("text.p12").also { it.writeText("kein Schlüssel") }

            failure(text) shouldStartWith "Sie ist keine lesbare PKCS#12-Datei"
        }

        test("die Datei enthält keinen Schlüssel") {
            val onlyCertificate = file("nur-zertifikat.p12", keys = emptyArray(), trusted = listOf(TestKeys.entry().x509))

            failure(onlyCertificate) shouldBe "Sie enthält keinen Schlüssel samt Zertifikat."
        }

        test("die Datei enthält mehr als einen Schlüssel") {
            val two = file("zwei.p12", TestKeys.entry(), TestKeys.entry(algorithm = "EC"))

            failure(two) shouldBe "Sie enthält 2 Schlüssel (rechnung-0, rechnung-1); erwartet ist genau einer."
        }

        test("das Zertifikat ist abgelaufen") {
            val expired = TestKeys.entry(notBefore = Instant.now() - Duration.ofDays(60), notAfter = Instant.now() - Duration.ofDays(1))

            failure(file("abgelaufen.p12", expired)) shouldStartWith "Ihr Zertifikat galt nur bis "
        }

        test("das Zertifikat gilt noch nicht") {
            val future = TestKeys.entry(notBefore = Instant.now() + Duration.ofDays(1), notAfter = Instant.now() + Duration.ofDays(60))

            failure(file("kuenftig.p12", future)) shouldStartWith "Ihr Zertifikat gilt erst ab "
        }

        test("der Schlüssel ist weder RSA noch EC") {
            failure(file("ed25519.p12", TestKeys.entry(algorithm = "Ed25519"))) shouldContain "signieren lässt sich mit RSA oder EC"
        }
    }
})
