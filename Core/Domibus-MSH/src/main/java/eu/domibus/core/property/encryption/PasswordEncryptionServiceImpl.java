package eu.domibus.core.property.encryption;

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
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.util.DomibusEncryptionException;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.BooleanUtils.isNotTrue;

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
    protected ObjectProvider<PasswordEncryptionContextFactory> passwordEncryptionContextFactory;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    protected PasswordDecryptionHelper passwordDecryptionHelper;

    @Autowired
    protected ObjectProvider<DomibusPropertyEncryptionNotifier> passwordEncryptionContextFactoryProvider;

    @Autowired
    protected HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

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

        // Ensure the encryption key exists so runtime encryption (e.g. plugin password encryption) can
        // use it. The configured passwords are never written back to a file: an env-provided secret is
        // opaque and is never materialized to disk. The key file arbitrates its own creation, so
        // concurrent first boots settle one key.
        harmonyEncryptionKeyFile.provision(passwordEncryptionContext.getEncryptedKeyLocation());
    }

    @Override
    public PasswordEncryptionResult encryptProperty(Domain domain, String propertyName, String propertyValue) {
        LOG.debug("Encrypting property [{}] for domain [{}]", propertyName, domain);

        final PasswordEncryptionContext passwordEncryptionContext = passwordEncryptionContextFactory.getObject().getPasswordEncryptionContext(domain);

        final Boolean encryptionActive = passwordEncryptionContext.isPasswordEncryptionActive();
        if (isNotTrue(encryptionActive)) {
            throw new DomibusEncryptionException(String.format("Password encryption is not active for domain [%s]", domain));
        }

        return encryptWithConfiguredKey(passwordEncryptionContext, domain, propertyName, propertyValue);
    }

    @Override
    public PasswordEncryptionResult encryptForConfigStore(Domain domain, String propertyName, String propertyValue) {
        LOG.debug("Encrypting property [{}] for the config store", propertyName);

        final PasswordEncryptionContext passwordEncryptionContext = passwordEncryptionContextFactory.getObject().getPasswordEncryptionContext(domain);
        return encryptWithConfiguredKey(passwordEncryptionContext, domain, propertyName, propertyValue);
    }

    protected PasswordEncryptionResult encryptWithConfiguredKey(PasswordEncryptionContext passwordEncryptionContext, Domain domain, String propertyName, String propertyValue) {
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
        final List<String> trimmedProperties = Arrays.stream(propertiesToEncrypt)
                .map(StringUtils::trim)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList());
        LOG.debug("The following properties are configured for encryption [{}]", trimmedProperties);

        List<String> properties = trimmedProperties.stream().filter(propertyName -> {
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
