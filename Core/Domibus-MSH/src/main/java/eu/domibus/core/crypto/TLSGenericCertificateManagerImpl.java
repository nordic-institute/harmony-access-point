package eu.domibus.core.crypto;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.core.certificate.TLSGenericTrustStorePersistenceInfoImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.security.KeyStore;

@Service
public class TLSGenericCertificateManagerImpl implements TLSGenericCertificateManager {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSGenericCertificateManagerImpl.class);

    public static final String TLS_GENERIC_CACHE = "tlsGenericCache";
    protected final CertificateService certificateService;
    protected final KeystorePersistenceService keystorePersistenceService;
    protected final DomainContextProvider domainContextProvider;
    protected final TLSGenericTrustStorePersistenceInfoImpl tlsGenericTrustStorePersistenceInfoImpl;

    public TLSGenericCertificateManagerImpl(CertificateService certificateService,
                                            KeystorePersistenceService keystorePersistenceService,
                                            DomainContextProvider domainContextProvider,
                                            TLSGenericTrustStorePersistenceInfoImpl tlsGenericTrustStorePersistenceInfoImpl) {
        this.certificateService = certificateService;
        this.keystorePersistenceService = keystorePersistenceService;
        this.domainContextProvider = domainContextProvider;
        this.tlsGenericTrustStorePersistenceInfoImpl = tlsGenericTrustStorePersistenceInfoImpl;
    }

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = TLS_GENERIC_CACHE, key = "#root.target.getCurrentDomainCode()")
    @Override
    public KeyStore getTLSGenericTruststore() {
        try {
            final String tlsTruststoreFileLocation = tlsGenericTrustStorePersistenceInfoImpl.getFileLocation();
            if (StringUtils.isBlank(tlsTruststoreFileLocation)) {
                LOG.debug("No  TLS Generic Truststore defined for domain [{}]", getCurrentDomainCode());
                return null;
            }
            LOG.debug("Getting the TLS Generic Truststore from location [{}] for domain [{}].", tlsTruststoreFileLocation, getCurrentDomainCode());
            return certificateService.getStore(tlsGenericTrustStorePersistenceInfoImpl);
        } catch (Exception ex) {
            LOG.debug("Could not load TLS Generic Truststore found for domain [{}]", getCurrentDomainCode(), ex);
            return null;
        }
    }

    // this method is used as a cache key and needs to be public
    public String getCurrentDomainCode() {
        Domain currentDomain = domainContextProvider.getCurrentDomain();
        return currentDomain != null ? currentDomain.getCode() : StringUtils.EMPTY;
    }
}
