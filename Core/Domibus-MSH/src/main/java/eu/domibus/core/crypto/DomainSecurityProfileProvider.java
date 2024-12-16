package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DomainSecurityProfileProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomainSecurityProfileProvider.class);

    private Domain domain;
    protected SecurityProfileService securityProfileService;
    protected SecurityProfileValidatorService securityProfileValidatorService;

    protected List<SecurityProfileConfiguration> securityProfileAliasConfigurations = new ArrayList<>();


    public DomainSecurityProfileProvider(Domain domain, SecurityProfileService securityProfileService, SecurityProfileValidatorService securityProfileValidatorService) {
        this.domain = domain;
        this.securityProfileService = securityProfileService;
        this.securityProfileValidatorService = securityProfileValidatorService;
    }

    public void init() {
        createSecurityProfileAliasConfigurations();
    }

    public SecurityProfileConfiguration getSecurityProfileConfigurationWithRSAAsDefault(String securityProfileCode) throws PModeException {
        if (StringUtils.isBlank(securityProfileCode)) {
            LOG.debug("No security profile configuration found: provided code is null");
            return securityProfileAliasConfigurations.stream()
                    .filter(SecurityProfileConfiguration::isLegacyConfiguration)
                    .findFirst()
                    .orElse(null);
        }
        return securityProfileAliasConfigurations.stream()
                .filter(securityProfileConfiguration -> securityProfileConfiguration.getSecurityProfile().getCode().equalsIgnoreCase(securityProfileCode))
                .findFirst()
                .orElse(null);
    }

    public SecurityProfileConfiguration getSecurityProfileConfiguration(String securityProfileCode) throws SecurityProfileException {
        if (StringUtils.isBlank(securityProfileCode)) {
            throw new SecurityProfileException("No security profile configuration found: provided code is null");
        }
        final List<SecurityProfileConfiguration> securityProfileAliasConfigurations = getSecurityProfileAliasConfigurations();
        return securityProfileAliasConfigurations.stream()
                .filter(securityProfileConfiguration -> securityProfileConfiguration.getSecurityProfile().getCode().equalsIgnoreCase(securityProfileCode))
                .findFirst()
                .orElse(null);
    }

    protected void createSecurityProfileAliasConfigurations() {

        securityProfileAliasConfigurations.clear();

        //without Security Profiles
        boolean legacySingleAliasKeystore = securityProfileValidatorService.isLegacySingleAliasKeystoreDefined(domain);
        if (legacySingleAliasKeystore) {
            final SecurityProfileConfiguration defaultRSASecurityProfileAliasConfiguration = securityProfileService.getDefaultRSASecurityProfileAliasConfiguration(domain);

            addSecurityProfileAliasConfiguration(defaultRSASecurityProfileAliasConfiguration, "RSA");
        } else {
            final List<SecurityProfileConfiguration> securityProfileAliasConfigurationsList = securityProfileService.getSecurityProfileAliasConfigurations(domain);
            for (SecurityProfileConfiguration securityProfileAliasConfiguration : securityProfileAliasConfigurationsList) {
                addSecurityProfileAliasConfiguration(securityProfileAliasConfiguration, securityProfileAliasConfiguration.getSecurityProfile().getName());
            }
        }


        if (legacySingleAliasKeystore && securityProfileAliasConfigurations.size() > 1) {
            LOG.error("Both legacy single keystore alias and security profiles are defined for domain [{}]. Please define only legacy single keystore alias" +
                    " or security profiles.", domain);

            throw new ConfigurationException("Both legacy single keystore alias and security profiles are defined for domain: " + domain);
        }

        if (securityProfileAliasConfigurations.size() == 0) {
            throw new ConfigurationException("No keystore alias defined for domain: " + domain);
        }

        LOG.debug("Created security profile alias configurations for domain [{}]", domain);
    }

    private void addSecurityProfileAliasConfiguration(final SecurityProfileConfiguration configuration, String description) {
        final String signatureAliasValue = configuration.getSignaturePrivateKeyAlias();
        final String signaturePasswordValue = configuration.getSignaturePrivateKeyPassword();

        if (configuration.isSignatureEnabled()) {
            if (StringUtils.isBlank(signatureAliasValue)) {
                String message = String.format("The signature private key alias was not set for domain [%s]: ", domain);
                throw new ConfigurationException(message);
            }
            if (StringUtils.isBlank(signaturePasswordValue)) {
                String message = String.format("The signature private key password corresponding to the alias=[%s] was not set for domain [%s]: ", signatureAliasValue, domain);
                throw new ConfigurationException(message);
            }
            checkIfSignatureAliasIsDuplicated(signatureAliasValue, description);
        }

        final String encryptionAliasValue = configuration.getEncryptionPrivateKeyAlias();
        final String encryptionPasswordValue = configuration.getEncryptionPrivateKeyPassword();
        if (configuration.isEncryptionEnabled()) {
            if (StringUtils.isBlank(encryptionAliasValue)) {
                String message = String.format("The encryption private key alias was not set for domain [%s]: ", domain);
                throw new ConfigurationException(message);
            }
            if (StringUtils.isBlank(encryptionPasswordValue)) {
                String message = String.format("The encryption private key password corresponding to the alias=[%s] was not set for domain [%s]: ", encryptionAliasValue, domain);
                throw new ConfigurationException(message);
            }
            checkIfEncryptionAliasIsDuplicated(encryptionAliasValue, description);
        }
        securityProfileAliasConfigurations.add(configuration);
    }

    private void checkIfSignatureAliasIsDuplicated(String aliasValue, String aliasDescription) {
        Optional<SecurityProfileConfiguration> existing = securityProfileAliasConfigurations.stream()
                .filter(configuration -> configuration.getSignaturePrivateKeyAlias().equalsIgnoreCase(aliasValue))
                .findFirst();
        if (existing.isPresent()) {
            String message = getDuplicateErrorMessage(aliasValue, aliasDescription, existing.get());
            throw new ConfigurationException(message);
        }
    }

    private void checkIfEncryptionAliasIsDuplicated(String aliasValue, String aliasDescription) {
        Optional<SecurityProfileConfiguration> existing = securityProfileAliasConfigurations.stream()
                .filter(configuration -> configuration.getEncryptionPrivateKeyAlias().equalsIgnoreCase(aliasValue))
                .findFirst();
        if (existing.isPresent()) {
            String message = getDuplicateErrorMessage(aliasValue, aliasDescription, existing.get());
            throw new ConfigurationException(message);
        }
    }


    private String getDuplicateErrorMessage(String aliasValue, String aliasDescription, SecurityProfileConfiguration profileConfiguration) {
        if (securityProfileValidatorService.isLegacySingleAliasKeystoreDefined(domain)) {
            return String.format("Both legacy single keystore alias [%s] and security profile alias [%s] for [%s] are defined for domain: [%s]",
                    aliasValue, profileConfiguration.getSignaturePrivateKeyAlias(), aliasDescription, domain);
        }
        return String.format("Keystore alias [%s] for [%s] already used on domain [%s]. All security profiles aliases (decrypt, sign) must be different from each other.",
                aliasValue, aliasDescription, domain);
    }

    public List<SecurityProfileConfiguration> getSecurityProfileAliasConfigurations() {
        return securityProfileAliasConfigurations;
    }
}
