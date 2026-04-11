package eu.domibus.core.cache;

import eu.domibus.api.cache.CacheEntryValueSanitizer;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLoggerFactory;
import org.slf4j.Logger;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_PATTERN;

/**
 * @author G. Maier
 * @since 5.2
 */
@Service
public class CacheEntryValueSanitizerImpl implements CacheEntryValueSanitizer {
    private final static Logger LOG = DomibusLoggerFactory.getLogger(CacheEntryValueSanitizerImpl.class);
    public static final String MASK = "(confidential)";

    private final DomibusPropertyProvider propertyProvider;

    public CacheEntryValueSanitizerImpl(DomibusPropertyProvider propertyProvider) {
        this.propertyProvider = propertyProvider;
    }

    @Override
    public Object sanitizeValue(String cacheEntryName, Object value) {
        if (!propertyProvider.getBooleanProperty(DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_ENABLED)) {
            return value;
        }

        final Pattern passwordPolicyPattern = Pattern.compile(propertyProvider.getProperty(DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_PATTERN));
        if (passwordPolicyPattern.matcher(cacheEntryName).matches()) {
            LOG.debug("Masking the value of cache entry [{}]", cacheEntryName);
            return MASK;
        }

        return value;
    }
}
