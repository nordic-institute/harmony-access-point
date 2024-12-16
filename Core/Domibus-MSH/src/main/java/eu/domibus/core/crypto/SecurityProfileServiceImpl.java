package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.*;
import eu.domibus.api.util.SoapElementsExtractorUtil;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.w3c.dom.Node;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Provides services needed by the Security Profiles feature
 *
 * @author Lucian FURCA
 * @since 5.1
 */
@Service
public class SecurityProfileServiceImpl implements SecurityProfileService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileServiceImpl.class);

    protected final PolicyService policyService;

    protected final PModeProvider pModeProvider;

    protected final DomainContextProvider domainContextProvider;

    protected final SoapElementsExtractorUtil soapElementsExtractorUtil;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected SecurityProfileHelper securityProfileHelper;

    public SecurityProfileServiceImpl(PolicyService policyService,
                                      PModeProvider pModeProvider,
                                      DomainContextProvider domainContextProvider,
                                      SoapElementsExtractorUtil soapElementsExtractorUtil,
                                      DomibusPropertyProvider domibusPropertyProvider,
                                      SecurityProfileHelper securityProfileHelper) {
        this.policyService = policyService;
        this.pModeProvider = pModeProvider;
        this.domainContextProvider = domainContextProvider;
        this.soapElementsExtractorUtil = soapElementsExtractorUtil;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.securityProfileHelper = securityProfileHelper;
    }

    public SecurityProfileConfiguration getSecurityProfileConfigurationWithRSAAsDefault(Domain domain, String securityProfileCode) throws PModeException {
        if (StringUtils.isBlank(securityProfileCode)) {
            LOG.debug("No security profile configuration found: provided code is null");
            return getDefaultRSASecurityProfileAliasConfiguration(domain);
        }
        return getSecurityProfileConfiguration(domain, securityProfileCode);
    }

    /**
     * {@inheritDoc}
     */
    public SecurityProfileConfiguration getSecurityProfileConfiguration(Domain domain, String securityProfileCode) throws SecurityProfileException {
        if (StringUtils.isBlank(securityProfileCode)) {
            throw new SecurityProfileException("No security profile configuration found: provided code is null");
        }
        final List<SecurityProfileConfiguration> securityProfileAliasConfigurations = getSecurityProfileAliasConfigurations(domain);
        return securityProfileAliasConfigurations.stream()
                .filter(securityProfileConfiguration -> securityProfileConfiguration.getSecurityProfile().getCode().equalsIgnoreCase(securityProfileCode))
                .findFirst()
                .orElseThrow(() -> new SecurityProfileException("No security profile configuration found with code [" + securityProfileCode + "]"));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getCertificateAliasForPurpose(String partyName, SecurityProfileConfiguration securityProfileConfiguration, CertificatePurpose certificatePurpose) {
        switch (certificatePurpose) {
            case SIGN:
            case ENCRYPT:
            case DECRYPT:
                return getSecurityProfileAlias(partyName, securityProfileConfiguration, certificatePurpose);
            default:
                throw new DomibusCertificateException("Invalid certificate usage [" + certificatePurpose + "]");
        }
    }

    private String getSecurityProfileAlias(String partyName, SecurityProfileConfiguration securityProfileConfiguration, CertificatePurpose certificatePurpose) {
        String alias = partyName;
        if (securityProfileConfiguration != null && !securityProfileConfiguration.isLegacyConfiguration()) {
            final SecurityProfile securityProfile = securityProfileConfiguration.getSecurityProfile();
            alias = partyName + "_" + StringUtils.lowerCase(securityProfile.getCode()) + "_" + certificatePurpose.getCertificatePurpose().toLowerCase();
        }
        LOG.info("The following alias was determined for [{}]ing: [{}]", certificatePurpose.getCertificatePurpose().toLowerCase(), alias);
        return alias;
    }

    @Override
    public CertificatePurpose extractCertificatePurpose(String alias) {
        return CertificatePurpose.lookupByName(StringUtils.substringAfterLast(alias, "_").toUpperCase());
    }

    @Override
    public SecurityProfile extractSecurityProfile(Domain domain, String alias) {
        final String securityProfileCode = StringUtils.substringAfterLast(StringUtils.substringBeforeLast(alias, "_"), "_").toLowerCase();
        return getDefinedSecurityProfiles(domain).stream()
                .filter(securityProfile -> securityProfile.getCode().equalsIgnoreCase(securityProfileCode))
                .findFirst()
                .orElseThrow(() -> new DomibusCertificateException("No Security Profile found for alias [" + alias + "]"));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SecurityProfile getSecurityProfileBasedOnWSSecurityMetadata(SecurityProfileMetadata securityProfileMetadata) throws SecurityProfileException {
        //TODO determine profile based on securityProfileMetadata
        return new SecurityProfile("rsa", "RSA", 1);
        /*if (signatureAlgorithm.equalsIgnoreCase(WSS4JConstants.RSA_SHA256) &&
                encryptionAlgorithm.equalsIgnoreCase(SoapElementsExtractorUtil.ENCRYPTION_METHOD_ALGORITHM_RSA)) {
            return SecurityProfile.RSA;
        } else if (signatureAlgorithm.equalsIgnoreCase(WSS4JConstants.ECDSA_SHA256) &&
                encryptionAlgorithm.equalsIgnoreCase(SoapElementsExtractorUtil.ENCRYPTION_METHOD_ALGORITHM_ECC)) {
            return SecurityProfile.ECC;
        } else {
            LOG.error("No Security Profile can be determined for signature algorithm: [{}] and encryption algorithm: [{}]",
                    signatureAlgorithm, encryptionAlgorithm);
            throw new SecurityProfileException("No Security Profile can be determined for signature algorithm: " + signatureAlgorithm +
                    " and encryption algorithm: " + encryptionAlgorithm);
        }*/
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SecurityProfileMetadata getSecurityProfileMetadata(Node soapSecurityHeader) throws SecurityProfileException {
        //the Security Profile is determined at a later point based on the algorithms extracted from the Security Header
        return new SecurityProfileMetadata(null,
                soapElementsExtractorUtil.getEncryptionAlgorithm(soapSecurityHeader),
                null,
                null,
                soapElementsExtractorUtil.getSignatureAlgorithm(soapSecurityHeader)
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<SecurityProfile> getSecurityProfilesPriorityList(Domain domain) {
        return getDefinedSecurityProfiles(domain);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Boolean areSecurityProfilesConfigured(Domain domain) {
        return getDefinedSecurityProfiles(domain).size() >= 1;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Boolean isLegacySingleAliasKeystoreDefined() {
        return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS) != null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SecurityProfile determineSecurityProfileForMultipleLegsSupport(Domain domain) throws SecurityProfileException {
        boolean areMultipleLegsSupported = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_LEG_CONFIGURATION_SUPPORT_MULTIPLE_LEGS_WITH_DIFFERENT_SECURITY_PROFILES);
        boolean legacySingleAliasKeystore = isLegacySingleAliasKeystoreDefined();
        SecurityProfile determinedSecurityProfile;

        if (areMultipleLegsSupported) {
            if (legacySingleAliasKeystore) {
                throw new SecurityProfileException("Unable to determine the Security Profile for multiple legs support. " +
                        "No Security Profile is defined in domibus.properties. Instead, a legacy certificate alias is present.");
            }

            //get the list of defined SecurityProfiles from domibus.properties
            List<SecurityProfile> definedSecurityProfiles = getDefinedSecurityProfiles(domain);
            if (definedSecurityProfiles.size() == 0) {
                throw new SecurityProfileException("Unable to determine the Security Profile for multiple legs support. " +
                        "No Security Profile is defined in domibus.properties");
            } else if (definedSecurityProfiles.size() == 1) {
                determinedSecurityProfile = definedSecurityProfiles.get(0);
                return determinedSecurityProfile;
            }

            List<SecurityProfile> securityProfilesOrderList = getSecurityProfilesPriorityList(domain);
            determinedSecurityProfile = getTheHighestRankingDefinedSecurityProfile(definedSecurityProfiles, securityProfilesOrderList);
            LOG.info("Determined Security Profile for multiple legs support is [{}]", determinedSecurityProfile.getCode());
            return determinedSecurityProfile;
        }
        throw new SecurityProfileException("No Security Profile can be determined based on the current configuration(PMode and domibus.properties)");
    }


    @Override
    public List<SecurityProfileConfiguration> getSecurityProfileAliasConfigurations(Domain domain) {
        List<SecurityProfileConfiguration> result = new ArrayList<>();

        final List<SecurityProfile> definedSecurityProfiles = getDefinedSecurityProfiles(domain);

        for (SecurityProfile definedSecurityProfile : definedSecurityProfiles) {
            final SecurityProfileConfiguration securityProfileAliasConfiguration = getSecurityProfileConfiguration(domain, definedSecurityProfile);
            result.add(securityProfileAliasConfiguration);
        }

        return result;
    }


    @Override
    public SecurityProfileConfiguration getDefaultRSASecurityProfileAliasConfiguration(Domain domain) {
        SecurityProfileConfiguration result = new SecurityProfileConfiguration();
        result.legacyConfiguration(true);
        result.domain(domain);

        //for the default profile we get the default values from the default RSA profile configuration
        final String securityProfilePropertyName = getSecurityProfilePropertyName("rsa");
        final String securityProfileDescription = domibusPropertyProvider.getProperty(domain, securityProfilePropertyName);
        final SecurityProfile securityProfile = new SecurityProfile("rsa", securityProfileDescription, 1);
        result.securityProfile(securityProfile);

        final Boolean signatureEnabled = domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_SECURITY_SIGNATURE_ENABLED);
        if (signatureEnabled) {
            LOG.debug("Signature is enabled for the default profile");
            result
                    .signatureEnabled(true)
                    .signaturePrivateKeyAlias(domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS))
                    .signaturePrivateKeyPassword(domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD))
                    .encryptionPrivateKeyAlias(domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS))
                    .encryptionPrivateKeyPassword(domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD))
                    .signatureOutKeyIdentifier(domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_SIGNATURE_KEY_IDENTIFIER))
                    .signatureOutSignedParts(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.signature.parts"))
                    .signatureOutSignatureAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.signature.signatureAlgorithm"))
                    .signatureOutDigestAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.signature.digestAlgorithm"))
                    .signatureInSignatureAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.signature.signatureAlgorithm"))
                    .signatureInDigestAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.signature.digestAlgorithm"));
        }

        final Boolean encryptionEnabled = domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_SECURITY_ENCRYPTION_ENABLED);
        if (encryptionEnabled) {
            LOG.debug("Encryption is enabled for the default profile");

            result
                    .encryptionEnabled(true)
                    .encryptionOutKeyIdentifier(domibusPropertyProvider.getProperty(domain,DOMIBUS_SECURITY_ENCRYPTION_KEY_IDENTIFIER))
                    .encryptionOutSymAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.symAlgorithm"))
                    .encryptionOutKeyTransportAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.keyTransportAlgorithm"))
                    .encryptionOutMGFAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.mgfAlgorithm"))
                    .encryptionOutDigestAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.digestAlgorithm"))
                    .encryptionOutEncryptionParts(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.parts"))
                    .encryptionInSymAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.symAlgorithm"))
                    .encryptionInKeyTransportAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.keyTransportAlgorithm"))
                    .encryptionInMGFAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.mgfAlgorithm"))
                    .encryptionInDigestAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.digestAlgorithm"))
            ;
        }
        return result;
    }

    protected SecurityProfileConfiguration getSecurityProfileConfiguration(Domain domain, SecurityProfile definedSecurityProfile) {
        SecurityProfileConfiguration result = new SecurityProfileConfiguration();
        result.securityProfile(definedSecurityProfile);
        result.domain(domain);

        final String securityProfilePropertyName = getSecurityProfilePropertyName(definedSecurityProfile.getCode());

        final Boolean signatureEnabled = domibusPropertyProvider.getBooleanProperty(domain, securityProfilePropertyName + ".signature.enabled");
        if (signatureEnabled) {
            LOG.debug("Signature is enabled for security profile [{}]", definedSecurityProfile.getCode());
            result
                    .signatureEnabled(true)
                    .signaturePrivateKeyAlias(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".key.private.sign.alias"))
                    .signaturePrivateKeyPassword(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".key.private.sign.password"))
                    .encryptionPrivateKeyAlias(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".key.private.decrypt.alias"))
                    .encryptionPrivateKeyPassword(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".key.private.decrypt.password"))
                    .signatureOutKeyIdentifier(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".out.signature.keyIdentifier"))
                    .signatureOutSignedParts(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".out.signature.parts"))
                    .signatureOutSignatureAlgorithm(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".out.signature.signatureAlgorithm"))
                    .signatureOutDigestAlgorithm(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".out.signature.digestAlgorithm"))
                    .signatureInSignatureAlgorithm(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".in.signature.signatureAlgorithm"))
                    .signatureInDigestAlgorithm(domibusPropertyProvider.getProperty(domain, securityProfilePropertyName + ".in.signature.digestAlgorithm"));
        }

        final Boolean encryptionEnabled = domibusPropertyProvider.getBooleanProperty(securityProfilePropertyName + ".encryption.enabled");
        if (encryptionEnabled) {
            LOG.debug("Encryption is enabled for security profile [{}]", definedSecurityProfile.getCode());

            result
                    .encryptionEnabled(true)
                    .encryptionOutKeyIdentifier(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.keyIdentifier"))
                    .encryptionOutSymAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.symAlgorithm"))
                    .encryptionOutKeyTransportAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.keyTransportAlgorithm"))
                    .encryptionOutMGFAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.mgfAlgorithm"))
                    .encryptionOutDigestAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.digestAlgorithm"))
                    .encryptionOutEncryptionParts(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.parts"))
                    //for x25519
                    .encryptionOutKeyAgreementMethod(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.keyAgreementMethod"))
                    .encryptionOutKeyDerivationFunction(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".out.encryption.keyDerivationFunction"))
                    .encryptionInSymAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.symAlgorithm"))
                    .encryptionInKeyTransportAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.keyTransportAlgorithm"))
                    .encryptionInMGFAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.mgfAlgorithm"))
                    .encryptionInDigestAlgorithm(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.digestAlgorithm"))
                    //for x25519
                    .encryptionInKeyAgreementMethod(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.keyAgreementMethod"))
                    .encryptionInKeyDerivationFunction(domibusPropertyProvider.getProperty(domain,securityProfilePropertyName + ".in.encryption.keyDerivationFunction"))
            ;
        }
        return result;
    }

    @Override
    public SecurityProfile getSecurityProfileByName(Domain domain, String securityProfileName) {
        if(StringUtils.isBlank(securityProfileName)) {
            return null;
        }

        final List<SecurityProfile> definedSecurityProfiles = getDefinedSecurityProfiles(domain);
        return definedSecurityProfiles.stream()
                .filter(securityProfile -> securityProfile.getCode().equalsIgnoreCase(securityProfileName))
                .findFirst()
                .orElse(null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<SecurityProfile> getDefinedSecurityProfiles(Domain domain) {
        List<String> domainSecurityProfiles = domibusPropertyProvider.getNestedProperties(domain, DOMIBUS_SECURITY_PROFILE);

        if (CollectionUtils.isEmpty(domainSecurityProfiles)) {
            throw new SecurityProfileException("No Security Profiles defined for domain [" + domain.getCode() + "]");
        }

        List<String> securityProfileNames = domainSecurityProfiles.stream()
                .filter(property -> StringUtils.containsNone(property, "."))
                .collect(Collectors.toList());

        if (CollectionUtils.isEmpty(securityProfileNames)) {
            throw new SecurityProfileException("Security Profiles defined were incorrectly defined for domain [" + domain.getCode() + "]");
        }
        LOG.debug("The following security profiles were found [{}] for domain [{}]", securityProfileNames, domain.getCode());

        final List<SecurityProfile> securityProfiles = securityProfileNames.stream()
                .map(securityProfile -> {
                            String propertyNameSecurityProfileIsEnabled = securityProfileHelper.getSecurityProfilePropertyName(securityProfile, "enabled");
                            final String securityProfileIsEnabled = domibusPropertyProvider.getProperty(propertyNameSecurityProfileIsEnabled);
                            if (BooleanUtils.isTrue(Boolean.valueOf(securityProfileIsEnabled))) {
                                LOG.debug("The security profile [{}] is enabled", securityProfile);
                                String propertyNameSecurityProfileOrder = securityProfileHelper.getSecurityProfilePropertyName(securityProfile, "order");
                                final Integer securityProfileOrder = domibusPropertyProvider.getIntegerProperty(propertyNameSecurityProfileOrder);
                                return new SecurityProfile(securityProfile, securityProfile, securityProfileOrder);
                            } else {
                                LOG.debug("The security profile [{}] is disabled", securityProfile);
                                return null;
                            }

                        }
                )
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(SecurityProfile::getOrder))
                .collect(Collectors.toList());

        LOG.debug("The following security profiles are enabled [{}] for domain [{}]", securityProfiles, domain.getCode());
        return securityProfiles;
    }

    protected String getSecurityProfilePropertyName(String securityProfileCode) {
        return DOMIBUS_SECURITY_PROFILE + "." + securityProfileCode;
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public SecurityProfile getTheHighestRankingDefinedSecurityProfile(List<SecurityProfile> definedSecurityProfilesList, List<SecurityProfile> securityProfilesOrderList)
            throws SecurityProfileException {

        if (securityProfilesOrderList == null) {
            throw new SecurityProfileException("No Security Profiles order list can't be null");
        }

        return securityProfilesOrderList.stream()
                .filter(definedSecurityProfilesList::contains)
                .findFirst()
                .orElseThrow(() -> new SecurityProfileException("No Security Profile from the Security Profiles priority list was defined in domibus.properties"));
    }

}
