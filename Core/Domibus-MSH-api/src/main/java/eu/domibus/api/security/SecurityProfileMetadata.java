package eu.domibus.api.security;

import java.util.Objects;

/**
 * Keeps all security message data needed to determine the SecurityProfile, together with the determined SecurityProfile
 *
 * @author Lucian FURCA
 * @since 5.2
 */
public class SecurityProfileMetadata {
    private SecurityProfile securityProfile;

    private String encryptionMethod;

    private String agreementMethod;

    private String keyDerivationMethod;

    private String signatureMethod;

    public SecurityProfileMetadata(SecurityProfile securityProfile, String encryptionMethod, String agreementMethod, String keyDerivationMethod, String signatureMethod) {
        this.securityProfile = securityProfile;
        this.encryptionMethod = encryptionMethod;
        this.agreementMethod = agreementMethod;
        this.keyDerivationMethod = keyDerivationMethod;
        this.signatureMethod = signatureMethod;
    }

    public SecurityProfile getSecurityProfile() {
        return securityProfile;
    }

    public void setSecurityProfile(SecurityProfile securityProfile) {
        this.securityProfile = securityProfile;
    }

    public String getEncryptionMethod() {
        return encryptionMethod;
    }

    public void setEncryptionMethod(String encryptionMethod) {
        this.encryptionMethod = encryptionMethod;
    }

    public String getAgreementMethod() {
        return agreementMethod;
    }

    public void setAgreementMethod(String agreementMethod) {
        this.agreementMethod = agreementMethod;
    }

    public String getKeyDerivationMethod() {
        return keyDerivationMethod;
    }

    public void setKeyDerivationMethod(String keyDerivationMethod) {
        this.keyDerivationMethod = keyDerivationMethod;
    }

    public String getSignatureMethod() {
        return signatureMethod;
    }

    public void setSignatureMethod(String signatureMethod) {
        this.signatureMethod = signatureMethod;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SecurityProfileMetadata that = (SecurityProfileMetadata) o;
        return securityProfile == that.securityProfile && Objects.equals(encryptionMethod, that.encryptionMethod) && Objects.equals(agreementMethod, that.agreementMethod) && Objects.equals(keyDerivationMethod, that.keyDerivationMethod) && Objects.equals(signatureMethod, that.signatureMethod);
    }

    @Override
    public int hashCode() {
        return Objects.hash(securityProfile, encryptionMethod, agreementMethod, keyDerivationMethod, signatureMethod);
    }

    @Override
    public String toString() {
        return "SecurityProfileMetadata{" +
                "securityProfile=" + securityProfile +
                ", encryptionMethod='" + encryptionMethod + '\'' +
                ", agreementMethod='" + agreementMethod + '\'' +
                ", keyDerivationMethod='" + keyDerivationMethod + '\'' +
                ", signatureMethod='" + signatureMethod + '\'' +
                '}';
    }
}
