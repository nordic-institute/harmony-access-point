package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.core.certificate.revocation.CertificateRevocationCheckStrategy;
import eu.domibus.core.certificate.revocation.crl.DomibusCRLException;
import org.springframework.stereotype.Service;

import java.security.cert.X509Certificate;

/**
 * @author G. Maier
 * @since 5.2
 */
@Service(OCSPRevocationCheckStrategyImpl.OCSP_CERTIFICATE_REVOCATION_CHECK_SERVICE)
public class OCSPRevocationCheckStrategyImpl implements CertificateRevocationCheckStrategy {

    protected static final String OCSP_CERTIFICATE_REVOCATION_CHECK_SERVICE = "OCSP";

    @Override
    public boolean isCertificateRevoked(X509Certificate cert) throws DomibusCRLException {
        return false;
    }

    @Override
    public void resetAndClearCache() {

    }
}
