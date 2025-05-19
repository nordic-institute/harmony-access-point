package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.test.common.PKIUtil;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.cert.ocsp.OCSPException;
import org.bouncycastle.operator.OperatorCreationException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.wildfly.common.Assert;

import java.io.IOException;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.Security;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * @author G. Maier
 * @since 5.2
 */
@ExtendWith(MockitoExtension.class)
public class OCSPRevocationCheckStrategyTest {

    private static final String RESOURCE_FILEPATH = "eu/domibus/core/security/certificate/revocation/ocsp/";

    @Mock
    private OCSPUtil ocspUtil;

    @Mock
    private TLSGenericCertificateManager genericCertificateManager;

    @Mock
    private DomibusPropertyProvider propertyProvider;

    private OCSPRevocationCheckStrategy ocspCheckStrategy;

    private static X509Certificate certificateNotRevoked;
    private static X509Certificate certificateRevoked;
    private static KeyStore keyStoreWithIssuerCertificate;

    @BeforeAll
    public static void init() throws CertificateException, IOException, KeyStoreException, NoSuchAlgorithmException {
        PKIUtil pkiUtil = new PKIUtil();
        Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
        certificateNotRevoked = pkiUtil.loadCertificate(RESOURCE_FILEPATH + "cert_not_revoked.crt");
        certificateRevoked = pkiUtil.loadCertificate(RESOURCE_FILEPATH + "cert_revoked.crt");
        keyStoreWithIssuerCertificate = pkiUtil.loadKeyStore(RESOURCE_FILEPATH + "tls_generic_truststore.jks", "test123".toCharArray());
    }

    @BeforeEach
    public void initTest() {
        ocspCheckStrategy = new OCSPRevocationCheckStrategy(ocspUtil, genericCertificateManager, propertyProvider);
    }

    @Test
    void testSupportedRevocationAccessPoints() {
        final String crlUrl1 = "ftp://domain1";
        final String crlUrl2 = "http://domain2";
        final String crlUrl3 = "file:///some/path/domain3";
        final List<String> crlDistributionPoints = Arrays.asList(crlUrl1, crlUrl2, crlUrl3);

        List<String> supportedCrlDistributionPoints = ocspCheckStrategy.getSupportedRevocationAccessPoints(crlDistributionPoints);

        assertThat(supportedCrlDistributionPoints, contains(crlUrl2));
        assertThat(supportedCrlDistributionPoints, not(contains(crlUrl1, crlUrl3)));
    }

    @Test
    void testFindIssuerCertificateWhenIssuerFound() {
        X509Certificate issuerCertificate = ocspCheckStrategy.findIssuerCertificate(certificateRevoked, keyStoreWithIssuerCertificate);

        assertThat(issuerCertificate, notNullValue());
        assertThat(issuerCertificate.getSubjectX500Principal().getName(), is(certificateRevoked.getIssuerX500Principal().getName()));
    }

    @Test
    void testFindIssuerCertificateWhenIssuerNotFound() throws KeyStoreException {
        KeyStore keystoreMock = mock(KeyStore.class);
        doReturn(Collections.emptyEnumeration()).when(keystoreMock).aliases();

        X509Certificate issuerCertificate = ocspCheckStrategy.findIssuerCertificate(certificateRevoked, keystoreMock);

        assertThat(issuerCertificate, nullValue());
    }

    @Test
    void testIsCertificateRevokedWhenEmptyAia() {
        X509Certificate certificateMock = mock(X509Certificate.class);
        doReturn(Collections.emptyList()).when(ocspUtil).getAIAExtensionAccessDescriptions(certificateMock);

        Assert.assertFalse(ocspCheckStrategy.isCertificateRevoked(certificateMock));
    }

    @Test
    void testIsCertificateRevokedWhenNotRevoked() throws OCSPException, CertificateEncodingException, IOException, NoSuchAlgorithmException, OperatorCreationException, KeyManagementException {
        AccessDescription accessDescription = mock(AccessDescription.class);
        doReturn(Collections.singletonList(accessDescription)).when(ocspUtil).getAIAExtensionAccessDescriptions(any());
        GeneralName generalName = mock(GeneralName.class);
        doReturn(generalName).when(accessDescription).getAccessLocation();
        ASN1Encodable asn1Encodable = mock(ASN1Encodable.class);
        doReturn(asn1Encodable).when(generalName).getName();
        doReturn("http://some/ca/domain").when(asn1Encodable).toString();
        doReturn(keyStoreWithIssuerCertificate).when(genericCertificateManager).getTLSGenericTruststore();
        doReturn(false).when(ocspUtil).isCertificateRevoked(any(X509Certificate.class), any(X509Certificate.class), anyString(), anyBoolean());

        boolean isRevoked = ocspCheckStrategy.isCertificateRevoked(certificateNotRevoked);

        Assert.assertFalse(isRevoked);
    }

    @Test
    void testIsCertificateRevokedWhenRevoked() throws OCSPException, CertificateEncodingException, IOException, NoSuchAlgorithmException, OperatorCreationException, KeyManagementException {
        AccessDescription accessDescription = mock(AccessDescription.class);
        doReturn(Collections.singletonList(accessDescription)).when(ocspUtil).getAIAExtensionAccessDescriptions(any());
        GeneralName generalName = mock(GeneralName.class);
        doReturn(generalName).when(accessDescription).getAccessLocation();
        ASN1Encodable asn1Encodable = mock(ASN1Encodable.class);
        doReturn(asn1Encodable).when(generalName).getName();
        doReturn("http://some/ca/domain").when(asn1Encodable).toString();
        doReturn(keyStoreWithIssuerCertificate).when(genericCertificateManager).getTLSGenericTruststore();
        doReturn(true).when(ocspUtil).isCertificateRevoked(any(X509Certificate.class), any(X509Certificate.class), anyString(), anyBoolean());

        boolean isRevoked = ocspCheckStrategy.isCertificateRevoked(certificateNotRevoked);

        Assert.assertTrue(isRevoked);
    }
}
