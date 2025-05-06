package eu.domibus.core.certificate.revocation;

import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.certificate.revocation.crl.DomibusCRLException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.springframework.stereotype.Service;

import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CERT_REVOCATION_CHECK_STRATEGIES;

/**
 * @author G. Maier
 * @since 5.2
 */

@Service
public class CertificateRevocationCheckService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateRevocationCheckService.class);
    private final Map<String, CertificateRevocationCheckStrategy> certificateRevocationCheckStrategies;
    private final DomibusPropertyProvider domibusPropertyProvider;

    public CertificateRevocationCheckService(Map<String, CertificateRevocationCheckStrategy> certificateRevocationCheckStrategies, DomibusPropertyProvider domibusPropertyProvider) {
        this.certificateRevocationCheckStrategies = certificateRevocationCheckStrategies;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    public boolean isCertificateValid(X509Certificate cert) throws DomibusCRLException {
        List<String> strategies = domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERT_REVOCATION_CHECK_STRATEGIES);
        if (CollectionUtils.isEmpty(strategies)) {
            LOG.info("The certificate revocation check is disabled");
            return true;
        }
        LOG.info("The certificate revocation strategies to check are set in the following order {}", certificateRevocationCheckStrategies);
        for (String strategyName : strategies) {
            CertificateRevocationCheckStrategy certificateRevocationChecker = certificateRevocationCheckStrategies.get(strategyName);
            if (certificateRevocationChecker == null) {
                throw new DomibusPropertyException(String.format("Invalid strategy name [%s] for checking certificate revocation. Possible strategies are %s", strategyName, certificateRevocationCheckStrategies.keySet()));
            }
            LOG.debug("Checking certificate revocation using [{}]", strategyName);
            try {
                return !certificateRevocationChecker.isCertificateRevoked(cert);
            } catch (DomibusCRLException e) {
                LOG.debug("Checking the certificate revocation using [{}] has failed. Attempting to check using the next strategy", certificateRevocationChecker, e);
            } catch (Exception e) {
                throw new DomibusCertificateException(e);
            }
        }
        throw new DomibusCertificateException("Could not successfully complete any of certificate revocation checks set " + certificateRevocationCheckStrategies);
    }
}
