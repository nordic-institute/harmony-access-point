package eu.domibus.core.certificate.provision;

import eu.domibus.api.pki.DomibusCertificateException;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import javax.security.auth.x500.X500Principal;

/**
 * The self-signed material the node generates for itself when an operator brought none, and the
 * single home of the profile it is generated with.
 *
 * <p>The profile is uniform across the two groups except for the extensions that state what the
 * certificate is for: the AS4 signing certificate carries no extended key usage, which under
 * RFC 5280 means unrestricted and is the right answer for a certificate a peer imports directly as
 * a trust anchor, while the TLS certificate declares both server and client authentication because
 * the same keystore also presents this node as a client on outbound two-way TLS.
 *
 * <p>Validity is five years for both, chosen against the failure that actually happens on
 * self-signed material: an installation nobody revisits until its certificate expires. The start
 * is backdated one day so a node whose clock runs behind its peers is not refused for a
 * certificate that is not valid yet.
 *
 * <p>The subject is parsed by the JDK, the way keytool parses a {@code -dname}. Its RDN sequence
 * becomes part of the X.500 name. The JDK's RFC 2253 output is the stable external rendering,
 * while principal equality decides whether spellings name the same subject.
 */
public final class HarmonyCertificateGenerator {

    /** Which of the two profiles a generated certificate takes. */
    public enum CertificateProfile {
        AS4_SIGNING,
        TLS_ENDPOINT
    }

    private static final String KEY_ALGORITHM = "RSA";

    private static final int KEY_SIZE = 3072;

    private static final String SIGNATURE_ALGORITHM = "SHA256withRSA";

    private static final int SERIAL_BITS = 128;

    private static final Duration BACKDATE = Duration.ofDays(1);

    private static final Duration VALIDITY = Duration.ofDays(1826);

    private static final SecureRandom RANDOM = new SecureRandom();

    private HarmonyCertificateGenerator() {
    }

    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance(KEY_ALGORITHM);
            keyPairGenerator.initialize(KEY_SIZE, RANDOM);
            return keyPairGenerator.generateKeyPair();
        } catch (GeneralSecurityException keyFailure) {
            throw new DomibusCertificateException("Could not generate a " + KEY_SIZE + " bit "
                    + KEY_ALGORITHM + " key pair", keyFailure);
        }
    }

    /**
     * A self-signed certificate over the given key pair.
     *
     * @param subjectAlternativeName the DNS name or IP address the endpoint answers on, in the
     *                               {@code DNS:host} or {@code IP:address} form, or null for a
     *                               certificate that is not presented against a host name
     */
    public static X509Certificate selfSignedCertificate(CertificateProfile profile, KeyPair keyPair,
                                                        String distinguishedName, String subjectAlternativeName) {
        if (profile == CertificateProfile.AS4_SIGNING && subjectAlternativeName != null
                && !subjectAlternativeName.isBlank()) {
            throw new DomibusCertificateException("The AS4 signing profile carries no subject alternative name:"
                    + " a certificate a peer imports directly as a trust anchor is not presented against a host.");
        }
        Instant notBefore = Instant.now().minus(BACKDATE);
        X500Principal subject = new X500Principal(distinguishedName);
        try {
            JcaX509v3CertificateBuilder certificate = new JcaX509v3CertificateBuilder(subject, serialNumber(),
                    Date.from(notBefore), Date.from(notBefore.plus(VALIDITY)), subject, keyPair.getPublic());
            certificate.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            certificate.addExtension(Extension.keyUsage, true,
                    new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyEncipherment));
            certificate.addExtension(Extension.subjectKeyIdentifier, false,
                    new JcaX509ExtensionUtils().createSubjectKeyIdentifier(keyPair.getPublic()));
            if (profile == CertificateProfile.TLS_ENDPOINT) {
                certificate.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(
                        new KeyPurposeId[]{KeyPurposeId.id_kp_serverAuth, KeyPurposeId.id_kp_clientAuth}));
            }
            if (subjectAlternativeName != null && !subjectAlternativeName.isBlank()) {
                certificate.addExtension(Extension.subjectAlternativeName, false,
                        new GeneralNames(generalName(subjectAlternativeName)));
            }
            return new JcaX509CertificateConverter().getCertificate(certificate.build(
                    new JcaContentSignerBuilder(SIGNATURE_ALGORITHM).build(keyPair.getPrivate())));
        } catch (Exception certificateFailure) {
            throw new DomibusCertificateException(
                    "Could not generate the self-signed certificate for [" + distinguishedName + "]",
                    certificateFailure);
        }
    }

    /**
     * The subject alternative name in the {@code DNS:} or {@code IP:} form the certificate
     * variables use. An address literal has to travel as an IP entry: a host-name check against a
     * numeric name never matches a DNS entry.
     */
    private static GeneralName generalName(String subjectAlternativeName) {
        String[] typeAndValue = subjectAlternativeName.split(":", 2);
        if (typeAndValue.length == 2 && "IP".equalsIgnoreCase(typeAndValue[0])) {
            return new GeneralName(GeneralName.iPAddress, typeAndValue[1]);
        }
        String host = typeAndValue.length == 2 ? typeAndValue[1] : typeAndValue[0];
        return new GeneralName(GeneralName.dNSName, host);
    }

    /** A positive serial with the full width set, so it never carries less entropy than declared. */
    private static BigInteger serialNumber() {
        return new BigInteger(SERIAL_BITS - 1, RANDOM).setBit(SERIAL_BITS - 1);
    }
}
