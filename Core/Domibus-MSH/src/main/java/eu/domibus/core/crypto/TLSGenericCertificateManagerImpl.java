package eu.domibus.core.crypto;

import eu.domibus.api.crypto.NoKeyStoreContentInformationException;
import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.tika.utils.StringUtils;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import java.security.KeyStore;

@Service
public class TLSGenericCertificateManagerImpl implements TLSGenericCertificateManager {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSGenericCertificateManagerImpl.class);

    public static final String TLS_GENERIC_CACHE = "tlsGenericCache";

    private final CertificateService certificateService;
    private final KeystorePersistenceService keystorePersistenceService;
    private final DomainContextProvider domainContextProvider;

    public TLSGenericCertificateManagerImpl(CertificateService certificateService,
                                            KeystorePersistenceService keystorePersistenceService, DomainContextProvider domainContextProvider) {
        this.certificateService = certificateService;
        this.keystorePersistenceService = keystorePersistenceService;
        this.domainContextProvider = domainContextProvider;
    }

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = TLS_GENERIC_CACHE, key = "#root.target.getCurrentDomainCode()")
    @Override
    public KeyStore getTLSGenericTruststore() {
        LOG.debug("Loading the TLS Generic Truststore for domain [{}]", getCurrentDomainCode());
        try {
            return certificateService.getStore(keystorePersistenceService.getTLSGenericTrustStorePersistenceInfo());
        } catch (NoKeyStoreContentInformationException ex) {
            LOG.debug("No TLS Generic Truststore found for domain [{}]", getCurrentDomainCode(), ex);
            return null;
        }
    }

    // this method is used as a cache key and needs to be public
    public String getCurrentDomainCode() {
        Domain currentDomain = domainContextProvider.getCurrentDomain();
        return currentDomain != null ? currentDomain.getCode() : StringUtils.EMPTY;
    }
}
