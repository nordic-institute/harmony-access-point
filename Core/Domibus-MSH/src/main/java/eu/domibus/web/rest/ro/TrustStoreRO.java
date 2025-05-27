package eu.domibus.web.rest.ro;

import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;

import java.util.Date;
import java.util.List;

/**
 * @author Thomas Dussart
 * @since 3.3
 */
public class TrustStoreRO {

    private String name;
    private String subject;
    private String issuer;
    private Date validFrom;
    private Date validUntil;
    private String fingerprints;
    // TODO IB do we still need this?
    private int certificateExpiryAlertDays;
    private String serialNumber;
    private String subjectKeyIdentifier;
    private List<String> errors;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public Date getValidFrom() {
        return validFrom;
    }

    public void setValidFrom(Date validFrom) {
        this.validFrom = validFrom;
    }

    public Date getValidUntil() {
        return validUntil;
    }

    public void setValidUntil(Date validUntil) {
        this.validUntil = validUntil;
    }

    public String getFingerprints() {
        return fingerprints;
    }

    public void setFingerprints(String fingerprints) {
        this.fingerprints = fingerprints;
    }

    public int getCertificateExpiryAlertDays() {
        return certificateExpiryAlertDays;
    }

    public void setCertificateExpiryAlertDays(int certificateExpiryAlertDays) {
        this.certificateExpiryAlertDays = certificateExpiryAlertDays;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public TrustStoreRO setSerialNumber(String serialNumber) {
        this.serialNumber = serialNumber;
        return this;
    }

    public String getSubjectKeyIdentifier() {
        return subjectKeyIdentifier;
    }

    public TrustStoreRO setSubjectKeyIdentifier(String subjectKeyIdentifier) {
        this.subjectKeyIdentifier = subjectKeyIdentifier;
        return this;
    }

    public List<String> getErrors() {
        return errors;
    }

    public TrustStoreRO setErrors(List<String> errors) {
        this.errors = errors;
        return this;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;

        if (o == null || getClass() != o.getClass()) return false;

        TrustStoreRO that = (TrustStoreRO) o;

        return new EqualsBuilder()
                .append(name, that.name)
                .append(subject, that.subject)
                .append(issuer, that.issuer)
                .append(validFrom, that.validFrom)
                .append(validUntil, that.validUntil)
                .append(fingerprints, that.fingerprints)
                .append(serialNumber, that.serialNumber)
                .append(subjectKeyIdentifier, that.subjectKeyIdentifier)
                .append(errors, that.errors)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37)
                .append(name)
                .append(subject)
                .append(issuer)
                .append(validFrom)
                .append(validUntil)
                .append(fingerprints)
                .append(serialNumber)
                .append(subjectKeyIdentifier)
                .append(errors)
                .toHashCode();
    }
}
