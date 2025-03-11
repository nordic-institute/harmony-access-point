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

    private final Map<String, Pattern> patternCache = new ConcurrentHashMap<>();

    /**
     * Checks if the property is managed in the Vault
     *
     * @param propertyName            the property name containing already the domain prefix
     * @param domibusPropertyMetadata the property metadata
     * @return true if the property is managed in the Vault, false otherwise
     */
    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = DomibusLocalCacheService.DOMIBUS_VAULT_MANAGED_PROPERTIES, key = "#propertyName")
    public boolean isPropertyManagedInVault(String propertyName,
                                            DomibusPropertyMetadata domibusPropertyMetadata,
                                            PropertyRetrieveFunction propertyValueFunction) {
        //first we check the excluded regexes
        final String vaultExcludeRegexPropertyValue = propertyValueFunction.getProperty(DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX);
        if (StringUtils.isNotBlank(vaultExcludeRegexPropertyValue)) {
            final boolean valueMatchingExclusionPattern = isValueMatchingPattern(vaultExcludeRegexPropertyValue, propertyName);
            if (valueMatchingExclusionPattern) {
                LOG.trace("Property [{}] is excluded from being stored in the Vault.", propertyName);
                return false;
            }
        }
        final String vaultIncludeRegexPropertyValue = propertyValueFunction.getProperty(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX);
        if (StringUtils.isNotBlank(vaultIncludeRegexPropertyValue)) {
            final boolean valueMatchingInclusionPattern = isValueMatchingPattern(vaultIncludeRegexPropertyValue, propertyName);
            if (valueMatchingInclusionPattern) {
                LOG.trace("Property [{}] is included to be stored in the Vault.", propertyName);
                return true;
            }
        }

        LOG.trace("Property [{}] is not included or excluded from being stored in the Vault.", propertyName);
        return false;
    }

    /**
     * Check if the value is matching the pattern
     *
     * @param regexListString comma separated list of regex patterns
     * @param value           the value to be checked
     * @return true if the value is matching the pattern
     */
    private boolean isValueMatchingPattern(String regexListString, String value) {
        if (StringUtils.isBlank(regexListString)) {
            LOG.debug("Empty regex pattern. Return false");
            return false;
        }

        try {
            // Get or compile pattern from cache
            Pattern pattern = patternCache.computeIfAbsent(regexListString, key -> {
                String[] patterns = key.split(",");//regexString is a list of regex expressions separated by comma
                LOG.debug("Compiling regex pattern: [{}]", patterns);
                return Pattern.compile(String.join("|", patterns));//combine all regex expressions into one
            });

            final boolean matches = pattern.matcher(value).matches();
            LOG.debug("Value [{}] matches pattern [{}]: [{}]", value, regexListString, matches);
            return matches;
        } catch (PatternSyntaxException e) {
            LOG.error("Invalid regex pattern: [{}]. Return false", regexListString, e);
            return false;
        }
    }
}
