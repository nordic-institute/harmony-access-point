package eu.domibus.core.certificate.crl;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.test.common.PKIUtil;
import mockit.*;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.not;

/**
 * Created by Cosmin Baciu on 07-Jul-16.
 */
@ExtendWith(JMockitExtension.class)
public class CRLServiceImplTest {

    @Tested
    private CRLServiceImpl crlService;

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
        new MockUp<CRLUrlType>() {
            @Mock
            boolean isURLSupported(final String crlURL) {
                return true;
            }
        };

        new Expectations(crlService) {{
            crlUtil.getCrlDistributionPoints(certificate);
            returns(crlUrlList, crlUrlList);

            crlService.isCertificateRevoked(certificate, crlUrl1);
            returns(false, true);
        }};
        //certificate is valid
        boolean certificateRevoked = crlService.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);

        //certificate is revoked
        certificateRevoked = crlService.isCertificateRevoked(certificate);
        assertTrue(certificateRevoked);
    }

    @Test
    public void testSupportedCrlDistributionPoints() {
        final String crlUrl1 = "ftp://domain1.crl";
        final String crlUrl2 = "http://domain2.crl";
        final String crlUrl3 = "file:///some/path/domain3.crl";
        final List<String> crlDistributionPoints = Arrays.asList(crlUrl1, crlUrl2, crlUrl3);

        new Expectations(crlService) {{
            domibusPropertyProvider.getProperty(CRLServiceImpl.CRL_EXCLUDED_PROTOCOLS);
            result = "ftp,file";
        }};

        List<String> supportedCrlDistributionPoints = crlService.getSupportedCrlDistributionPoints(crlDistributionPoints);
        assertThat(supportedCrlDistributionPoints, contains(crlUrl2));
        assertThat(supportedCrlDistributionPoints, not(contains(crlUrl1, crlUrl3)));
    }


    @Test
    public void testIsCertificateRevokedWithNotSupportedCRLURLs(@Injectable final X509Certificate certificate) {
        final String crlUrl1 = "ldap2://domain1.crl";
        final String crlUrl2 = "ldap2://domain2.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);

        new Expectations(crlService) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;
        }};
        boolean certificateRevoked = crlService.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);
    }

    @Test
    public void testIsCertificateRevokedWithAllProtocolsExcluded(@Injectable final X509Certificate certificate) {
        final String crlUrl1 = "ftp://domain1.crl"; // excluded
        final String crlUrl2 = "ldap2://domain2.crl"; // unknown
        final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);

        new Expectations(crlService) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;

            domibusPropertyProvider.getProperty(CRLServiceImpl.CRL_EXCLUDED_PROTOCOLS);
            returns("ftp", "http");
        }};
        boolean certificateRevoked = crlService.isCertificateRevoked(certificate);
        assertFalse(certificateRevoked);
    }

    @Test
    public void testIsCertificateRevokedWithEmptySupportedCrlDistributionPoints(@Injectable final X509Certificate certificate) {
        new Expectations(crlService) {{
            final String crlUrl1 = "http://domain1.crl"; // excluded
            final String crlUrl2 = "ldap://domain2.crl"; // excluded
            final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;
            crlService.getSupportedCrlDistributionPoints(crlUrlList);
            result = new ArrayList<>();
        }};
        //when
        boolean certificateRevoked = crlService.isCertificateRevoked(certificate);
        //then
        assertFalse(certificateRevoked, "No supported CRL distribution point found for certificate ");
    }

    @Test
    void testIsCertificateRevokedWithCRLNotDownloaded(@Injectable final X509Certificate certificate) {
        final String crlUrl1 = "ftp://domain1.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1);

        new Expectations(crlService) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;

            crlUtil.downloadCRL(crlUrl1, false);
            result = new DomibusCRLException();
        }};
        Assertions.assertThrows(DomibusCRLException.class, () -> crlService.isCertificateRevoked(certificate));
    }

    @Test
    public void testIsCertificateRevokedWithSomeProtocolsExcluded(@Injectable final X509Certificate certificate) throws Exception {
        final String crlUrl1 = "ftp://domain1.crl";
        final String crlUrl2 = "http://domain2.crl";
        final List<String> crlUrlList = Arrays.asList(crlUrl1, crlUrl2);

        new Expectations(crlService) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;

            domibusPropertyProvider.getProperty(CRLServiceImpl.CRL_EXCLUDED_PROTOCOLS);
            result = "ftp";
        }};

        crlService.isCertificateRevoked(certificate);

        new Verifications() {{
            crlService.isCertificateRevoked(certificate, crlUrl1);
            times = 0;

            crlService.isCertificateRevoked(certificate, crlUrl2);
            times = 1;
        }};
    }

    @Test
    public void testIsCertificateRevokedWhenCertificateHasNoCRLURLs(@Injectable final X509Certificate certificate) throws Exception {
        final List<String> crlUrlList = new ArrayList<>();

        new Expectations(crlService) {{
            crlUtil.getCrlDistributionPoints(certificate);
            result = crlUrlList;
        }};
        boolean certificateRevoked = crlService.isCertificateRevoked(certificate);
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
        boolean certificateRevoked = crlService.isCertificateRevoked(certificate, crlUrlString);
        assertTrue(certificateRevoked);
    }

    @Test
    public void resetCacheCrlProtocols() {

        crlService.resetCacheCrlProtocols();

        new Verifications() {{
            domibusLocalCacheService.clearCache(domibusLocalCacheService.CRL_BY_CERT);
        }};
    }
}
