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
    public SecurityProfile extractSecurityProfile(List<SecurityProfile> securityProfiles, String alias) {
        final String securityProfileCode = StringUtils.substringAfterLast(StringUtils.substringBeforeLast(alias, "_"), "_").toLowerCase();
        return securityProfiles.stream()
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

 /*   *//**
     * {@inheritDoc}
     *//*
    @Override
    public List<SecurityProfile> getSecurityProfilesPriorityList(Domain domain) {
        return getDefinedSecurityProfiles(domain);
    }*/

    /**
     * {@inheritDoc}
     */
    @Override
    public Boolean isLegacySingleAliasKeystoreDefined() {
        return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS) != null;
    }

/*    *//**
     * {@inheritDoc}
     *//*
    @Override
    public SecurityProfile determineSecurityProfileForMultipleLegsSupport(Domain domain) throws SecurityProfileException {

        boolean legacySingleAliasKeystore = isLegacySingleAliasKeystoreDefined();
        SecurityProfile determinedSecurityProfile;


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
    }*/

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
