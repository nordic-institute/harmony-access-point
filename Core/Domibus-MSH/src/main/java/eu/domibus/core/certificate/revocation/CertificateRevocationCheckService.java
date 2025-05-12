package eu.domibus.core.certificate.revocation;

import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.springframework.stereotype.Service;

import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CERT_REVOCATION_CHECK_STRATEGIES;

/**
 * @author G. Maier
 * @since 5.2
 */

@Service
public class CertificateRevocationCheckService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateRevocationCheckService.class);
    private final Map<String, AbstractCertificateRevocationCheckStrategy> certificateRevocationCheckStrategies;
    private final DomibusPropertyProvider domibusPropertyProvider;

    public CertificateRevocationCheckService(Map<String, AbstractCertificateRevocationCheckStrategy> certificateRevocationCheckStrategies, DomibusPropertyProvider domibusPropertyProvider) {
        this.certificateRevocationCheckStrategies = certificateRevocationCheckStrategies;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    public boolean isCertificateValid(X509Certificate cert) throws DomibusCertificateRevocationCheckException {
        List<AbstractCertificateRevocationCheckStrategy> enabledCheckStrategies = getCertificateRevocationCheckStrategies();

        for (AbstractCertificateRevocationCheckStrategy certificateRevocationChecker : enabledCheckStrategies) {
            String implementationName = certificateRevocationChecker.getClass().getName();
            LOG.debug("Checking certificate revocation using [{}]", implementationName);
            try {
                return !certificateRevocationChecker.isCertificateRevoked(cert);
            } catch (DomibusCertificateRevocationCheckException e) {
                LOG.debug("Checking the certificate revocation using [{}] has failed. Attempting to check using the next strategy", implementationName, e);
            } catch (Exception e) {
                throw new DomibusCertificateException(e);
            }
        }
        throw new DomibusCertificateException("Could not successfully complete any of certificate revocation checks set");
    }

    private List<AbstractCertificateRevocationCheckStrategy> getCertificateRevocationCheckStrategies() {
        List<String> strategies = domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERT_REVOCATION_CHECK_STRATEGIES);
        if (CollectionUtils.isEmpty(strategies)) {
            LOG.debug("The certificate revocation check is disabled");
            return Collections.emptyList();
        }
        LOG.debug("The certificate revocation strategies to check are set in the following order {}", certificateRevocationCheckStrategies);
        return strategies.stream()
                .map(strategyName -> {
                    AbstractCertificateRevocationCheckStrategy certificateRevocationChecker = certificateRevocationCheckStrategies.get(strategyName);
                    if (certificateRevocationChecker == null) {
                        throw new DomibusPropertyException(String.format("Invalid strategy name [%s] for checking certificate revocation. Possible strategies are %s", strategyName, certificateRevocationCheckStrategies.keySet()));
                    }
                    return certificateRevocationChecker;
                })
                .collect(Collectors.toList());
    }
}
