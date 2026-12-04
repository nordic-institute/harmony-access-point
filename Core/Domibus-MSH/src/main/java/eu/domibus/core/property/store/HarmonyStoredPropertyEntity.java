package eu.domibus.core.property.store;

import eu.domibus.api.audit.envers.RevisionLogicalName;
import eu.domibus.api.model.AbstractBaseEntity;
import org.hibernate.envers.Audited;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.Table;

/**
 * UI-owned configuration row: the durable, cluster-shared store of admin-edited property values,
 * one row per {@code (domainCode, propertyName)}. Row existence is the UI-ownership signal: reset
 * deletes the row, set-to-empty keeps the row with an empty value (the column forbids null so empty
 * needs no sentinel). Single-tenancy rows carry the sentinel domain code {@code -global-}.
 *
 * <p>Audited through Envers (revisions in {@code TB_REV_INFO}).
 */
@Entity
@Audited(withModifiedFlag = false)
@RevisionLogicalName("Configuration property")
@Table(name = "HARMONY_AP_CONFIG")
@NamedQueries({
        @NamedQuery(name = "HarmonyStoredProperty.findByKey",
                query = "FROM HarmonyStoredPropertyEntity c WHERE c.domainCode = :DOMAIN_CODE AND c.propertyName = :PROPERTY_NAME"),
        @NamedQuery(name = "HarmonyStoredProperty.findAll",
                query = "FROM HarmonyStoredPropertyEntity c"),
        @NamedQuery(name = "HarmonyStoredProperty.countEncryptedRows",
                query = "SELECT COUNT(c) FROM HarmonyStoredPropertyEntity c WHERE c.propertyValue LIKE 'ENC(%'"),
})
public class HarmonyStoredPropertyEntity extends AbstractBaseEntity {

    @Column(name = "DOMAIN_CODE", length = 64, nullable = false)
    private String domainCode;

    @Column(name = "PROPERTY_NAME", length = 512, nullable = false)
    private String propertyName;

    @Column(name = "PROPERTY_VALUE", length = 4000, nullable = false)
    private String propertyValue;

    public String getDomainCode() {
        return domainCode;
    }

    public void setDomainCode(String domainCode) {
        this.domainCode = domainCode;
    }

    public String getPropertyName() {
        return propertyName;
    }

    public void setPropertyName(String propertyName) {
        this.propertyName = propertyName;
    }

    public String getPropertyValue() {
        return propertyValue;
    }

    public void setPropertyValue(String propertyValue) {
        this.propertyValue = propertyValue;
    }
}
