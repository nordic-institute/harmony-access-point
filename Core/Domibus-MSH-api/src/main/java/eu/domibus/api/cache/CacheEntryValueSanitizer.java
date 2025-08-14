package eu.domibus.api.cache;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public interface CacheEntryValueSanitizer {

    Object sanitizeValue(String cacheEntryName, Object value);
}
