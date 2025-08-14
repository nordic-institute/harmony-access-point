package eu.domibus.ext.services;

import eu.domibus.ext.exceptions.CacheExtServiceException;

import java.util.List;
import java.util.Map;

/**
 * @author Soumya Chandran
 * @since 5.0
 */
public interface CacheExtService {

    void evictCaches() throws CacheExtServiceException;

    void evictCache(String name) throws CacheExtServiceException;

    void evict2LCaches() throws CacheExtServiceException;

    void evict(String cacheName, String propertyName);

    List<String> getCacheNames();

    boolean containsCacheForKey(String key, String cacheName);

    Object getEntryFromCache(String cacheName, String key);

    void addEntryInCache(String cacheName, String key, Object value);

    Map<String, Object> getEntriesFromCache(String cacheName);
}
