package eu.domibus.core.certificate.revocation.crl;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.core.certificate.revocation.RevocationCheckUrlType;
import eu.domibus.test.common.PKIUtil;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Mock;
import mockit.MockUp;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;
import java.math.BigInteger;
import java.security.Security;
import java.security.cert.X509CRL;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CERTIFICATE_CRL_EXCLUDED_PROTOCOLS;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Created by Cosmin Baciu on 07-Jul-16.
 */
@ExtendWith(JMockitExtension.class)
public class CRLRevocationCheckStrategyTest {

    @Tested
    private CRLRevocationCheckStrategy crlRevocationCheckStrategy;

    @Injectable
    private CRLUtil crlUtil;

    @Injectable
    private DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    private X509CRL x509CRL;

    @Injectable
    private DomibusLocalCacheService domibusLocalCacheService;

    PKIUtil pkiUtil = new PKIUtil();

    @BeforeEach
    public void init() {
        Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
    }

    //    @Test
    public void testCreateCertificate() throws Exception {
        BigInteger serial = new BigInteger("0400000000011E44A5E404", 16);
        X509Certificate certificate = pkiUtil.createCertificate(serial, Arrays.asList("test.crl", "test1.crl"));
        System.out.println(certificate);
        FileUtils.writeByteArrayToFile(new File("c:\\work\\certificates_self_signed\\mycertificate.cer"), certificate.getEncoded());
    }

    //    @Test
    public void testGenerateCRL() throws Exception {
        X509CRL crl = pkiUtil.createCRL(Arrays.asList(new BigInteger[]{new BigInteger("0400000000011E44A5E405", 16), new BigInteger("0400000000011E44A5E404", 16)}));
        FileUtils.writeByteArrayToFile(new File("c:\\work\\certificates_self_signed\\mycrl.crl"), crl.getEncoded());
    }

    @Test
    public void testIsCertificateRevoked(@Injectable final X509Certificate certificate) throws Exception {
        BigInteger serial = new BigInteger("0400000000011E44A5E404", 16);
        final String crlUrl1 = "http://domain1.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1);

        //stubbing static method
        new MockUp<RevocationCheckUrlType>() {
            @Mock
            boolean isURLSupported(final String crlURL) {
                return true;
            }
        };

        new Expectations(crlRevocationCheckStrategy) {{
            crlUtil.getCrlDistributionPoints(certificate);
            returns(crlUrlList, crlUrlList);

            crlRevocationCheckStrategy.isCertificateRevoked(certificate, crlUrl1);
            returns(false, true);
        }};
        //certificate is valid
        boolean certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);

