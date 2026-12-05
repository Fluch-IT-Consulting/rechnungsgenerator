package de.fluchitconsulting.rechnungsgenerator.toolchain.signing

import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import org.bouncycastle.asn1.cms.CMSAttributes
import org.bouncycastle.asn1.ess.SigningCertificateV2
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.SignerInformation
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import java.io.ByteArrayInputStream
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readBytes

class PdfSignerTest : FunSpec({

    val dir = createTempDirectory("signieren")
    val unsigned = Path.of("src/test/resources/rechnung-a1b.pdf")

    fun signed(algorithm: String = "RSA"): Pair<SigningKey, ByteArray> {
        val key = TestKeys.open(TestKeys.file(dir.resolve("$algorithm.p12"), TestKeys.entry(algorithm = algorithm)))
        val target = dir.resolve("signiert-$algorithm.pdf")
        PdfSigner.sign(unsigned, key, target)
        return key to target.readBytes()
    }

    class Signed(
        val dictionary: PDSignature,
        val cms: CMSSignedData,
        val signer: SignerInformation,
    )

    fun read(bytes: ByteArray): Signed =
        Loader.loadPDF(bytes).use { document ->
            val dictionary = document.signatureDictionaries.single()
            // Als Stream: /Contents ist mit Nullen aufgefüllt, und aus einem Byte-Array lehnt BouncyCastle sie ab.
            val contents = ByteArrayInputStream(dictionary.getContents(bytes))
            val cms = CMSSignedData(CMSProcessableByteArray(dictionary.getSignedContent(bytes)), contents)
            Signed(dictionary, cms, cms.signerInfos.signers.single())
        }

    context("die Signatur ist über ihren Byte-Bereich gültig und trägt das Zertifikat des Schlüssels") {
        withData("RSA", "EC") { algorithm ->
            val (key, bytes) = signed(algorithm)
            val signature = read(bytes)

            val certificate = JcaX509CertificateHolder(key.certificate)
            signature.signer.verify(JcaSimpleSignerInfoVerifierBuilder().build(key.certificate)) shouldBe true
            signature.signer.sid.match(certificate) shouldBe true
            signature.cms.certificates
                .getMatches(null)
                .single() shouldBe certificate
        }
    }

    test("der Byte-Bereich deckt die ganze Datei außer der Signatur") {
        val (_, bytes) = signed()
        val (start, beforeContents, afterContents, rest) = read(bytes).dictionary.byteRange.toList()

        start shouldBe 0
        (afterContents + rest) shouldBe bytes.size
        // Dazwischen steht nur /Contents als Hex-Zeichenkette samt spitzer Klammern.
        bytes[beforeContents] shouldBe '<'.code.toByte()
        bytes[afterContents - 1] shouldBe '>'.code.toByte()
    }

    test("das unsignierte PDF steht unverändert am Anfang") {
        val original = unsigned.readBytes()
        val (_, bytes) = signed()

        bytes.size shouldBeGreaterThan original.size
        bytes.copyOf(original.size).contentEquals(original) shouldBe true
    }

    context("die Form ist PAdES B-B") {
        val (key, bytes) = signed()
        val signature = read(bytes)

        test("ETSI.CAdES.detached unter Adobe.PPKLite, ohne /Cert") {
            signature.dictionary.filter shouldBe "Adobe.PPKLite"
            signature.dictionary.subFilter shouldBe "ETSI.CAdES.detached"
            signature.dictionary.cosObject.containsKey(COSName.CERT) shouldBe false
            // Den behaupteten Zeitpunkt trägt /M, nicht die CMS-Struktur.
            signature.dictionary.signDate.shouldNotBeNull()
        }

        test("SHA-256") {
            signature.signer.digestAlgOID shouldBe NISTObjectIdentifiers.id_sha256.id
        }

        test("mit signing-certificate-v2 über das Zertifikat des Schlüssels") {
            val attribute = signature.signer.signedAttributes[PKCSObjectIdentifiers.id_aa_signingCertificateV2].shouldNotBeNull()
            val certId = SigningCertificateV2.getInstance(attribute.attrValues.getObjectAt(0)).certs.single()

            certId.hashAlgorithm.algorithm shouldBe NISTObjectIdentifiers.id_sha256
            certId.certHash.contentEquals(MessageDigest.getInstance("SHA-256").digest(key.certificate.encoded)) shouldBe true
            certId.issuerSerial.serial.value shouldBe key.certificate.serialNumber
        }

        // BouncyCastle setzt signing-time von sich aus, und pdfsig bemerkt es nicht.
        test("ohne signing-time") {
            signature.signer.signedAttributes[CMSAttributes.signingTime].shouldBeNull()
        }

        test("ohne Zeitstempel") {
            // Ein Zeitstempel nach RFC 3161 stünde als unsigniertes Attribut.
            signature.signer.unsignedAttributes.shouldBeNull()
        }

        test("unsichtbar") {
            Loader.loadPDF(bytes).use { document ->
                val widget =
                    document.signatureFields
                        .single()
                        .widgets
                        .single()
                widget.rectangle.width shouldBe 0f
                widget.rectangle.height shouldBe 0f
            }
        }
    }
})
