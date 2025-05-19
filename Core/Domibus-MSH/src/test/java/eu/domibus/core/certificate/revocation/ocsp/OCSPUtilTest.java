package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.api.util.HttpUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.PKIUtil;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.security.Security;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.List;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author G. Maier
 * @since 5.2
 */
@ExtendWith(MockitoExtension.class)
class OCSPUtilTest {
    private DomibusLogger LOG = DomibusLoggerFactory.getLogger(OCSPUtilTest.class);
    private static X509Certificate certificate;
    private static final String RESOURCE_FILEPATH = "eu/domibus/core/security/certificate/revocation/ocsp/";

    private OCSPUtil ocspUtil;

    @Mock
    private HttpUtil httpUtil;

    @BeforeAll
    public static void initAll() throws CertificateException, IOException {
        Security.addProvider(new BouncyCastleProvider());
        PKIUtil pkiUtil = new PKIUtil();
        certificate = pkiUtil.loadCertificate(RESOURCE_FILEPATH + "cert_not_revoked.crt");
    }

    @BeforeEach
    public void initTest() {
        ocspUtil = new OCSPUtil(httpUtil);
    }

    @Test
    void testGetAIAExtensionAccessDescriptions() {
        List<AccessDescription> result = ocspUtil.getAIAExtensionAccessDescriptions(certificate);

        assertNotNull(result);
        assertThat(result, hasSize(1));
        assertThat(result.get(0).getAccessLocation().getName().toString(), is("http://localhost:9080"));
    }

}