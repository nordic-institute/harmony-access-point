package eu.domibus.core.certificate.provision;

import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator.CertificateProfile;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;

import javax.security.auth.x500.X500Principal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyCertificateGeneratorTest {

    private static final String IDENTITY_SUBJECT = "CN=org1_gw,O=MyOrg,C=FI";

    private static final String TLS_SUBJECT = "CN=node.example.org";

    private static final int DIGITAL_SIGNATURE = 0;

    private static final int KEY_ENCIPHERMENT = 2;

    private static final String SERVER_AUTHENTICATION = "1.3.6.1.5.5.7.3.1";

    private static final String CLIENT_AUTHENTICATION = "1.3.6.1.5.5.7.3.2";

    private static final String KEY_USAGE_EXTENSION = "2.5.29.15";

    private final KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();

    private X509Certificate identityCertificate() {
        return subjectCertificate(IDENTITY_SUBJECT);
    }

    private X509Certificate subjectCertificate(String distinguishedName) {
        return HarmonyCertificateGenerator.selfSignedCertificate(
                CertificateProfile.AS4_SIGNING, keyPair, distinguishedName, null);
    }

    private X509Certificate tlsCertificate(String subjectAlternativeName) {
        return HarmonyCertificateGenerator.selfSignedCertificate(
                CertificateProfile.TLS_ENDPOINT, keyPair, TLS_SUBJECT, subjectAlternativeName);
    }

    @Test
    void theKeyIsA3072BitRsaKey() {
        assertEquals("RSA", keyPair.getPrivate().getAlgorithm());
        assertEquals(3072, ((RSAPublicKey) keyPair.getPublic()).getModulus().bitLength());
    }

    @Test
    void bothProfilesAreSelfSignedEndEntityCertificatesSignedWithSha256() throws Exception {
        for (X509Certificate certificate : List.of(identityCertificate(), tlsCertificate("DNS:node.example.org"))) {
            assertEquals(certificate.getSubjectX500Principal(), certificate.getIssuerX500Principal());
            certificate.verify(keyPair.getPublic());
            assertEquals("SHA256withRSA", certificate.getSigAlgName());
            // -1 is the encoding of an absent basic-constraints CA flag: an end-entity certificate
            assertEquals(-1, certificate.getBasicConstraints());
        }
    }

    @Test
    void bothProfilesCarryASigningAndKeyEnciphermentUsageMarkedCritical() {
        for (X509Certificate certificate : List.of(identityCertificate(), tlsCertificate(null))) {
            boolean[] keyUsage = certificate.getKeyUsage();
            assertTrue(keyUsage[DIGITAL_SIGNATURE]);
            assertTrue(keyUsage[KEY_ENCIPHERMENT]);
            assertTrue(certificate.getCriticalExtensionOIDs().contains(KEY_USAGE_EXTENSION));
        }
    }

    /** An unrestricted certificate is the right shape for one a peer imports as a trust anchor. */
    @Test
    void theSigningProfileRestrictsNoExtendedKeyUsageAndCarriesNoAlternativeName() throws Exception {
        X509Certificate certificate = identityCertificate();

        assertNull(certificate.getExtendedKeyUsage());
        assertNull(certificate.getSubjectAlternativeNames());
    }

    /** RFC 2253 is the stable external rendering, not the equality algorithm. */
    @Test
    void theSubjectUsesTheJdkRfc2253Rendering() {
        X509Certificate certificate = identityCertificate();

        assertEquals(IDENTITY_SUBJECT, certificate.getSubjectX500Principal().getName());
        assertEquals(new X500Principal(IDENTITY_SUBJECT), certificate.getSubjectX500Principal());
    }

    @Test
    void equivalentJdkDistinguishedNameSpellingsProduceTheSamePrincipal() {
        X509Certificate written = subjectCertificate("CN=org1_gw+UID=0088:123,O=MyOrg,C=FI");
        X509Certificate spelled = subjectCertificate("uid=0088:123+cn=org1_gw, o=MyOrg, c=FI");

        assertEquals(written.getSubjectX500Principal(), spelled.getSubjectX500Principal());
    }

    @Test
    void reorderedRdnsRemainDifferentNames() {
        X509Certificate written = subjectCertificate("CN=org1_gw+UID=0088:123,O=MyOrg,C=FI");
        X509Certificate reordered = subjectCertificate("O=MyOrg,CN=org1_gw+UID=0088:123,C=FI");

        assertNotEquals(written.getSubjectX500Principal(), reordered.getSubjectX500Principal());
    }

    /** The TLS keystore also presents this node as a client on outbound two-way TLS. */
    @Test
    void theTlsProfileDeclaresServerAndClientAuthentication() throws Exception {
        List<String> extendedKeyUsage = tlsCertificate("DNS:node.example.org").getExtendedKeyUsage();

        assertEquals(List.of(SERVER_AUTHENTICATION, CLIENT_AUTHENTICATION), extendedKeyUsage);
    }

    @Test
    void aHostNameAlternativeNameTravelsAsADnsEntry() throws Exception {
        Collection<List<?>> alternativeNames = tlsCertificate("DNS:node.example.org").getSubjectAlternativeNames();

        assertEquals(1, alternativeNames.size());
        List<?> entry = alternativeNames.iterator().next();
        assertEquals(2, entry.get(0));
        assertEquals("node.example.org", entry.get(1));
    }

    /** A host-name check against an address literal only matches an IP entry, never a DNS one. */
    @Test
    void anAddressAlternativeNameTravelsAsAnIpEntry() throws Exception {
        Collection<List<?>> alternativeNames = tlsCertificate("IP:10.1.2.3").getSubjectAlternativeNames();

        List<?> entry = alternativeNames.iterator().next();
        assertEquals(7, entry.get(0));
        assertEquals("10.1.2.3", entry.get(1));
    }

    @Test
    void validityIsFiveYearsStartingOneDayBack() {
        X509Certificate certificate = identityCertificate();

        Instant notBefore = certificate.getNotBefore().toInstant();
        Instant notAfter = certificate.getNotAfter().toInstant();
        assertEquals(1, ChronoUnit.DAYS.between(notBefore, Instant.now()));
        assertEquals(Duration.ofDays(1826), Duration.between(notBefore, notAfter));
    }

    @Test
    void everySerialIsRandomAndCarriesTheFullDeclaredWidth() {
        X509Certificate one = identityCertificate();
        X509Certificate other = identityCertificate();

        assertEquals(128, one.getSerialNumber().bitLength());
        assertTrue(one.getSerialNumber().signum() > 0);
        assertFalse(one.getSerialNumber().equals(other.getSerialNumber()));
    }
}
