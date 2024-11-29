package eu.domibus.core.crypto;

import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.api.security.SecurityProfileMetadata;
import eu.domibus.api.util.SoapElementsExtractorUtil;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.ws.algorithm.DomibusAlgorithmSuiteLoader;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.apache.neethi.Policy;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.policy.model.AlgorithmSuite;
import org.springframework.stereotype.Service;
import org.w3c.dom.Node;

import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Provides services needed by the Security Profiles feature
 * @author Lucian FURCA
 * @since 5.1
 */
@Service
public class SecurityProfileServiceImpl implements SecurityProfileService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileServiceImpl.class);
    protected final DomibusAlgorithmSuiteLoader domibusAlgorithmSuiteLoader;

    protected final PolicyService policyService;

    protected final PModeProvider pModeProvider;

    protected final MultiDomainCryptoService multiDomainCertificateProvider;

    protected final DomainContextProvider domainContextProvider;

    protected final SoapElementsExtractorUtil soapElementsExtractorUtil;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public SecurityProfileServiceImpl(DomibusAlgorithmSuiteLoader domibusAlgorithmSuiteLoader,
                                      PolicyService policyService,
                                      PModeProvider pModeProvider,
                                      MultiDomainCryptoService multiDomainCertificateProvider,
                                      DomainContextProvider domainContextProvider,
                                      SoapElementsExtractorUtil soapElementsExtractorUtil,
                                      DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusAlgorithmSuiteLoader = domibusAlgorithmSuiteLoader;
        this.policyService = policyService;
        this.pModeProvider = pModeProvider;
        this.multiDomainCertificateProvider = multiDomainCertificateProvider;
        this.domainContextProvider = domainContextProvider;
        this.soapElementsExtractorUtil = soapElementsExtractorUtil;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Override
    public boolean isSecurityPolicySet(String policyFromSecurity, SecurityProfile securityProfile, String legName) throws PModeException {
        Policy policy;
        try {
            policy = policyService.parsePolicy("policies/" + policyFromSecurity, securityProfile);
        } catch (final ConfigurationException e) {
            String message = String.format("Error retrieving policy for leg [%s]", legName);
            throw new PModeException(DomibusCoreErrorCode.DOM_002, message);
        }

        return !policyService.isNoSecurityPolicy(policy);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getSecurityAlgorithm(String policyFromSecurity, SecurityProfile securityProfile, String legName) throws PModeException {
        if (!isSecurityPolicySet(policyFromSecurity, securityProfile, legName)) {
            return null;
        }

        if (securityProfile == null) {
            LOG.info("The leg configuration contains no security profile info so the default RSA_SHA256 algorithm is used.");
            securityProfile = SecurityProfile.RSA;
        }
        final AlgorithmSuite.AlgorithmSuiteType algorithmSuiteType = domibusAlgorithmSuiteLoader.getAlgorithmSuiteType(securityProfile);
        return algorithmSuiteType.getAsymmetricSignature();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getCertificateAliasForPurpose(String partyName, SecurityProfile securityProfile, CertificatePurpose certificatePurpose) {
        switch (certificatePurpose) {
            case SIGN:
            case ENCRYPT:
            case DECRYPT:
                return getSecurityProfileAlias(partyName, securityProfile, certificatePurpose);
            default:
                throw new DomibusCertificateException("Invalid certificate usage [" + certificatePurpose +"]");
        }
    }

    private String getSecurityProfileAlias(String partyName, SecurityProfile securityProfile, CertificatePurpose certificatePurpose) {
        String alias = partyName;
        if (securityProfile != null) {
            alias = partyName + "_" + StringUtils.lowerCase(securityProfile.getProfile()) + "_" + certificatePurpose.getCertificatePurpose().toLowerCase();
        }
        LOG.info("The following alias was determined for [{}]ing: [{}]", certificatePurpose.getCertificatePurpose().toLowerCase(), alias);
        return alias;
    }

    @Override
    public CertificatePurpose extractCertificatePurpose(String alias) {
        return CertificatePurpose.lookupByName(StringUtils.substringAfterLast(alias, "_").toUpperCase());
    }

    @Override
    public SecurityProfile extractSecurityProfile(String alias) {
        return SecurityProfile.lookupByName(StringUtils.substringAfterLast(StringUtils.substringBeforeLast(alias,"_"), "_").toUpperCase());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void checkIfAcknowledgmentSigningCertificateIsInTheTrustStore(final SecurityProfile securityProfile, UserMessage userMessage) {
        String acknowledgementSenderName;
        try {
            acknowledgementSenderName = pModeProvider.findReceiverParty(userMessage);
        } catch (EbMS3Exception e) {
            String exceptionMessage = String.format("Error while retrieving senderParty from UserMessage: %s", e.getMessage());
            throw new ConfigurationException(exceptionMessage);
        }

        String aliasForSigning = getCertificateAliasForPurpose(acknowledgementSenderName, securityProfile, CertificatePurpose.SIGN);

        try {
            X509Certificate cert = multiDomainCertificateProvider.getCertificateFromTruststore(domainContextProvider.getCurrentDomain(), aliasForSigning);
            if (cert == null) {
                String exceptionMessage = String.format("Signing certificate for sender [%s] could not be found in the TrustStore", acknowledgementSenderName);
                throw new eu.domibus.api.security.CertificateException(DomibusCoreErrorCode.DOM_005, exceptionMessage);
            }
        } catch (KeyStoreException e) {
            String exceptionMessage = String.format("Failed to get signing certificate for sender [%s] from truststore: %s", acknowledgementSenderName, e.getMessage());
            throw new eu.domibus.api.security.CertificateException(DomibusCoreErrorCode.DOM_005, exceptionMessage);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SecurityProfile getSecurityProfileBasedOnMessageAlgorithms(String signatureAlgorithm, String encryptionAlgorithm) throws SecurityProfileException {
        //TODO: EDELIVERY-13521: extend getSecurityProfileBasedOnMessageAlgorithms to use all data inside securityProfileMetadata
        if (signatureAlgorithm.equalsIgnoreCase(WSS4JConstants.RSA_SHA256) &&
                encryptionAlgorithm.equalsIgnoreCase(SoapElementsExtractorUtil.ENCRYPTION_METHOD_ALGORITHM_RSA)) {
            return SecurityProfile.RSA;
        } else if (signatureAlgorithm.equalsIgnoreCase(WSS4JConstants.ECDSA_SHA256) &&
                encryptionAlgorithm.equalsIgnoreCase(SoapElementsExtractorUtil.ENCRYPTION_METHOD_ALGORITHM_ECC)) {
            return SecurityProfile.ECC;
        }
        else {
            LOG.error("No Security Profile can be determined for signature algorithm: [{}] and encryption algorithm: [{}]",
                    signatureAlgorithm, encryptionAlgorithm);
            throw new SecurityProfileException("No Security Profile can be determined for signature algorithm: " + signatureAlgorithm +
                    " and encryption algorithm: " + encryptionAlgorithm);
        }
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
    public List<SecurityProfile> getSecurityProfilesPriorityList() {
        List<String> profilesList = domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_SECURITY_PROFILE_ORDER);

        if (profilesList.size() == 0) {
            LOG.debug("The property {} was not specified in the properties file", DOMIBUS_SECURITY_PROFILE_ORDER);
            return null;
        }

        return profilesList.stream()
                .map(SecurityProfile::valueOf)
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Boolean areSecurityProfilesConfigured() {
        return getDefinedSecurityProfiles().size() >= 1;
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
    public SecurityProfile getHighestRankingConfiguredSecurityProfile() throws SecurityProfileException {
        if (isLegacySingleAliasKeystoreDefined()) {
            LOG.info("Legacy single keystore alias is defined");
            return null;
        }
        return retrieveHighestRankingConfiguredSecurityProfile();
    }

    private SecurityProfile retrieveHighestRankingConfiguredSecurityProfile() {
        SecurityProfile configuredSecurityProfile;

        //get the list of defined SecurityProfiles from domibus.properties
        List<SecurityProfile> definedSecurityProfiles = getDefinedSecurityProfiles();
        if (definedSecurityProfiles.size() == 0) {
            throw new SecurityProfileException("Unable to find a configured Security Profile. " +
                    "No Security Profile is defined in domibus.properties");
        } else if (definedSecurityProfiles.size() == 1) {
            configuredSecurityProfile = definedSecurityProfiles.get(0);
            return configuredSecurityProfile;
        }

        List<SecurityProfile> securityProfilesOrderList = getSecurityProfilesPriorityList();
        configuredSecurityProfile = getTheHighestRankingDefinedSecurityProfile(definedSecurityProfiles, securityProfilesOrderList);
        LOG.info("The configured Security Profile is [{}]", configuredSecurityProfile.getProfile());

        return configuredSecurityProfile;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<SecurityProfile> getDefinedSecurityProfiles() {
        List<SecurityProfile> configuredSecurityProfiles = new ArrayList<>();
        String rsaAlias = domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEY_PRIVATE_RSA_SIGN_ALIAS);
        if (StringUtils.isNotEmpty(rsaAlias)) {
            configuredSecurityProfiles.add(SecurityProfile.RSA);
        }
        String eccAlias = domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEY_PRIVATE_ECC_SIGN_ALIAS);
        if (StringUtils.isNotEmpty(eccAlias)) {
            configuredSecurityProfiles.add(SecurityProfile.ECC);
        }

        return configuredSecurityProfiles;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SecurityProfile getTheHighestRankingDefinedSecurityProfile(List<SecurityProfile> definedSecurityProfilesList, List<SecurityProfile> securityProfilesOrderList)
            throws SecurityProfileException {

        if (securityProfilesOrderList == null) {
            throw new SecurityProfileException("The Security Profiles order list (domibus.security.profile.order) from domibus.properties can't be null");
        }

        return securityProfilesOrderList.stream()
                .filter(definedSecurityProfilesList::contains)
                .findFirst()
                .orElseThrow(() -> new SecurityProfileException("No Security Profile specified in the Security Profiles priority list(domibus.security.profile.order) was defined in domibus.properties"));
    }

    @Override
    public SecurityProfile getSecurityProfile(Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata) {
        SecurityProfile securityProfile = null;
        SecurityProfileMetadata securityProfileMetadata = ebms3MessagingWithSecurityProfileMetadata.getSecurityProfileMetadata();
        if (securityProfileMetadata != null) {
            //TODO: EDELIVERY-13521: extend getSecurityProfileBasedOnMessageAlgorithms to use all data inside securityProfileMetadata
            securityProfile = getSecurityProfileBasedOnMessageAlgorithms(securityProfileMetadata.getSignatureMethod(),
                    securityProfileMetadata.getEncryptionMethod());
        }
        if (securityProfile == null) {
            boolean areMultipleLegsSupported = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_LEG_CONFIGURATION_SUPPORT_MULTIPLE_LEGS_WITH_DIFFERENT_SECURITY_PROFILES);
            if (areMultipleLegsSupported) {
                securityProfile = getHighestRankingConfiguredSecurityProfile();
            }
        }
        return securityProfile;
    }

}
