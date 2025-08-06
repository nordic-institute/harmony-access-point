package eu.domibus.ext.delegate.services.cache;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.ext.exceptions.CacheExtServiceException;
import eu.domibus.ext.services.CacheExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Delegate external Cache service to core
 *
 * @author Soumya Chandran
 * @since 5.0
 */
@Service
public class CacheServiceDelegate implements CacheExtService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CacheServiceDelegate.class);

    protected DomibusLocalCacheService cacheService;

    public CacheServiceDelegate(DomibusLocalCacheService cacheService) {
        this.cacheService = cacheService;
    }

    @Override
    public void evictCaches() throws CacheExtServiceException {
        LOG.info("Clearing all caches via external API call");
        cacheService.clearAllCaches(true);
    }

    @Override
    public void evictCache(String name) throws CacheExtServiceException {
        LOG.info("Clearing cache [{}] via external API call", name);
        cacheService.clearCache(name);
    }

    @Override
    public void evict2LCaches() throws CacheExtServiceException {
        LOG.info("Clearing second level caches via external API call");
        cacheService.clear2LCCaches(true);
    }

    @Override
    public void evict(String cacheName, String propertyName) {
        LOG.info("Evicting property [{}] from cache [{}] via external API call", propertyName, cacheName);
        cacheService.evict(cacheName, propertyName);
    }

    @Override
    public List<String> getCacheNames() {
        LOG.info("Retrieving cache names via external API call");
        return cacheService.getCacheNames();
    }

    @Override
    public boolean containsCacheForKey(String key, String cacheName) {
        LOG.info("Checking if cache [{}] contains key [{}] via external API call", cacheName, key);
        return cacheService.containsCacheForKey(key, cacheName);
    }

    @Override
    public Object getEntryFromCache(String cacheName, String key) {
        //TODO mask value in case it's a password or sensitive information
        LOG.info("Retrieving entry for key [{}] from cache [{}] via external API call", key, cacheName);
        return cacheService.getEntryFromCache(cacheName, key);
    }

    @Override
    public void addEntryInCache(String cacheName, String key, Object value) {
        LOG.info("Adding entry with key [{}] and value [{}] to cache [{}] via external API call", key, value, cacheName);
        cacheService.addEntryInCache(cacheName, key, value);
    }

    @Override
    public Map<String, Object> getEntriesFromCache(String cacheName) {
        //TODO mask value in case it's a password or sensitive information
        LOG.info("Retrieving all entries from cache [{}] via external API call", cacheName);
        return cacheService.getEntriesFromCache(cacheName);
    }
}
