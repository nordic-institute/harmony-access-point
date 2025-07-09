package eu.domibus.core.property.encryption;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordEncryptionContext;
import eu.domibus.api.property.encryption.PasswordEncryptionResult;
import eu.domibus.api.property.encryption.PasswordEncryptionSecret;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.api.util.EncryptionUtil;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.spring.DomibusResourceUtil;
import eu.domibus.core.util.DomibusEncryptionException;
import eu.domibus.core.util.backup.BackupService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static eu.domibus.core.property.PropertyChangeManager.LINE_COMMENT_PREFIX;
import static eu.domibus.core.property.PropertyChangeManager.PROPERTY_VALUE_DELIMITER;
import static org.apache.commons.lang3.BooleanUtils.isNotTrue;
import static org.apache.commons.lang3.StringUtils.*;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@Service
public class PasswordEncryptionServiceImpl implements PasswordEncryptionService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PasswordEncryptionServiceImpl.class);

    public static final String ENC_START = "ENC(";
    public static final String ENC_END = ")";

    @Autowired
    protected DomainService domainService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected PasswordEncryptionDao passwordEncryptionDao;

    @Autowired
    protected EncryptionUtil encryptionUtil;

    @Autowired
    protected BackupService backupService;

    @Autowired
    protected ObjectProvider<PasswordEncryptionContextFactory> passwordEncryptionContextFactory;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    protected PasswordDecryptionHelper passwordDecryptionHelper;

    @Autowired
    protected ObjectProvider<DomibusPropertyEncryptionNotifier> passwordEncryptionContextFactoryProvider;

    @Override
    public boolean isValueEncrypted(String propertyValue) {
        return passwordDecryptionHelper.isValueEncrypted(propertyValue);
    }

    @Override
    public void encryptPasswords() {
        LOG.debug("Encrypting passwords");

        //operate on global context, without a current domain
        domainContextProvider.clearCurrentDomain();
        final PasswordEncryptionContext passwordEncryptionContext = passwordEncryptionContextFactory.getObject().getPasswordEncryptionContext(null);
        encryptPasswords(passwordEncryptionContext);

        if (domibusPropertyProvider.isMultiTenantAware()) {
            final List<Domain> domains = domainService.getDomains();
            encryptPasswords(domains);
        }

        passwordEncryptionContextFactoryProvider.getObject().signalEncryptPasswords();

        LOG.debug("Finished encrypting passwords");
    }

    @Override
    public void onDomainAdded(final Domain domain) {
        encryptPasswords(domain);
    }

    @Override
    public void onDomainRemoved(Domain domain) {
        // nothing to do
    }

    private void encryptPasswords(List<Domain> domains) {
        for (Domain domain : domains) {
            encryptPasswords(domain);
        }
    }

    private void encryptPasswords(Domain domain) {
        domainContextProvider.setCurrentDomain(domain);
        final PasswordEncryptionContext passwordEncryptionContextDomain = passwordEncryptionContextFactory.getObject().getPasswordEncryptionContext(domain);
        encryptPasswords(passwordEncryptionContextDomain);
        domainContextProvider.clearCurrentDomain();
    }

    @Override
    public void encryptPasswords(PasswordEncryptionContext passwordEncryptionContext) {
        LOG.debug("Encrypting password if configured");

        final Boolean encryptionActive = passwordEncryptionContext.isPasswordEncryptionActive();
        if (isNotTrue(encryptionActive)) {
            LOG.info("Password encryption is not active");
            return;
        }

        final List<String> propertiesToEncrypt = passwordEncryptionContext.getPropertiesToEncrypt();
        if (CollectionUtils.isEmpty(propertiesToEncrypt)) {
            LOG.info("No properties are needed to be encrypted");
            return;
        }

        final String encryptedKeyLocation = passwordEncryptionContext.getEncryptedKeyLocation();

        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();

        PasswordEncryptionSecret secret;
        if (domibusConfigurationProvider.exists(encryptedKeyLocation)) {
            secret = passwordEncryptionDao.getSecret(encryptedKeyLocation);
        } else {
            secret = passwordEncryptionDao.createSecret(encryptedKeyLocation);
        }

        LOG.debug("Using encrypted key file [{}]", encryptedKeyLocation);
        final SecretKey secretKey = encryptionUtil.getSecretKey(secret.getSecretKey());
        final GCMParameterSpec secretKeySpec = encryptionUtil.getSecretKeySpec(secret.getInitVector());
        final List<PasswordEncryptionResult> encryptedProperties = encryptProperties(passwordEncryptionContext, propertiesToEncrypt, secretKey, secretKeySpec);

        replacePropertiesInFile(passwordEncryptionContext, encryptedProperties);

        LOG.debug("Finished creating the encryption key");
    }

    protected List<PasswordEncryptionResult> encryptProperties(PasswordEncryptionContext passwordEncryptionContext, List<String> propertiesToEncrypt, SecretKey secretKey, GCMParameterSpec secretKeySpec) {
        List<PasswordEncryptionResult> result = new ArrayList<>();

        LOG.debug("Encrypting properties");

        for (String propertyName : propertiesToEncrypt) {
            final PasswordEncryptionResult passwordEncryptionResult = encryptProperty(passwordEncryptionContext, secretKey, secretKeySpec, propertyName);
            if (passwordEncryptionResult != null) {
                LOG.debug("Property [{}] encrypted [{}]", propertyName, passwordEncryptionResult.getFormattedBase64EncryptedValue());

                result.add(passwordEncryptionResult);
            }
        }

        return result;
    }

    @Override
    public PasswordEncryptionResult encryptProperty(Domain domain, String propertyName, String propertyValue) {
        LOG.debug("Encrypting property [{}] for domain [{}]", propertyName, domain);

        final PasswordEncryptionContext passwordEncryptionContext = passwordEncryptionContextFactory.getObject().getPasswordEncryptionContext(domain);

        final Boolean encryptionActive = passwordEncryptionContext.isPasswordEncryptionActive();
        if (isNotTrue(encryptionActive)) {
            throw new DomibusEncryptionException(String.format("Password encryption is not active for domain [%s]", domain));
        }

        final String encryptedKeyLocation = passwordEncryptionContext.getEncryptedKeyLocation();
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();

        if (!domibusConfigurationProvider.exists(encryptedKeyLocation)) {
            throw new DomibusEncryptionException(String.format("Could not find encrypted key [%s] file for domain [%s]",encryptedKeyLocation, domain));
        }

        PasswordEncryptionSecret secret = passwordEncryptionDao.getSecret(encryptedKeyLocation);
        LOG.debug("Using encrypted key file [{}]", encryptedKeyLocation);

        final SecretKey secretKey = encryptionUtil.getSecretKey(secret.getSecretKey());
        final GCMParameterSpec secretKeySpec = encryptionUtil.getSecretKeySpec(secret.getInitVector());
        return encryptProperty(secretKey, secretKeySpec, propertyName, propertyValue);
    }

    protected PasswordEncryptionResult encryptProperty(PasswordEncryptionContext passwordEncryptionContext, SecretKey secretKey, GCMParameterSpec secretKeySpec, String propertyName) {
        final String propertyValue = passwordEncryptionContext.getProperty(propertyName);
        return encryptProperty(secretKey, secretKeySpec, propertyName, propertyValue);
    }

    protected PasswordEncryptionResult encryptProperty(SecretKey secretKey, GCMParameterSpec secretKeySpec, String propertyName, String propertyValue) {
        if (passwordDecryptionHelper.isValueEncrypted(propertyValue)) {
            LOG.debug("Property [{}] is already encrypted", propertyName);
            return null;
        }

        final byte[] encryptedValue = encryptionUtil.encrypt(propertyValue.getBytes(), secretKey, secretKeySpec);
        final String base64EncryptedValue = Base64.encodeBase64String(encryptedValue);

        final PasswordEncryptionResult passwordEncryptionResult = new PasswordEncryptionResult();
        passwordEncryptionResult.setPropertyName(propertyName);
        passwordEncryptionResult.setPropertyValue(propertyValue);
        passwordEncryptionResult.setBase64EncryptedValue(base64EncryptedValue);
        passwordEncryptionResult.setFormattedBase64EncryptedValue(formatEncryptedValue(base64EncryptedValue));
        return passwordEncryptionResult;
    }

    protected String formatEncryptedValue(String value) {
        return String.format(ENC_START + "%s" + ENC_END, value);
    }

    protected String extractValueFromEncryptedFormat(String encryptedFormat) {
        return StringUtils.substringBetween(encryptedFormat, ENC_START, ENC_END);
    }

    protected void replacePropertiesInFile(PasswordEncryptionContext passwordEncryptionContext, List<PasswordEncryptionResult> encryptedProperties) {
        final String configurationFile = passwordEncryptionContext.getConfigurationLocation();

        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        // TODO IB no leak since getReplacedLines closes
        final DomibusResource domibusResource = domibusConfigurationProvider.getResource(configurationFile, configurationFile);

        LOG.debug("Replacing configured properties in resource [{}] with encrypted values", domibusResource.getLocation());
        final List<String> replacedLines = getReplacedLines(encryptedProperties, domibusResource);

        if (!arePropertiesNewlyEncrypted(configurationFile, replacedLines)) {
            LOG.debug("No new properties encrypted in file [{}]", configurationFile);
            return;
        }

        try {
            backupService.backupFile(configurationFile);
        } catch (Exception e) {
            throw new DomibusEncryptionException(String.format("Could not back up [%s]", configurationFile), e);
        }

        LOG.info("Writing encrypted values in file [{}]", configurationFile);

        try {
            final byte[] bytes = backupService.writeLinesAsBytes(replacedLines);
            // TODO IB no leak since storeResource closes
            final DomibusResource domibusResourceWithReplacedLines = new DomibusResource(configurationFile, configurationFile, configurationFile, null,  new ByteArrayInputStream(bytes), null);
            domibusConfigurationProvider.storeResource(domibusResourceWithReplacedLines);
        } catch (DomibusCoreException e) {
            throw new DomibusEncryptionException(String.format("Could not write encrypted values to file [%s] ", configurationFile), e);
        }

    }

    protected boolean arePropertiesNewlyEncrypted(String configurationFile, List<String> replacedLines) {
        boolean arePropertiesNewlyEncrypted;

        if (StringUtils.isBlank(configurationFile)) {
            LOG.debug("Configuration file should not be null!");
            return false;
        }

        try {
            final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
            // TODO IB no leak since getAsLines closes
            final DomibusResource domibusResource = domibusConfigurationProvider.getResource(configurationFile, configurationFile);
            DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();
            List<String> originalLines = domibusResourceUtil.getAsLines(domibusResource);

            arePropertiesNewlyEncrypted = !CollectionUtils.containsAll(originalLines, replacedLines);
            LOG.debug("Are properties newly encrypted?: [{}]", arePropertiesNewlyEncrypted);
        } catch (Exception e) {
            throw new DomibusEncryptionException("Could not read configuration file " + configurationFile, e);
        }
        return arePropertiesNewlyEncrypted;
    }

    // TODO IB closes DomibusResource
    protected List<String> getReplacedLines(List<PasswordEncryptionResult> encryptedProperties, DomibusResource domibusResource) {
        DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();

        List<String> lines = domibusResourceUtil.getAsLines(domibusResource);

        return lines.stream()
                .map(line -> replaceLine(encryptedProperties, line))
                .collect(Collectors.toList());
    }

    protected String replaceLine(List<PasswordEncryptionResult> encryptedProperties, String line) {
        if (startsWith(line, LINE_COMMENT_PREFIX) || containsNone(line, PROPERTY_VALUE_DELIMITER)) {
            return line;
        }
        String filePropertyName = trim(substringBefore(line, PROPERTY_VALUE_DELIMITER));

        if (isBlank(substringAfter(line, PROPERTY_VALUE_DELIMITER))) {
            LOG.trace("Property [{}] is empty", filePropertyName);
            return line;
        }
        final Optional<PasswordEncryptionResult> encryptedValueOptional = encryptedProperties.stream()
                .filter(encryptionResult -> arePropertiesMatching(filePropertyName, encryptionResult))
                .findFirst();
        if (!encryptedValueOptional.isPresent()) {
            LOG.trace("Property [{}] is not encrypted", filePropertyName);
            return line;
        }
        final PasswordEncryptionResult passwordEncryptionResult = encryptedValueOptional.get();
        LOG.debug("Replacing value for property [{}] with [{}]", filePropertyName, passwordEncryptionResult.getFormattedBase64EncryptedValue());

        String newLine = filePropertyName + PROPERTY_VALUE_DELIMITER + passwordEncryptionResult.getFormattedBase64EncryptedValue();
        LOG.debug("New encrypted value for property is [{}]", newLine);

        return newLine;
    }

    protected boolean arePropertiesMatching(String filePropertyName, PasswordEncryptionResult encryptionResult) {
        return StringUtils.contains(filePropertyName, encryptionResult.getPropertyName());
    }

    @Deprecated
    public List<String> getPropertiesToEncrypt(String encryptedProperties, Function<String, String> getPropertyFn) {
        return getPropertiesToEncrypt(encryptedProperties, (String) -> Boolean.TRUE, getPropertyFn);
    }

    public List<String> getPropertiesToEncrypt(String encryptedProperties, Function<String, Boolean> handlesPropertyFn, Function<String, String> getPropertyFn) {
        final String propertiesToEncryptString = getPropertyFn.apply(encryptedProperties);
        if (StringUtils.isEmpty(propertiesToEncryptString)) {
            LOG.debug("No properties to encrypt");
            return new ArrayList<>();
        }

        final String[] propertiesToEncrypt = StringUtils.split(propertiesToEncryptString, ",");
        LOG.debug("The following properties are configured for encryption [{}]", Arrays.asList(propertiesToEncrypt));

        List<String> properties = Arrays.stream(propertiesToEncrypt).filter(propertyName -> {
            propertyName = StringUtils.trim(propertyName);

            Boolean handlesProperty = handlesPropertyFn.apply(propertyName);
            if (BooleanUtils.isFalse(handlesProperty)) {
                LOG.debug("Encryption is not supported for property [{}]", propertyName);
                return false;
            }

            final String propertyValue = getPropertyFn.apply(propertyName);
            if (StringUtils.isBlank(propertyValue)) {
                LOG.debug("Cannot encrypt blank value for property [{}]", propertyName);
                return false;
            }
            return !isValueEncrypted(propertyValue);
        }).collect(Collectors.toList());

        if (!CollectionUtils.isEmpty(properties)) {
            LOG.debug("The following properties are not encrypted [{}]", properties);
        }

        return properties;
    }
}
