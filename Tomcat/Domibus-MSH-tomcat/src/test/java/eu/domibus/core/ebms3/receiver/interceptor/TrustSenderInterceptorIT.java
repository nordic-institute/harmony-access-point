package eu.domibus.core.ebms3.receiver.interceptor;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.core.certificate.CertificateTestUtils;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

public class TrustSenderInterceptorIT extends AbstractTomcatTestIT {

    @Autowired
    private TrustSenderInterceptor trustSenderInterceptor;

    @Test
    public void testGetCertificateAlias() throws CertificateException {
        // Load a test certificate from the truststore
        X509Certificate certificate = CertificateTestUtils.loadCertificateFromJKSFile(
                "keystores/gateway_truststore.jks", 
                "blue_gw", 
                "test123");

        // Test the getCertificateAlias method
        String alias = trustSenderInterceptor.getCertificateAlias(certificate);

        // Verify the result
        Assertions.assertNotNull(alias);
        Assertions.assertTrue(alias.contains("blue_gw") || certificate.getSubjectX500Principal().getName().equals(alias));
    }

    @Test
    public void testGetCertificateAliasWithInvalidCertificate() {
        // Test with a non-X509Certificate
        Assertions.assertThrows(CertificateException.class, () -> {
            trustSenderInterceptor.getCertificateAlias(new java.security.cert.Certificate("Invalid") {
                @Override
                public byte[] getEncoded() {
                    return new byte[0];
                }

                @Override
                public void verify(java.security.PublicKey key) {
                }

                @Override
                public void verify(java.security.PublicKey key, String sigProvider) {
                }

                @Override
                public String toString() {
                    return "Invalid Certificate";
                }

                @Override
                public java.security.PublicKey getPublicKey() {
                    return null;
                }
            });
        }, "Should throw CertificateException for non-X509Certificate");
    }

    @Test
    public void testGetAliasBasedOnCertificateChain() throws CertificateException {
        // Load a test certificate from the truststore
        X509Certificate certificate = CertificateTestUtils.loadCertificateFromJKSFile(
                "keystores/gateway_truststore.jks", 
                "blue_gw", 
                "test123");

        // Create a certificate chain with the loaded certificate
        List<Certificate> certificateChain = new ArrayList<>();
        certificateChain.add(certificate);

        // Test the getAliasBasedOnCertificateChain method
        String alias = trustSenderInterceptor.getAliasBasedOnCertificateChain(certificateChain);

        // Verify the result
        Assertions.assertNotNull(alias);
        Assertions.assertTrue(alias.contains("blue_gw") || certificate.getSubjectX500Principal().getName().equals(alias));
    }

    @Test
    public void testGetAliasBasedOnCertificateChainWithEmptyChain() {
        // Test with an empty certificate chain
        List<Certificate> emptyCertificateChain = new ArrayList<>();

        Assertions.assertThrows(CertificateException.class, () -> {
            trustSenderInterceptor.getAliasBasedOnCertificateChain(emptyCertificateChain);
        });
    }
}
