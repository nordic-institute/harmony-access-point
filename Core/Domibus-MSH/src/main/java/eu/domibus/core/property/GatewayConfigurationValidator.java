package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.DomainsAware;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.core.util.WarningUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.security.KeyStore;
import java.security.KeyStoreException;
import java.util.List;

/**
 * Created by idragusa on 4/14/16.
 */
@Component
public class GatewayConfigurationValidator implements DomainsAware {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(GatewayConfigurationValidator.class);

    private static final String BLUE_GW_ALIAS = "blue_gw";

    @Autowired
    private SecurityProfileProvider securityProfileProvider;

    @Autowired
    protected DomainService domainService;

    @Autowired
    protected MultiDomainCryptoService multiDomainCertificateProvider;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    public void validateConfiguration() {
        LOG.info("Checking Domibus configuration");
        validateCertificates();
        LOG.info("Finished checking Domibus configuration");
    }

    @Override
    public void onDomainAdded(final Domain domain) {
        validateCerts(domain);
    }

    @Override
    public void onDomainRemoved(Domain domain) {
    }

    public void validateCertificates() {
        final List<Domain> domains = domainService.getDomains();
        validateCertificates(domains);
    }

    private void validateCertificates(List<Domain> domains) {
        LOG.info("Started checking gateway configuration.");

        for (Domain domain : domains) {
            domainContextProvider.setCurrentDomain(domain);
            try {
                validateCerts(domain);
            } finally {
                domainContextProvider.clearCurrentDomain();
            }
        }

        LOG.info("Finished checking gateway configuration.");
    }

    private void validateCerts(Domain domain) {
        KeyStore trustStore = null;
        try {
            trustStore = multiDomainCertificateProvider.getTrustStore(domain);
        } catch (Exception e) {
            LOG.warn("Failed to load certificates for domain [{}]! : [{}]", domain.getCode(), e.getMessage(), e);
            warnOutput(domain, "CERTIFICATES ARE NOT CONFIGURED PROPERLY - NOT FOR PRODUCTION USAGE");
        }
        if (trustStore == null) {
            LOG.warn("Failed to load certificates for domain [{}]", domain.getCode());
            return;
        }

        try {
            if (trustStore.containsAlias(BLUE_GW_ALIAS)) {
                warnOutput(domain, "SAMPLE CERTIFICATES ARE BEING USED - NOT FOR PRODUCTION USAGE");
            }
        } catch (KeyStoreException e) {
            LOG.warn("Failed to load certificates! " + e.getMessage(), e);
            warnOutput(domain, "CERTIFICATES ARE NOT CONFIGURED PROPERLY - NOT FOR PRODUCTION USAGE");
        }

        KeyStore keyStore = null;
        try {
            keyStore = multiDomainCertificateProvider.getKeyStore(domain);
        } catch (Exception e) {
            LOG.warn("Failed to load certificates for domain [{}]! : [{}]", domain.getCode(), e.getMessage(), e);
            warnOutput(domain, "CERTIFICATES ARE NOT CONFIGURED PROPERLY");
        }
        if (keyStore == null) {
            LOG.warn("Failed to load certificates for domain [{}]", domain.getCode());
            return;
        }

        final List<SecurityProfileConfiguration> securityProfileConfigurations = securityProfileProvider.getSecurityProfileConfigurations(domain);
        for (SecurityProfileConfiguration securityProfileConfiguration : securityProfileConfigurations) {
            if (securityProfileConfiguration.isSignatureEnabled()) {
                final String signaturePrivateKeyAlias = securityProfileConfiguration.getSignaturePrivateKeyAlias();
                validateAlias(signaturePrivateKeyAlias, keyStore, domain);
            }
            if (securityProfileConfiguration.isEncryptionEnabled()) {
                final String decryptionPrivateKeyAlias = securityProfileConfiguration.getEncryptionPrivateKeyAlias();
                validateAlias(decryptionPrivateKeyAlias, keyStore, domain);
            }
        }
    }

    private void validateAlias(String certificateAlias, KeyStore keyStore, Domain domain) {
        try {
            if (keyStore.containsAlias(certificateAlias)) {
                debugOutput(domain, "CERTIFICATE WITH THE FOLLOWING ALIAS WAS FOUND: " + certificateAlias);
            }
        } catch (KeyStoreException e) {
            LOG.warn("Failed to load certificate with alias: [{}] for domain [{}]! : [{}]", certificateAlias, domain.getCode(), e.getMessage(), e);
        }
    }

    private void warnOutput(Domain domain, String message) {
        LOG.warn(WarningUtil.warnOutput("Domain [" + domain.getCode() + "]:" + message));
    }

    private void debugOutput(Domain domain, String message) {
        LOG.debug(WarningUtil.warnOutput("Domain [" + domain.getCode() + "]:" + message));
    }

}