        //certificate is revoked
        certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate);
        assertTrue(certificateRevoked);
    }

    @Test
    public void testSupportedCrlDistributionPoints() {
        final String crlUrl1 = "ftp://domain1.crl";
        final String crlUrl2 = "http://domain2.crl";
        final String crlUrl3 = "file:///some/path/domain3.crl";
        final String crlUrl4 = "file:/some/path/domain4.crl";
        final String crlUrl5 = "file://some/path/domain5.crl";
        final List<String> crlDistributionPoints = Arrays.asList(crlUrl1, crlUrl2, crlUrl3, crlUrl4, crlUrl5);

        new Expectations(crlRevocationCheckStrategy) {{
            domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERTIFICATE_CRL_EXCLUDED_PROTOCOLS);
            result = Arrays.asList("ftp", "file");
        }};

        List<String> supportedCrlDistributionPoints = crlRevocationCheckStrategy.getSupportedRevocationAccessPoints(crlDistributionPoints);
        assertThat(supportedCrlDistributionPoints, contains(crlUrl2));
        assertThat(supportedCrlDistributionPoints, not(contains(crlUrl1, crlUrl3, crlUrl4, crlUrl5)));
    }


    @Test
    public void testIsCertificateRevokedWithNotSupportedCRLURLs(@Injectable final X509Certificate certificate) {
        final String crlUrl1 = "ldap2://domain1.crl";
        final String crlUrl2 = "ldap2://domain2.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);

        new Expectations(crlRevocationCheckStrategy) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;
        }};
        boolean certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);
    }

    @Test
    public void testIsCertificateRevokedWithAllProtocolsExcluded(@Injectable final X509Certificate certificate) {
        final String crlUrl1 = "ftp://domain1.crl"; // excluded
        final String crlUrl2 = "ldap2://domain2.crl"; // unknown
        final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);

        new Expectations(crlRevocationCheckStrategy) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;

            domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERTIFICATE_CRL_EXCLUDED_PROTOCOLS);
            result = Arrays.asList("ftp", "http");
        }};
        boolean certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);
    }

    @Test
    public void testIsCertificateRevokedWithEmptySupportedCrlDistributionPoints(@Injectable final X509Certificate certificate) {
        new Expectations(crlRevocationCheckStrategy) {{
            final String crlUrl1 = "http://domain1.crl"; // excluded
            final String crlUrl2 = "ldap://domain2.crl"; // excluded
            final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;
            crlRevocationCheckStrategy.getSupportedRevocationAccessPoints(crlUrlList);
            result = new ArrayList<>();
        }};
        //when
        boolean certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate);
        //then
        assertFalse(certificateRevoked, "No supported CRL distribution point found for certificate ");
    }

    @Test
    void testIsCertificateRevokedWithCRLNotDownloaded(@Injectable final X509Certificate certificate) {
        final String crlUrl1 = "ftp://domain1.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1);

        new Expectations(crlRevocationCheckStrategy) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;

            crlUtil.downloadCRL(crlUrl1, false);
            result = new DomibusCertificateRevocationCheckException();
        }};
        Assertions.assertThrows(DomibusCertificateRevocationCheckException.class, () -> crlRevocationCheckStrategy.isCertificateRevoked(certificate));
    }

    @Test
    public void testIsCertificateRevokedWithSomeProtocolsExcluded(@Injectable final X509Certificate certificate) throws Exception {
        final String crlUrl1 = "ftp://domain1.crl";
        final String crlUrl2 = "http://domain2.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);

        new Expectations(crlRevocationCheckStrategy) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;

            domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERTIFICATE_CRL_EXCLUDED_PROTOCOLS);
            result = Collections.singletonList("ftp");
        }};

        crlRevocationCheckStrategy.isCertificateRevoked(certificate);

        new Verifications() {{
            crlRevocationCheckStrategy.isCertificateRevoked(certificate, crlUrl1);
            times = 0;

            crlRevocationCheckStrategy.isCertificateRevoked(certificate, crlUrl2);
            times = 1;
        }};
    }

    @Test
    public void testIsCertificateRevokedWhenCertificateHasNoCRLURLs(@Injectable final X509Certificate certificate) throws Exception {
        final List<String> crlUrlList = new ArrayList<>();

        new Expectations(crlRevocationCheckStrategy) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;
        }};
        boolean certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);
    }

    @Test
    public void testIsCertificateRevokedWithCRLExtractedFromCertificate() throws Exception {
        final String crlUrlString = "file://test";
        final X509CRL x509CRL = pkiUtil.createCRL(Arrays.asList(new BigInteger[]{new BigInteger("0400000000011E44A5E405", 16), new BigInteger("0400000000011E44A5E404", 16)}));
        new Expectations() {{
            crlUtil.downloadCRL(crlUrlString, false);
            result = x509CRL;
        }};
        X509Certificate certificate = pkiUtil.createCertificate(new BigInteger("0400000000011E44A5E405", 16), null);
        boolean certificateRevoked = crlRevocationCheckStrategy.isCertificateRevoked(certificate, crlUrlString);
        assertTrue(certificateRevoked);
    }

    @Test
    public void resetCacheCrlProtocols() {

        crlRevocationCheckStrategy.resetAndClearCache();

        new Verifications() {{
            domibusLocalCacheService.clearCache(domibusLocalCacheService.CRL_BY_CERT);
        }};
    }

    @Test
    void testIsURLSupported() {
        new Expectations() {{
            domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERTIFICATE_CRL_EXCLUDED_PROTOCOLS);
            result = List.of("https");
        }};
        assertFalse(crlRevocationCheckStrategy.isURLSupported("https://some/url"));
        assertTrue(crlRevocationCheckStrategy.isURLSupported("http://some/url"));
    }
}
