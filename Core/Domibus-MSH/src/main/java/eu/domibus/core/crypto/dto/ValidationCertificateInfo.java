package eu.domibus.core.crypto.dto;

import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.core.crypto.StoreType;

public class ValidationCertificateInfo {

   private String certificateAlgorithm;
   private CertificatePurpose certificatePurpose;
   private String alias;
   private SecurityProfile securityProfile;
   private StoreType storeType;
    private String propertyName;

    public ValidationCertificateInfo(SecurityProfile securityProfile, String certificateAlgorithm,
                                     CertificatePurpose certificatePurpose, String alias, StoreType storeType) {
        this.securityProfile = securityProfile;
        this.certificateAlgorithm = certificateAlgorithm;
        this.certificatePurpose = certificatePurpose;
        this.alias = alias;
        this.storeType = storeType;
    }

    public String getCertificateAlgorithm() {
        return certificateAlgorithm;
    }

    public void setCertificateAlgorithm(String certificateAlgorithm) {
        this.certificateAlgorithm = certificateAlgorithm;
    }

    public CertificatePurpose getCertificatePurpose() {
        return certificatePurpose;
    }

    public void setCertificatePurpose(CertificatePurpose certificatePurpose) {
        this.certificatePurpose = certificatePurpose;
    }

    public String getAlias() {
        return alias;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }

    public SecurityProfile getSecurityProfile() {
        return securityProfile;
    }

    public void setSecurityProfile(SecurityProfile securityProfile) {
        this.securityProfile = securityProfile;
    }

    public StoreType getStoreType() {
        return storeType;
    }

    public void setStoreType(StoreType storeType) {
        this.storeType = storeType;
    }

    public void setPropertyName(String propertyName) {
        this.propertyName = propertyName;
    }

    public String getPropertyName() {
        return propertyName;
    }
}
