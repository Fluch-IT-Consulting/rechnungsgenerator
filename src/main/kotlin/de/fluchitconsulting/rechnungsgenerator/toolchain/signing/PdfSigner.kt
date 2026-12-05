package de.fluchitconsulting.rechnungsgenerator.toolchain.signing

import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import org.bouncycastle.asn1.ASN1Encoding
import org.bouncycastle.asn1.DERSet
import org.bouncycastle.asn1.cms.Attribute
import org.bouncycastle.asn1.cms.AttributeTable
import org.bouncycastle.asn1.cms.CMSAttributes
import org.bouncycastle.asn1.ess.ESSCertIDv2
import org.bouncycastle.asn1.ess.SigningCertificateV2
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.IssuerSerial
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import org.bouncycastle.cms.CMSAttributeTableGenerator
import org.bouncycastle.cms.CMSException
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.DefaultSignedAttributeTableGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.operator.OperatorCreationException
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.io.IOException
import java.nio.file.Path
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Calendar
import kotlin.io.path.outputStream

/**
 * Hängt an ein fertiges PDF eine unsichtbare Signatur als inkrementelles Update, im PAdES-Basisprofil B-B mit
 * SHA-256 und ohne Zeitstempel (#706). Das PDF davor bleibt Byte für Byte; ob das Ergebnis PDF/A ist, prüft der Aufrufer.
 */
object PdfSigner {
    fun sign(
        unsigned: Path,
        key: SigningKey,
        signed: Path,
    ) {
        try {
            Loader.loadPDF(unsigned.toFile()).use { document ->
                document.addSignature(
                    PDSignature().apply {
                        setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                        setSubFilter(PDSignature.SUBFILTER_ETSI_CADES_DETACHED)
                        // Der Zeitpunkt steht nur hier in /M; in der CMS-Struktur verbietet ihn B-B (EN 319 142-1).
                        signDate = Calendar.getInstance()
                    },
                )
                signed.outputStream().use { output ->
                    val external = document.saveIncrementalForExternalSigning(output)
                    external.setSignature(cms(external.content.readAllBytes(), key))
                }
            }
        } catch (e: IOException) {
            throw cannotSign(unsigned, e)
        } catch (e: CMSException) {
            throw cannotSign(unsigned, e)
        } catch (e: OperatorCreationException) {
            throw cannotSign(unsigned, e)
        }
    }

    private fun cms(
        content: ByteArray,
        key: SigningKey,
    ): ByteArray {
        val signer = JcaContentSignerBuilder(key.signatureAlgorithm).build(key.privateKey)
        val signerInfo =
            JcaSignerInfoGeneratorBuilder(JcaDigestCalculatorProviderBuilder().build())
                .setSignedAttributeGenerator(PadesSignedAttributes(key.certificate))
                .build(signer, key.certificate)
        val generator =
            CMSSignedDataGenerator().apply {
                addSignerInfoGenerator(signerInfo)
                addCertificates(JcaCertStore(key.chain))
            }
        return generator.generate(CMSProcessableByteArray(content), false).getEncoded(ASN1Encoding.DER)
    }

    private fun cannotSign(
        unsigned: Path,
        e: Exception,
    ) = ToolchainException("Das PDF $unsigned ließ sich nicht signieren: ${e.message}", e)
}

/** Die signierten Attribute von B-B: die von BouncyCastle samt signing-certificate-v2, ohne signing-time. */
private class PadesSignedAttributes(
    certificate: X509Certificate,
) : CMSAttributeTableGenerator {
    private val standard = DefaultSignedAttributeTableGenerator(AttributeTable(signingCertificateV2(certificate)))

    // BouncyCastle setzt signing-time von sich aus, und pdfsig bemerkt es nicht.
    override fun getAttributes(parameters: MutableMap<Any?, Any?>?): AttributeTable =
        standard.getAttributes(parameters).remove(CMSAttributes.signingTime)

    private companion object {
        // Ohne Angabe des Algorithmus: SHA-256 ist die Vorgabe von ESSCertIDv2.
        fun signingCertificateV2(certificate: X509Certificate): Attribute {
            val hash = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            val issuer = IssuerSerial(GeneralNames(GeneralName(JcaX509CertificateHolder(certificate).issuer)), certificate.serialNumber)
            return Attribute(PKCSObjectIdentifiers.id_aa_signingCertificateV2, DERSet(SigningCertificateV2(ESSCertIDv2(hash, issuer))))
        }
    }
}
