package eu.domibus.ext.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;

import java.util.HashMap;
import java.util.Map;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class SecurityProfileConfigurationDTO {

    protected DomainDTO domain;
    protected boolean isLegacyConfiguration;

    protected Map<String, String> matchExpression = new HashMap<>();

    protected String signaturePrivateKeyAlias;

    protected String encryptionPrivateKeyAlias;

    protected SecurityProfileDTO securityProfile;

    //properties for the signature eg # ----------------------- RSA Signature -----------------------
    protected boolean signatureEnabled;
    protected boolean usePkiPath;
    protected String signatureOutKeyIdentifier;
    protected String signatureOutSignedParts;
    protected String signatureOutSignatureAlgorithm;
    protected String signatureOutDigestAlgorithm;
    protected String signatureInSignatureAlgorithm;
    protected String signatureInDigestAlgorithm;

    //properties for the encryption eg # ----------------------- RSA Encryption -----------------------
    protected boolean encryptionEnabled;
    protected String encryptionOutKeyIdentifier;
    protected String encryptionOutSymAlgorithm;
    protected String encryptionOutKeyTransportAlgorithm;
    protected String encryptionOutMGFAlgorithm;
    protected String encryptionOutDigestAlgorithm;
    protected String encryptionOutEncryptionParts;
    protected String encryptionInSymAlgorithm;
    protected String encryptionInKeyTransportAlgorithm;
    protected String encryptionInMGFAlgorithm;
    protected String encryptionInDigestAlgorithm;

    //properties for the encryption eg # ------------------ x25519 EdDSA Encryption ------------------
    protected String encryptionOutKeyAgreementMethod;
    protected String encryptionOutKeyDerivationFunction;
    protected String encryptionInKeyAgreementMethod;
    protected String encryptionInKeyDerivationFunction;

    //properties for dynamic discovery
    protected String transportProfile;


    //create builder methods for all fields
    public SecurityProfileConfigurationDTO transportProfile(String transportProfile) {
        this.transportProfile = transportProfile;
        return this;
    }

    public SecurityProfileConfigurationDTO pkiPath(boolean usePkiPath) {
        this.usePkiPath = usePkiPath;
        return this;
    }

    public SecurityProfileConfigurationDTO domain(DomainDTO domain) {
        this.domain = domain;
        return this;
    }

    public SecurityProfileConfigurationDTO signaturePrivateKeyAlias(String alias) {
        this.signaturePrivateKeyAlias = alias;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionPrivateKeyAlias(String alias) {
        this.encryptionPrivateKeyAlias = alias;
        return this;
    }

    public SecurityProfileConfigurationDTO securityProfile(SecurityProfileDTO securityProfile) {
        this.securityProfile = securityProfile;
        return this;
    }

    public SecurityProfileConfigurationDTO signatureEnabled(boolean signatureEnabled) {
        this.signatureEnabled = signatureEnabled;
        return this;
    }

    public SecurityProfileConfigurationDTO signatureOutKeyIdentifier(String signatureOutKeyIdentifier) {
        this.signatureOutKeyIdentifier = signatureOutKeyIdentifier;
        return this;
    }

    public SecurityProfileConfigurationDTO signatureOutSignedParts(String signatureOutSignedParts) {
        this.signatureOutSignedParts = signatureOutSignedParts;
        return this;
    }

    public SecurityProfileConfigurationDTO signatureOutSignatureAlgorithm(String signatureOutSignatureAlgorithm) {
        this.signatureOutSignatureAlgorithm = signatureOutSignatureAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO signatureOutDigestAlgorithm(String signatureOutDigestAlgorithm) {
        this.signatureOutDigestAlgorithm = signatureOutDigestAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO signatureInSignatureAlgorithm(String signatureInSignatureAlgorithm) {
        this.signatureInSignatureAlgorithm = signatureInSignatureAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO matchExpression(Map<String, String> matchExpression) {
        this.matchExpression = matchExpression;
        return this;
    }


    public SecurityProfileConfigurationDTO signatureInDigestAlgorithm(String signatureInDigestAlgorithm) {
        this.signatureInDigestAlgorithm = signatureInDigestAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionEnabled(boolean encryptionEnabled) {
        this.encryptionEnabled = encryptionEnabled;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutKeyIdentifier(String encryptionOutKeyIdentifier) {
        this.encryptionOutKeyIdentifier = encryptionOutKeyIdentifier;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutSymAlgorithm(String encryptionOutSymAlgorithm) {
        this.encryptionOutSymAlgorithm = encryptionOutSymAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutKeyTransportAlgorithm(String encryptionOutKeyTransportAlgorithm) {
        this.encryptionOutKeyTransportAlgorithm = encryptionOutKeyTransportAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutMGFAlgorithm(String encryptionOutMGFAlgorithm) {
        this.encryptionOutMGFAlgorithm = encryptionOutMGFAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutDigestAlgorithm(String encryptionOutDigestAlgorithm) {
        this.encryptionOutDigestAlgorithm = encryptionOutDigestAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutEncryptionParts(String encryptionOutEncryptionParts) {
        this.encryptionOutEncryptionParts = encryptionOutEncryptionParts;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionInSymAlgorithm(String encryptionInSymAlgorithm) {
        this.encryptionInSymAlgorithm = encryptionInSymAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionInKeyTransportAlgorithm(String encryptionInKeyTransportAlgorithm) {
        this.encryptionInKeyTransportAlgorithm = encryptionInKeyTransportAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionInMGFAlgorithm(String encryptionInMGFAlgorithm) {
        this.encryptionInMGFAlgorithm = encryptionInMGFAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionInDigestAlgorithm(String encryptionInDigestAlgorithm) {
        this.encryptionInDigestAlgorithm = encryptionInDigestAlgorithm;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutKeyAgreementMethod(String encryptionOutKeyAgreementMethod) {
        this.encryptionOutKeyAgreementMethod = encryptionOutKeyAgreementMethod;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionOutKeyDerivationFunction(String encryptionOutKeyDerivationFunction) {
        this.encryptionOutKeyDerivationFunction = encryptionOutKeyDerivationFunction;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionInKeyAgreementMethod(String encryptionInKeyAgreementMethod) {
        this.encryptionInKeyAgreementMethod = encryptionInKeyAgreementMethod;
        return this;
    }

    public SecurityProfileConfigurationDTO encryptionInKeyDerivationFunction(String encryptionInKeyDerivationFunction) {
        this.encryptionInKeyDerivationFunction = encryptionInKeyDerivationFunction;
        return this;
    }

    public SecurityProfileConfigurationDTO legacyConfiguration(boolean isLegacyConfiguration) {
        this.isLegacyConfiguration = isLegacyConfiguration;
        return this;
    }

    public boolean isLegacyConfiguration() {
        return isLegacyConfiguration;
    }

    public String getSignaturePrivateKeyAlias() {
        return signaturePrivateKeyAlias;
    }


    public SecurityProfileDTO getSecurityProfile() {
        return securityProfile;
    }

    public boolean isSignatureEnabled() {
        return signatureEnabled;
    }

    public String getSignatureOutKeyIdentifier() {
        return signatureOutKeyIdentifier;
    }

    public String getSignatureOutSignedParts() {
        return signatureOutSignedParts;
    }

    public String getSignatureOutSignatureAlgorithm() {
        return signatureOutSignatureAlgorithm;
    }

    public String getSignatureOutDigestAlgorithm() {
        return signatureOutDigestAlgorithm;
    }

    public String getSignatureInSignatureAlgorithm() {
        return signatureInSignatureAlgorithm;
    }

    public String getSignatureInDigestAlgorithm() {
        return signatureInDigestAlgorithm;
    }

    public boolean isEncryptionEnabled() {
        return encryptionEnabled;
    }

    public String getEncryptionOutKeyIdentifier() {
        return encryptionOutKeyIdentifier;
    }

    public String getEncryptionOutSymAlgorithm() {
        return encryptionOutSymAlgorithm;
    }

    public String getEncryptionOutKeyTransportAlgorithm() {
        return encryptionOutKeyTransportAlgorithm;
    }

    public String getEncryptionOutMGFAlgorithm() {
        return encryptionOutMGFAlgorithm;
    }

    public String getEncryptionOutDigestAlgorithm() {
        return encryptionOutDigestAlgorithm;
    }

    public String getEncryptionOutEncryptionParts() {
        return encryptionOutEncryptionParts;
    }

    public String getEncryptionInSymAlgorithm() {
        return encryptionInSymAlgorithm;
    }

    public String getEncryptionInKeyTransportAlgorithm() {
        return encryptionInKeyTransportAlgorithm;
    }

    public String getEncryptionInMGFAlgorithm() {
        return encryptionInMGFAlgorithm;
    }

    public String getEncryptionInDigestAlgorithm() {
        return encryptionInDigestAlgorithm;
    }

    public String getEncryptionOutKeyAgreementMethod() {
        return encryptionOutKeyAgreementMethod;
    }

    public String getEncryptionOutKeyDerivationFunction() {
        return encryptionOutKeyDerivationFunction;
    }

    public String getEncryptionInKeyAgreementMethod() {
        return encryptionInKeyAgreementMethod;
    }

    public String getEncryptionInKeyDerivationFunction() {
        return encryptionInKeyDerivationFunction;
    }


    public String getEncryptionPrivateKeyAlias() {
        return encryptionPrivateKeyAlias;
    }


    public DomainDTO getDomain() {
        return domain;
    }

    public Map<String, String> getMatchExpression() {
        return matchExpression;
    }

    public boolean isUsePkiPath() {
        return usePkiPath;
    }

    public String getTransportProfile() {
        return transportProfile;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("domain", domain)
                .append("isLegacyConfiguration", isLegacyConfiguration)
                .append("matchExpression", matchExpression)
                .append("signaturePrivateKeyAlias", signaturePrivateKeyAlias)
                .append("encryptionPrivateKeyAlias", encryptionPrivateKeyAlias)
                .append("securityProfile", securityProfile)
                .append("signatureEnabled", signatureEnabled)
                .append("usePkiPath", usePkiPath)
                .append("signatureOutKeyIdentifier", signatureOutKeyIdentifier)
                .append("signatureOutSignedParts", signatureOutSignedParts)
                .append("signatureOutSignatureAlgorithm", signatureOutSignatureAlgorithm)
                .append("signatureOutDigestAlgorithm", signatureOutDigestAlgorithm)
                .append("signatureInSignatureAlgorithm", signatureInSignatureAlgorithm)
                .append("signatureInDigestAlgorithm", signatureInDigestAlgorithm)
                .append("encryptionEnabled", encryptionEnabled)
                .append("encryptionOutKeyIdentifier", encryptionOutKeyIdentifier)
                .append("encryptionOutSymAlgorithm", encryptionOutSymAlgorithm)
                .append("encryptionOutKeyTransportAlgorithm", encryptionOutKeyTransportAlgorithm)
                .append("encryptionOutMGFAlgorithm", encryptionOutMGFAlgorithm)
                .append("encryptionOutDigestAlgorithm", encryptionOutDigestAlgorithm)
                .append("encryptionOutEncryptionParts", encryptionOutEncryptionParts)
                .append("encryptionInSymAlgorithm", encryptionInSymAlgorithm)
                .append("encryptionInKeyTransportAlgorithm", encryptionInKeyTransportAlgorithm)
                .append("encryptionInMGFAlgorithm", encryptionInMGFAlgorithm)
                .append("encryptionInDigestAlgorithm", encryptionInDigestAlgorithm)
                .append("encryptionOutKeyAgreementMethod", encryptionOutKeyAgreementMethod)
                .append("encryptionOutKeyDerivationFunction", encryptionOutKeyDerivationFunction)
                .append("encryptionInKeyAgreementMethod", encryptionInKeyAgreementMethod)
                .append("encryptionInKeyDerivationFunction", encryptionInKeyDerivationFunction)
                .append("transportProfile", transportProfile)
                .toString();
    }
}
