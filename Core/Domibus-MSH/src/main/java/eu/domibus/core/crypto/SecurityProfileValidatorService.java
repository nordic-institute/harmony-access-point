package eu.domibus.core.crypto;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.pki.CertificateAlgoType;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.*;
import eu.domibus.core.crypto.dto.ValidationCertificateInfo;
import eu.domibus.core.util.DomibusEncryptionException;
import eu.domibus.core.util.WarningUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY;
import static java.lang.String.format;

/**
 * Validates keystore and truststore certificates
 *
 * @author Lucian FURCA
 * @since 5.1
 */
@Service
public class SecurityProfileValidatorService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileValidatorService.class);

    protected final DomibusPropertyProvider domibusPropertyProvider;
    protected final SecurityProfileService securityProfileService;
    protected final SecurityProfileHelper securityProfileHelper;
    protected final MessageSecurityPartsParser messageSecurityPartsParser;

    public SecurityProfileValidatorService(DomibusPropertyProvider domibusPropertyProvider,
                                           SecurityProfileService securityProfileService,
                                           SecurityProfileHelper securityProfileHelper,
                                           MessageSecurityPartsParser messageSecurityPartsParser) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.securityProfileService = securityProfileService;
        this.securityProfileHelper = securityProfileHelper;
        this.messageSecurityPartsParser = messageSecurityPartsParser;
    }

    /**
     * Parses all the SecurityProfiles configurations defined in domibus.properties, checks that for each of them an alias
     * is present in the store(keystore/truststore) and validates that it's type is correct
     *
     * @param securityProfileAliasConfigurations the Security Profile configurations list for all the aliases defined in domibus.properties
     * @param store                              the domain's store(keystore/truststore)
     * @param storeType                          the type of store: keystore/truststore
     */
    public List<ValidationIssue> validateConfiguredCertificates(List<SecurityProfileConfiguration> securityProfileAliasConfigurations, KeyStore store, StoreType storeType) {
        List<ValidationIssue> issues = new ArrayList<>();
        securityProfileAliasConfigurations.forEach(
                securityProfileAliasConfiguration -> {
                    List<ValidationIssue> validationIssues = checkIfConfiguredCertificateIsPresentInTheStoreAndIfIsItValid(securityProfileAliasConfiguration, store, storeType);
                    addValidationIssues(issues, validationIssues);
                }
        );

        List<ValidationIssue> errorIssues = issues.stream().filter(issue -> issue.getLevel() == ValidationIssue.Level.ERROR).toList();
        if (!errorIssues.isEmpty()) {
            String errors = errorIssues.stream().map(ValidationIssue::getMessage).collect(Collectors.joining(", "));
            throw new CertificateException(DomibusCoreErrorCode.DOM_005, "One or more configured certificates are not valid, see the issues list for details: " + errors);
        }

        return issues;
    }

    private List<ValidationIssue> checkIfConfiguredCertificateIsPresentInTheStoreAndIfIsItValid(SecurityProfileConfiguration securityProfileAliasConfiguration, KeyStore store, StoreType storeType) {
        List<ValidationIssue> issues = new ArrayList<>();

        if (BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY))) {
            LOG.debug("Security Profile certificate aliases are not currently validated in dynamic discovery mode");
            return issues;
        }

        if (securityProfileAliasConfiguration.isSignatureEnabled()) {
            String signatureAlias = securityProfileAliasConfiguration.getSignaturePrivateKeyAlias();
            addValidationIssues(issues, doCheckIfConfiguredCertificateIsPresentInTheStoreAndIfItIsValid(securityProfileAliasConfiguration, store, storeType, signatureAlias));
        }
        if (securityProfileAliasConfiguration.isEncryptionEnabled()) {
            String decryptionPrivateKeyAlias = securityProfileAliasConfiguration.getEncryptionPrivateKeyAlias();
            addValidationIssues(issues, doCheckIfConfiguredCertificateIsPresentInTheStoreAndIfItIsValid(securityProfileAliasConfiguration, store, storeType, decryptionPrivateKeyAlias));
        }

        return issues;
    }

    private List<ValidationIssue> doCheckIfConfiguredCertificateIsPresentInTheStoreAndIfItIsValid(SecurityProfileConfiguration securityProfileAliasConfiguration, KeyStore store, StoreType storeType, String signatureAlias) {
        SecurityProfile securityProfile = securityProfileAliasConfiguration.getSecurityProfile();
        X509Certificate certificate;
        try {
            certificate = (X509Certificate) store.getCertificate(signatureAlias);
        } catch (KeyStoreException e) {
            String exceptionMessage = format("Error getting alias [%s] from keystore with type [%s]: exception: %s", signatureAlias, storeType, e.getMessage());
            throw new CertificateException(DomibusCoreErrorCode.DOM_005, exceptionMessage);
        }

        List<ValidationIssue> issues = new ArrayList<>();
        if (certificate == null) {
            String exceptionMessage = format("Alias [%s] which is defined in the properties file does not exist in the [%s]", signatureAlias, storeType);
            addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.WARNING);
            return issues;
        }

        if (securityProfileAliasConfiguration.isLegacyConfiguration()) {
            addValidationIssues(issues, validateLegacyAliasCertificateType(certificate.getPublicKey().getAlgorithm(), signatureAlias, storeType));
        } else {
            addValidationIssues(issues, validateCertificateType(signatureAlias, certificate, securityProfile, storeType));
        }

        return issues;
    }

    /**
     * Extracts the CertificatePurpose from the given alias
     *
     * @param alias the alias from the store
     * @return the CertificatePurpose name extracted from the alias definition
     * @throws CertificateException if the certificate purpose can't be extracted from the alias
     */
    private CertificatePurpose getCertificatePurposeFromAlias(String alias) {
        if (securityProfileHelper.areSecurityProfilesDisabled()) {
            LOG.debug("Security profiles are disabled, skipping certificate purpose extraction from alias [{}]", alias);
            return null;
        }
        CertificatePurpose certificatePurpose = securityProfileService.extractCertificatePurpose(alias);
        if (certificatePurpose == null) {
            String exceptionMessage = format("Could not extract certificate purpose from alias [%s]. Available purposes are sign, encrypt, decrypt", alias);
            throw new CertificateException(DomibusCoreErrorCode.DOM_005, exceptionMessage);
        }
        return certificatePurpose;
    }

    protected List<ValidationIssue> validateCertificateType(String alias, X509Certificate certificate, SecurityProfile securityProfile, StoreType storeType) {
        List<ValidationIssue> issues = new ArrayList<>();

        final String publicKeyAlgorithm = certificate.getPublicKey().getAlgorithm().toUpperCase();
        String certificateAlgorithm = CertificateAlgoType.lookupAlgoIdByAlgoName(publicKeyAlgorithm).getCertificateAlgoType();
        if (certificateAlgorithm == null) {
            String exceptionMessage = format("Algorithm for certificate with alias [%s] in [%s] used in security profile: [%s] is null",
                    alias, storeType, securityProfile);
            addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.ERROR);
            return issues;
        }

        CertificatePurpose certificatePurpose = getCertificatePurposeFromAlias(alias);
        if (securityProfile == null || certificatePurpose == null) {
            issues.addAll(validateLegacyAliasCertificateType(certificateAlgorithm, alias, storeType));
            return issues;
        }

        ValidationCertificateInfo validationCertificateInfo = new ValidationCertificateInfo(securityProfile, certificateAlgorithm, certificatePurpose, alias, storeType);

        switch (certificatePurpose) {
            case ENCRYPT:
            case DECRYPT:
                return validateDecryptionCertificateType(validationCertificateInfo);
            case SIGN:
                return validateSigningCertificateType(validationCertificateInfo);
            default:
                String exceptionMessage = format("Invalid naming of alias [%s], it should end with sign or decrypt", alias);
                addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.ERROR);
                return issues;
        }
    }

    private List<ValidationIssue> validateLegacyAliasCertificateType(String certificateAlgorithm, String alias, StoreType storeType) {
        List<ValidationIssue> issues = new ArrayList<>();
        if (!securityProfileHelper.areSecurityProfilesDisabled()) {
            String exceptionMessage = format("Legacy keystore alias [%s] is not defined in [%s]", alias, storeType);
            addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.WARNING);
        }
        if (!certificateAlgorithm.equalsIgnoreCase(CertificateAlgoType.RSA.getCertificateAlgoType())) {
            String exceptionMessage = format("Invalid certificate type with alias: [%s] defined in [%s]", alias, storeType);
            addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.WARNING);
        }
        return issues;
    }

    private List<ValidationIssue> validateDecryptionCertificateType(ValidationCertificateInfo validationCertificateInfo) {
        List<String> acceptedCertificateAlgorithms = new ArrayList<>();

        String propertyNameCertificateDecryptType = securityProfileHelper.getSecurityProfilePropertyName(validationCertificateInfo.getSecurityProfile().getCode(), "key.private.decrypt.type");
        final String decryptTypeCommaSeparated = domibusPropertyProvider.getProperty(propertyNameCertificateDecryptType);
        if (StringUtils.isEmpty(decryptTypeCommaSeparated)) {
            LOG.debug("No decrypt certificate types are defined for profile [{}], skipping validation", validationCertificateInfo.getSecurityProfile().getCode());
            return List.of();
        }
        validationCertificateInfo.setPropertyName(propertyNameCertificateDecryptType);
        acceptedCertificateAlgorithms.addAll(Arrays.asList(StringUtils.split(decryptTypeCommaSeparated, ",")));
        return checkCertificateType(acceptedCertificateAlgorithms, validationCertificateInfo);
    }

    private List<ValidationIssue> validateSigningCertificateType(ValidationCertificateInfo validationCertificateInfo) {
        List<String> acceptedCertificateAlgorithms = new ArrayList<>();

        String propertyNameCertificateSignType = securityProfileHelper.getSecurityProfilePropertyName(validationCertificateInfo.getSecurityProfile().getCode(), "key.private.sign.type");
        final String signTypeCommaSeparated = domibusPropertyProvider.getProperty(propertyNameCertificateSignType);
        if (StringUtils.isEmpty(signTypeCommaSeparated)) {
            LOG.debug("No signature certificate types are defined for profile [{}], skipping validation", validationCertificateInfo.getSecurityProfile().getCode());
            return List.of();
        }
        acceptedCertificateAlgorithms.addAll(Arrays.asList(StringUtils.split(signTypeCommaSeparated, ",")));
        return checkCertificateType(acceptedCertificateAlgorithms, validationCertificateInfo);
    }

    private List<ValidationIssue> checkCertificateType(
            List<String> acceptedCertificateAlgorithms,
            ValidationCertificateInfo validationCertificateInfo) {
        List<ValidationIssue> issues = new ArrayList<>();
        if (validationCertificateInfo.getCertificateAlgorithm() == null) {
            String exceptionMessage = format("Certificate algorithm in [%s] for alias: [%s] used in security profile: [%s] is null. Property name: [%s], Algorithms allowed: [%s]",
                    validationCertificateInfo.getStoreType(),
                    validationCertificateInfo.getAlias(),
                    validationCertificateInfo.getSecurityProfile(),
                    validationCertificateInfo.getPropertyName(),
                    acceptedCertificateAlgorithms);
            addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.ERROR);
        }
        boolean certificateTypeIsAccepted = acceptedCertificateAlgorithms.stream().anyMatch(validationCertificateInfo.getCertificateAlgorithm()::equalsIgnoreCase);
        if (!certificateTypeIsAccepted) {
            String exceptionMessage = format("Invalid [%s] certificate type in [%s] with alias: [%s] used in security profile: [%s]. Property name: [%s], Algorithms allowed: [%s]",
                    validationCertificateInfo.getCertificatePurpose(),
                    validationCertificateInfo.getStoreType(),
                    validationCertificateInfo.getAlias(),
                    validationCertificateInfo.getSecurityProfile(),
                    validationCertificateInfo.getPropertyName(),
                    acceptedCertificateAlgorithms);
            addValidationIssue(issues, exceptionMessage, ValidationIssue.Level.ERROR);
        }
        return issues;
    }

    private void addValidationIssue(List<ValidationIssue> issues, String message, ValidationIssue.Level level) {
        ValidationIssue newIssue = new ValidationIssue(DomibusCoreErrorCode.DOM_005, message, level);
        addIfNotPresent(issues, newIssue);
    }

    private static void addIfNotPresent(List<ValidationIssue> issues, ValidationIssue newIssue) {
        if (issues.stream().noneMatch(issue -> issue.equals(newIssue))) {
            issues.add(newIssue);
        }
    }

    private void addValidationIssues(List<ValidationIssue> issues, List<ValidationIssue> newIssues) {
        newIssues.forEach(issue -> addIfNotPresent(issues, issue));
    }

    public void validateSecurityProfileConfiguration(SecurityProfileConfiguration securityProfileConfiguration) {
        // if the security profile configuration appears invalid, we log a warning but we don't throw an exception
        // (because this particular configuration might not even be used at runtime)
        if (securityProfileConfiguration.isEncryptionEnabled()) {
            final MessageSecurityParts encryptionInParts = messageSecurityPartsParser.parseMessageParts(securityProfileConfiguration.getEncryptionInEncryptionParts());
            validateEncryptionParts(encryptionInParts, "in", securityProfileConfiguration.getSecurityProfile());

            final MessageSecurityParts encryptionOutParts = messageSecurityPartsParser.parseMessageParts(securityProfileConfiguration.getEncryptionOutEncryptionParts());
            validateEncryptionParts(encryptionOutParts, "out", securityProfileConfiguration.getSecurityProfile());
        }
    }

    private void validateEncryptionParts(MessageSecurityParts encryptionParts, String encryptionPartsType, SecurityProfile securityProfile) {
        if (encryptionParts != null && CollectionUtils.isNotEmpty(encryptionParts.getElementParts())) {
            for (ElementPart elementPart : encryptionParts.getElementParts()) {
                try {
                    validateEncryptionPartSupported(elementPart);
                } catch (DomibusPropertyException e) {
                    LOG.warn(WarningUtil.warnOutput("Unsupported [" + encryptionPartsType + "] encryption part in security profile ["
                            + securityProfile.getCode() + "]: " + e.getMessage()));
                }
            }
        }
    }

    private void validateEncryptionPartSupported(ElementPart elementPart) {
        // currently we don't support encryption of the entire body Element, only of its Content
        if (elementPart.getPrefix().equalsIgnoreCase("Element")
                && elementPart.getLocalName().equalsIgnoreCase("Body")
                && elementPart.getNamespace().equalsIgnoreCase("http://www.w3.org/2003/05/soap-envelope")) {
            throw new DomibusPropertyException("Encryption of the entire Body element is not supported, only encryption of its Content is supported. Invalid encryption part: " + elementPart.getFormatted() + ". Use {Content}{http://www.w3.org/2003/05/soap-envelope}Body instead.");
        }
    }
}
