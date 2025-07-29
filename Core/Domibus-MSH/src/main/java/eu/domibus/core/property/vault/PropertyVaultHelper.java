package eu.domibus.core.property.vault;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.core.property.PropertyRetrieveFunction;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX;

/**
 * Helper service containing methods for handling properties managed in the Vault
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
@Service
public class PropertyVaultHelper {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyVaultHelper.class);

    // Cache for compiled patterns used across all domains
    private final Map<String, Pattern> patternCache = new ConcurrentHashMap<>();

    /**
     * Checks if the property is managed in the Vault
     *
     * @param propertyKey            the property key containing already the domain prefix
     * @param domibusPropertyMetadata the property metadata
     * @return true if the property is managed in the Vault, false otherwise
     */
    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = DomibusLocalCacheService.DOMIBUS_VAULT_MANAGED_PROPERTIES, key = "#propertyKey")
    public boolean isPropertyManagedInVault(String propertyKey,
                                            DomibusPropertyMetadata domibusPropertyMetadata,
                                            PropertyRetrieveFunction propertyValueFunction) {
        //first we check the excluded regexes
        final String vaultExcludeRegexPropertyValue = propertyValueFunction.getProperty(DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX);
        if (StringUtils.isNotBlank(vaultExcludeRegexPropertyValue)) {
            final boolean valueMatchingExclusionPattern = isValueMatchingPattern(vaultExcludeRegexPropertyValue, propertyKey);
            if (valueMatchingExclusionPattern) {
                LOG.trace("Property [{}] is excluded from being stored in the Vault.", propertyKey);
                return false;
            }
        }
        final String vaultIncludeRegexPropertyValue = propertyValueFunction.getProperty(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX);
        if (StringUtils.isNotBlank(vaultIncludeRegexPropertyValue)) {
            final boolean valueMatchingInclusionPattern = isValueMatchingPattern(vaultIncludeRegexPropertyValue, propertyKey);
            if (valueMatchingInclusionPattern) {
                LOG.trace("Property [{}] is included to be stored in the Vault.", propertyKey);
                return true;
            }
        }

        LOG.trace("Property [{}] is not included or excluded from being stored in the Vault.", propertyKey);
        return false;
    }

    /**
     * Check if the value is matching the pattern
     *
     * @param regexString     regex pattern
     * @param value           the value to be checked
     * @return true if the value is matching the pattern
     */
    private boolean isValueMatchingPattern(String regexString, String value) {
        if (StringUtils.isBlank(regexString)) {
            LOG.debug("Empty regex pattern. Return false");
            return false;
        }

        try {
            // Get or compile pattern from cache
            Pattern pattern = patternCache.computeIfAbsent(regexString, key -> {
                LOG.debug("Compiling regex pattern: [{}]", regexString);
                return Pattern.compile(regexString);
            });

            final boolean matches = pattern.matcher(value).matches();
            LOG.debug("Value [{}] matches pattern [{}]: [{}]", value, regexString, matches);
            return matches;
        } catch (PatternSyntaxException e) {
            LOG.error("Invalid regex pattern: [{}]. Return false", regexString, e);
            return false;
        }
    }
}
