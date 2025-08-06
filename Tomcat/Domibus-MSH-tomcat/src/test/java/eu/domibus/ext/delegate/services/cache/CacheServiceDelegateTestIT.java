package eu.domibus.ext.delegate.services.cache;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.ext.services.CacheExtService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

import java.util.List;
import java.util.Map;

public class CacheServiceDelegateTestIT extends AbstractTomcatTestIT {

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private CacheExtService cacheServiceDelegate;

    @Test
    public void evictCaches() {
        cacheServiceDelegate.addEntryInCache("domibusProperties", "DomibusKey1", "DomibusValue1");
        Assertions.assertNotNull(cacheServiceDelegate.getEntryFromCache("domibusProperties", "DomibusKey1"));

        cacheServiceDelegate.evictCaches();

        Assertions.assertNull(cacheServiceDelegate.getEntryFromCache("domibusProperties", "DomibusKey1"));
    }

    @Test
    public void evictEntryFromCache() {
        cacheServiceDelegate.addEntryInCache("domibusProperties", "DomibusKey1", "DomibusValue1");
        Assertions.assertNotNull(cacheServiceDelegate.getEntryFromCache("domibusProperties", "DomibusKey1"));

        cacheServiceDelegate.evict("domibusProperties", "DomibusKey1");

        Assertions.assertNull(cacheServiceDelegate.getEntryFromCache("domibusProperties", "DomibusKey1"));
    }

    @Test
    public void getCacheNames() {
        final List<String> cacheNames = cacheServiceDelegate.getCacheNames();
        Assertions.assertNotNull(cacheNames);
        Assertions.assertFalse(cacheNames.isEmpty(), "Cache names should not be empty");
    }

    @Test
    public void containsCacheForKey() {
        cacheServiceDelegate.evictCaches();
        Assertions.assertFalse(cacheServiceDelegate.containsCacheForKey("domibusProperties", "DomibusKey1"));
        cacheServiceDelegate.addEntryInCache("domibusProperties", "DomibusKey1", "DomibusValue1");

        Assertions.assertTrue(cacheServiceDelegate.containsCacheForKey("domibusProperties", "DomibusKey1"));
    }

    @Test
    public void getEntryFromCache() {
        cacheServiceDelegate.addEntryInCache("domibusProperties", "DomibusKey1", "DomibusValue1");

        Assertions.assertEquals("DomibusValue1", cacheServiceDelegate.getEntryFromCache("domibusProperties", "DomibusKey1"));
    }


    @Test
    public void getEntriesFromCache() {
        cacheServiceDelegate.addEntryInCache("domibusProperties", "DomibusKey1", "DomibusValue1");
        cacheServiceDelegate.addEntryInCache("domibusProperties", "DomibusKey2", "DomibusValue2");

        final Map<String, Object> entriesFromCache = cacheServiceDelegate.getEntriesFromCache("domibusProperties");

        Assertions.assertEquals("DomibusValue1", entriesFromCache.get("DomibusKey1"));
        Assertions.assertEquals("DomibusValue2", entriesFromCache.get("DomibusKey2"));
    }
}
