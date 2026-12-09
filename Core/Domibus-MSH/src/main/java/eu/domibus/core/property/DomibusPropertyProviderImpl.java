package eu.domibus.core.property;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.api.property.validators.CommaSeparatedRegexListPropertyValidator;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.property.store.HarmonyStoredPropertySource;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.stereotype.Service;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMAIN_TITLE;
import static eu.domibus.api.property.DomibusPropertyProvider.SPRING_BEAN_NAME;

/**
 * The single entry point for getting and setting internal and external domibus properties;
 * It acts also like an aggregator of services like decryption, dispatching to external modules, etc
 *
 * @author Cosmin Baciu
 * @author Ion Perpegel
 * @since 4.0
 */
@Service(SPRING_BEAN_NAME)
public class DomibusPropertyProviderImpl implements DomibusPropertyProvider, HarmonyStoredChoiceWriter {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusPropertyProviderImpl.class);

    public static final int  DOMAIN_TITLE_MAX_LENGTH = 50;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    private final PropertyProviderDispatcher propertyProviderDispatcher;

    private final PrimitivePropertyTypesManager primitivePropertyTypesManager;

    private final NestedPropertiesManager nestedPropertiesManager;

    private final ConfigurableEnvironment environment;

    private final PropertyProviderHelper propertyProviderHelper;

    private final PasswordDecryptionService passwordDecryptionService;

    private final AnnotationConfigWebApplicationContext rootContext;

    private final DomibusConfigurationService domibusConfigurationService;

    private final DomibusLocalCacheService domibusLocalCacheService;

    public DomibusPropertyProviderImpl(GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                       PropertyProviderDispatcher propertyProviderDispatcher,
                                       PrimitivePropertyTypesManager primitivePropertyTypesManager,
                                       NestedPropertiesManager nestedPropertiesManager,
                                       ConfigurableEnvironment environment,
                                       PropertyProviderHelper propertyProviderHelper,
                                       PasswordDecryptionService passwordDecryptionService,
                                       AnnotationConfigWebApplicationContext rootContext,
                                       DomibusConfigurationService domibusConfigurationService,
                                       DomibusLocalCacheService domibusLocalCacheService) {
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
        this.propertyProviderDispatcher = propertyProviderDispatcher;
        this.primitivePropertyTypesManager = primitivePropertyTypesManager;
        this.nestedPropertiesManager = nestedPropertiesManager;
        this.environment = environment;
        this.propertyProviderHelper = propertyProviderHelper;
        this.passwordDecryptionService = passwordDecryptionService;
        this.rootContext = rootContext;
        this.domibusConfigurationService = domibusConfigurationService;
        this.domibusLocalCacheService = domibusLocalCacheService;
    }

    @Override
    public String getProperty(String propertyName) throws DomibusPropertyException {
        Domain currentDomain = propertyProviderHelper.getCurrentDomain();
        return getPropertyValue(propertyName, currentDomain);
    }

    @Override
    public String getProperty(Domain domain, String propertyName) throws DomibusPropertyException {
        if (domain == null) {
            throw new DomibusPropertyException("Cannot call method with null domain");
        }

        return getPropertyValue(propertyName, domain);
    }

    @Override
    public Integer getIntegerProperty(String propertyName) {
        checkIntegerProperty(propertyName);
        String value = getProperty(propertyName);
        return primitivePropertyTypesManager.getIntegerValue(propertyName, value);
    }

    @Override
    public Long getLongProperty(String propertyName) {
        checkLongProperty(propertyName);
        String value = getProperty(propertyName);
        return primitivePropertyTypesManager.getLongValue(propertyName, value);
    }

    @Override
    public Double getDecimalProperty(String propertyName) {
        checkDecimalProperty(propertyName);
        String value = getProperty(propertyName);
        return primitivePropertyTypesManager.getDecimalValue(propertyName, value);
    }

    @Override
    public Boolean getBooleanProperty(String propertyName) {
        checkBooleanProperty(propertyName);
        String value = getProperty(propertyName);
        return primitivePropertyTypesManager.getBooleanValue(propertyName, value);
    }

    @Override
    public Boolean getBooleanProperty(Domain domain, String propertyName) {
        checkBooleanProperty(propertyName);
        String domainValue = getProperty(domain, propertyName);
        return primitivePropertyTypesManager.getBooleanValue(propertyName, domainValue);
    }

    @Override
    @Deprecated
    public Set<String> filterPropertiesName(Predicate<String> predicate) {
        return filterPropertyNames(predicate);
    }

    @Override
    public Set<String> filterPropertyNames(Predicate<String> predicate) {
        return propertyProviderHelper.filterPropertyNames(predicate);
    }

    @Override
    public List<String> getNestedProperties(Domain domain, String prefix) {
        DomibusPropertyMetadata propertyMetadata = globalPropertyMetadataManager.getPropertyMetadata(prefix);
        return nestedPropertiesManager.getNestedProperties(domain, propertyMetadata);
    }

    @Override
    public List<String> getNestedProperties(String prefix) {
        return getNestedProperties(null, prefix);
    }

    @Override
    public boolean containsDomainPropertyKey(Domain domain, String propertyName) {
        final String domainPropertyName = propertyProviderHelper.getPropertyKeyForDomain(domain, propertyName);
        boolean domainPropertyKeyFound = environment.containsProperty(domainPropertyName);
        if (!domainPropertyKeyFound) {
            domainPropertyKeyFound = environment.containsProperty(propertyName);
        }
        return domainPropertyKeyFound;
    }

    @Override
    public boolean containsPropertyKey(String propertyName) {
        return environment.containsProperty(propertyName);
    }

    @Override
    public void setProperty(Domain domain, String propertyName, String propertyValue, boolean broadcast) throws DomibusPropertyException {
        if (StringUtils.equals(propertyValue, getProperty(domain, propertyName))) {
            LOG.info("The property [{}] has already the value [{}] on domain [{}]; exiting.", propertyName,
                    globalPropertyMetadataManager.getPropertyMetadata(propertyName).getLoggableValue(propertyValue), domain);
            return;
        }
        propertyProviderDispatcher.setInternalOrExternalProperty(domain, propertyName, propertyValue, broadcast);
    }

    @Override
    public void setProperty(String propertyName, String propertyValue) throws DomibusPropertyException {
        if (StringUtils.equals(propertyValue, getProperty(propertyName))) {
            LOG.info("The property [{}] has already the value [{}] on domain [{}]; exiting.", propertyName,
                    globalPropertyMetadataManager.getPropertyMetadata(propertyName).getLoggableValue(propertyValue), null);
            return;
        }
        Domain currentDomain = propertyProviderHelper.getCurrentDomain();
        propertyProviderDispatcher.setInternalOrExternalProperty(currentDomain, propertyName, propertyValue, true);
    }

    @Override
    public void setProperty(Domain domain, String propertyName, String propertyValue) throws DomibusPropertyException {
        setProperty(domain, propertyName, propertyValue, true);
    }

    /** The administrative save, see {@link HarmonyStoredChoiceWriter}. */
    @Override
    public void setStoredChoice(String propertyName, String propertyValue) throws DomibusPropertyException {
        Domain currentDomain = propertyProviderHelper.getCurrentDomain();
        propertyProviderDispatcher.setInternalOrExternalProperty(currentDomain, propertyName, propertyValue, true);
    }

    @Override
    public void resetProperty(String propertyName) throws DomibusPropertyException {
        Domain currentDomain = propertyProviderHelper.getCurrentDomain();
        propertyProviderDispatcher.resetInternalOrExternalProperty(currentDomain, propertyName, true);
    }

    @Override
    public void resetProperty(Domain domain, String propertyName, boolean broadcast) throws DomibusPropertyException {
        propertyProviderDispatcher.resetInternalOrExternalProperty(domain, propertyName, broadcast);
    }

    @Override
    public DomibusPropertyMetadata.Type getPropertyType(String propertyName) {
        DomibusPropertyMetadata meta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        return meta.getTypeAsEnum();
    }

    @Override
    public void loadProperties(Domain domain) {
        String configurationFileName = domibusConfigurationService.getConfigurationFileName(domain);
        loadProperties(domain, configurationFileName);
    }

    @Override
    public void loadProperties(Domain domain, String propertiesFilePath) {
        if (StringUtils.isEmpty(propertiesFilePath)) {
            LOG.info("Exiting loading properties file for domain [{}] as properties file path is empty.", domain);
            return;
        }
        ConfigurableEnvironment configurableEnvironment = rootContext.getEnvironment();
        MutablePropertySources propertySources = configurableEnvironment.getPropertySources();

        String configFile = domibusConfigurationService.getConfigLocation() + File.separator + propertiesFilePath;
        LOG.debug("Loading properties file for domain [{}]: [{}]...", domain, configFile);
        try (FileInputStream fis = new FileInputStream(configFile)) {
            Properties properties = new Properties();
            properties.load(fis);
            String propertySourceName = getSourceName(configFile);
            DomibusPropertiesPropertySource newPropertySource = new DomibusPropertiesPropertySource(propertySourceName, properties);
            // below the store and above the published defaults: a console value beats the file,
            // the file beats a catalog default
            propertySources.addAfter(HarmonyStoredPropertySource.NAME, newPropertySource);
        } catch (IOException ex) {
            throw new ConfigurationException(String.format("Could not read properties file: [%s] for domain [%s]", configFile, domain), ex);
        }

        //need this eviction since the load properties puts an empty value to domain title
        domibusLocalCacheService.evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, propertyProviderHelper.getCacheKeyValue(domain, globalPropertyMetadataManager.getPropertyMetadata(DOMAIN_TITLE)));
        domain.setName(getDomainTitle(domain));
    }

    @Override
    public void removeProperties(Domain domain) {
        removeProperties(domain, domibusConfigurationService.getConfigurationFileName(domain));
    }

    @Override
    public void removeProperties(Domain domain, String propertiesFilePath) {
        if (StringUtils.isEmpty(propertiesFilePath)) {
            LOG.info("Exiting removing for domain [{}] as properties file path is empty.", domain);
            return;
        }
        ConfigurableEnvironment configurableEnvironment = rootContext.getEnvironment();
        MutablePropertySources propertySources = configurableEnvironment.getPropertySources();
        String configFile = domibusConfigurationService.getConfigLocation() + File.separator + propertiesFilePath;
        LOG.debug("Removing properties file for domain [{}]: [{}].", domain, configFile);
        String propertySourceName = getSourceName(configFile);
        propertySources.remove(propertySourceName);
        domibusLocalCacheService.clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
    }

    @Override
    public List<String> getCommaSeparatedPropertyValues(String propertyName) {
        DomibusPropertyMetadata.Type propertyType = getPropertyType(propertyName);
        if (propertyType != DomibusPropertyMetadata.Type.COMMA_SEPARATED_LIST) {
            LOG.debug("Cannot get the individual parts for property [{}] because its type [{}] is not a comma separated list one", propertyName, propertyType);
            throw new DomibusPropertyException("Cannot get the individual parts for property " + propertyName
                    + " because its type " + propertyType + " is not a comma separated list one");
        }

        String propertyValue = getProperty(propertyName);
        return Arrays.stream(StringUtils.split(StringUtils.trimToEmpty(propertyValue), ','))
                .map(StringUtils::trimToEmpty)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList());
    }

    @Override
    public Map<String, String> getSemicolonSeparatedPropertyValuesMap(String propertyName) {
        DomibusPropertyMetadata.Type propertyType = getPropertyType(propertyName);
        if (propertyType != DomibusPropertyMetadata.Type.SEMICOLON_SEPARATED_MAP) {
            LOG.debug("Cannot get the individual parts for property [{}] because its type [{}] is not a semicolon separated map one", propertyName, propertyType);
            throw new DomibusPropertyException("Cannot get the individual parts for property " + propertyName
                    + " because its type " + propertyType + " is not a semicolon separated map one");
        }

        String propertyValue = getProperty(propertyName);
        return Arrays.stream(StringUtils.split(StringUtils.trimToEmpty(propertyValue), ';'))
                .map(StringUtils::trimToEmpty)
                .filter(StringUtils::isNotBlank)
                .map(mapping -> StringUtils.split(StringUtils.trimToEmpty(mapping), '='))
                .filter(entryMap -> entryMap.length == 2)
                .collect(Collectors.toUnmodifiableMap(strings ->  StringUtils.trimToEmpty(strings[0]),
                        strings -> StringUtils.trimToEmpty(strings[1]),
                        (value, duplicate) -> duplicate)); // resolve dupes → keep last
    }

    @Override
    public List<String> getRegexCommaSeparatedProperty(String propertyName) {
        DomibusPropertyMetadata.Type propertyType = getPropertyType(propertyName);
        if (propertyType != DomibusPropertyMetadata.Type.COMMA_SEPARATED_REGEXP_LIST) {
            LOG.debug("Cannot get the individual parts for property [{}] because its type [{}] is not a comma separated regexp list", propertyName, propertyType);
            throw new DomibusPropertyException("Cannot get the individual parts for property " + propertyName
                    + " because its type " + propertyType + " is not a comma separated regexp list");
        }
        String propertyValue = getProperty(propertyName);
        CommaSeparatedRegexListPropertyValidator validator = new CommaSeparatedRegexListPropertyValidator();
        if (validator.isValid(propertyValue)) {
            return validator.splitAndTrim(propertyValue);
        }
        throw new DomibusPropertyException(String.format("Could not parse the property [%s] custom value [%s] to a comma separated list of regular expressions", propertyName, propertyValue));
    }

    private String getSourceName(String configFile) {
        return new File(configFile).getName();
    }

    protected String getPropertyValue(String propertyName, Domain domain) {
        HarmonyResolvedValue value = propertyProviderDispatcher.getInternalOrExternalProperty(propertyName, domain);

        return decryptIfApplicable(propertyName, value);
    }

    protected String getRawPropertyValue(String propertyName, Domain domain) {
        return HarmonyResolvedValue.textOf(propertyProviderDispatcher.getInternalOrExternalProperty(propertyName, domain));
    }

    private String decryptIfApplicable(String propertyName, HarmonyResolvedValue resolved) {
        if (resolved == null) {
            return null;
        }
        String result = resolved.text();
        DomibusPropertyMetadata meta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (resolved.tier() == HarmonyResolvedValue.Tier.OTHER
                && meta.isEncrypted() && passwordDecryptionService.isValueEncrypted(result)) {
            LOG.debug("Decrypting property [{}]", propertyName);
            // Raw and stored envelopes use the deployment key. Curated values remain literal,
            // and decryption binds to the global context regardless of the caller's domain.
            result = passwordDecryptionService.decryptProperty(null, propertyName, result);
        }
        return result;
    }

    protected String getDomainTitle(Domain domain) {
        String domainTitle = getProperty(domain, DOMAIN_TITLE);
        if (StringUtils.isEmpty(domainTitle)) {
            domainTitle = domain.getCode();
        }
        if ((StringUtils.length(domainTitle) > DOMAIN_TITLE_MAX_LENGTH)) {
            LOG.warn("Cannot change domain title to [{}] because it is greater than the maximum allowed length [{}].", domainTitle, DOMAIN_TITLE_MAX_LENGTH);
            return StringUtils.left(domainTitle,50);
        }

        return domainTitle;
    }

    private void checkIntegerProperty(String propertyName) {
        // check too broad but cannot narrow it now because of ambigous NUMERIC property type; EDELIVERY-12257
        checkNumericProperty("getIntegerProperty", propertyName);
    }

    private void checkLongProperty(String propertyName) {
        // check too broad but cannot narrow it now because of ambigous NUMERIC property type; EDELIVERY-12257
        checkNumericProperty("getLongProperty", propertyName);
    }

    private void checkDecimalProperty(String propertyName) {
        checkNumericProperty("getDecimalProperty", propertyName);
    }

    private void checkNumericProperty(String methodName, String propertyName) {
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (!propMeta.getTypeAsEnum().isNumeric()) {
            throw new DomibusPropertyException(String.format("Cannot call [%s] because property [%s] has [%s] type.", methodName, propertyName, propMeta.getType()));
        }
    }

    private void checkBooleanProperty(String propertyName) {
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (!propMeta.getTypeAsEnum().isBoolean()) {
            throw new DomibusPropertyException(String.format("Cannot call getBooleanProperty because property [%s] has [%s] type.", propertyName, propMeta.getType()));
        }
    }

    @Override
    public boolean isMultiTenantAware() {
        String internalProperty = getProperty(DomainService.GENERAL_SCHEMA_PROPERTY);
        return StringUtils.isNotBlank(internalProperty);
    }

    @Override
    public boolean isSingleTenantAware() {
        return !isMultiTenantAware();
    }
}
