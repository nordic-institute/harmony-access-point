package eu.domibus.core.crypto;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

@Service
public class TLSCertificateManagerHelper {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSCertificateManagerHelper.class);

    protected final DomibusLocalCacheService domibusLocalCacheService;

    public TLSCertificateManagerHelper(DomibusLocalCacheService domibusLocalCacheService) {
        this.domibusLocalCacheService = domibusLocalCacheService;
    }

    @CacheEvict(value = TLSCertificateManagerImpl.TLS_CACHE, key = "#domainCode")
    public void resetCache(String domainCode) {
        LOG.trace("Evicting the TLS and dispatchClient caches.");
        this.domibusLocalCacheService.clearCache(DomibusLocalCacheService.DISPATCH_CLIENT);
    }
}
