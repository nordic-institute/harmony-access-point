package eu.domibus.api.security;

import org.apache.commons.lang3.builder.EqualsBuilder;

import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * @author Thomas Dussart
 * @since 3.3
 */

public class TrustStoreEntry {

    private String name;
    private String subject;
    private String issuer;
    private Date validFrom;
    private Date validUntil;
    private String fingerprints;
    private int certificateExpiryAlertDays;
    private String serialNumber;
    private String subjectKeyIdentifier;
    private List<String> errors;


    public TrustStoreEntry(String name, String subject, String issuer, Date validFrom, Date validUntil) {
        this.name = name;
        this.subject = subject;
        this.issuer = issuer;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
    }

    public TrustStoreEntry() {
    }

    public String getName() {
        return name;
    }

    public String getSubject() {
        return subject;
    }

    public String getIssuer() {
        return issuer;
    }

    public Date getValidFrom() {
        return validFrom;
    }

    public Date getValidUntil() { return validUntil; }

    public String getFingerprints() {
        return fingerprints;
    }

    public void setFingerprints(String fingerprints) {
        this.fingerprints = fingerprints;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public void setValidFrom(Date validFrom) {
        this.validFrom = validFrom;
    }

    public void setValidUntil(Date validUntil) {
        this.validUntil = validUntil;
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

    public void setSerialNumber(String serialNumber) {
        this.serialNumber = serialNumber;
    }

    public String getSubjectKeyIdentifier() {
        return subjectKeyIdentifier;
    }

    public void setSubjectKeyIdentifier(String subjectKeyIdentifier) {
        this.subjectKeyIdentifier = subjectKeyIdentifier;
    }

    public List<String> getErrors() {
        return errors;
    }

    public TrustStoreEntry setErrors(List<String> errors) {
        this.errors = errors;
        return this;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) return true;
        if (!(o instanceof TrustStoreEntry)) return false;

        final TrustStoreEntry entry = (TrustStoreEntry) o;

        return new EqualsBuilder()
                .append(name, entry.name)
                .append(subject, entry.subject)
                .append(issuer, entry.issuer)
                .append(validFrom, entry.validFrom)
                .append(validUntil, entry.validUntil)
                .append(fingerprints, entry.fingerprints)
                .append(certificateExpiryAlertDays, entry.certificateExpiryAlertDays)
                .append(serialNumber, entry.serialNumber)
                .append(subjectKeyIdentifier, entry.subjectKeyIdentifier)
                .append(errors, entry.errors)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, subject, issuer, validFrom, validUntil, fingerprints, certificateExpiryAlertDays, serialNumber, subjectKeyIdentifier, errors);
    }

    @Override
    public String toString() {
        return "storeEntry{" +
                "name='" + name + '\'' +
                ", subject='" + subject + '\'' +
                ", issuer='" + issuer + '\'' +
                ", validFrom=" + validFrom +
                ", validUntil=" + validUntil +
                ", fingerprints='" + fingerprints + '\'' +
                ", certificateExpiryAlertDays=" + certificateExpiryAlertDays +
                ", serialNumber='" + serialNumber + '\'' +
                ", subjectKeyIdentifier='" + subjectKeyIdentifier + '\'' +
                ", errors=" + errors +
                '}';
    }
}
