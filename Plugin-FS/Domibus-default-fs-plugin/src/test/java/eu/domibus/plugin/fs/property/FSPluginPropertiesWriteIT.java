package eu.domibus.plugin.fs.property;

import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.plugin.fs.AbstractFSPluginTestIT;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;

import static eu.domibus.plugin.fs.property.FSPluginPropertiesMetadataManagerImpl.DOMAIN_ENABLED;

/**
 * @author Ion Perpegel
 * @since 5.1
 */
class FSPluginPropertiesWriteIT extends AbstractFSPluginTestIT {

    @Autowired
    FSPluginProperties fsPluginProperties;

    @Autowired
    DataSource dataSource;

    /**
     * A plugin property write must land as a durable store row, which the provider read-back alone
     * does not prove. Queried through the datasource (the store table itself) so the assertion
     * holds durable truth without coupling this plugin test to the core persistence classes. The
     * query names the general schema, the store's durable home, because a raw pool connection sits
     * on whatever schema it was left at.
     */
    private String storedRowValue(String propertyName) {
        String generalSchema = System.getProperty(DomainService.GENERAL_SCHEMA_PROPERTY);
        List<String> values = new JdbcTemplate(dataSource).queryForList(
                "SELECT PROPERTY_VALUE FROM " + generalSchema + ".HARMONY_AP_CONFIG WHERE DOMAIN_CODE = ? AND PROPERTY_NAME = ?",
                String.class, "default", propertyName);
        return values.isEmpty() ? null : values.get(0);
    }

    @Test
    void testKnownPropertyValue() {
        final String domainDefault = "default";
        final String propertyName1 = FSPluginPropertiesMetadataManagerImpl.PAYLOAD_ID;
        final String propertyName2 = FSPluginPropertiesMetadataManagerImpl.SENT_ACTION;
        final String oldPropertyValue1 = "cid:message";
        final String oldPropertyValue2 = "delete";
        final String newPropertyValue1 = "new-property-value1";
        final String newPropertyValue2 = "new-property-value2";

        // test get value
        String value1 = fsPluginProperties.getKnownPropertyValue(domainDefault, propertyName1);
        String value2 = fsPluginProperties.getKnownPropertyValue(domainDefault, propertyName2);

        Assertions.assertEquals(oldPropertyValue1, value1);
        Assertions.assertEquals(oldPropertyValue2, value2);

        // test set value: the new value resolves back through the provider (persisted to the store)
        fsPluginProperties.setKnownPropertyValue(domainDefault, propertyName1, newPropertyValue1, false);
        fsPluginProperties.setKnownPropertyValue(domainDefault, propertyName2, newPropertyValue2, true);

        value1 = fsPluginProperties.getKnownPropertyValue(domainDefault, propertyName1);
        value2 = fsPluginProperties.getKnownPropertyValue(domainDefault, propertyName2);

        Assertions.assertEquals(newPropertyValue1, value1);
        Assertions.assertEquals(newPropertyValue2, value2);

        // the write is durable: a store row holds the new value
        Assertions.assertEquals(newPropertyValue1, storedRowValue(propertyName1));
        Assertions.assertEquals(newPropertyValue2, storedRowValue(propertyName2));

        // reset context
        fsPluginProperties.setKnownPropertyValue(domainDefault, propertyName1, oldPropertyValue1, false);
        fsPluginProperties.setKnownPropertyValue(domainDefault, propertyName2, oldPropertyValue2, true);
    }

    @Test
    void testDisableDomain() {
        DomibusPropertyException ex = Assertions.assertThrows(DomibusPropertyException.class, () -> fsPluginProperties.setKnownPropertyValue(DOMAIN_ENABLED, "false"));
        Assertions.assertEquals("Cannot disable the plugin [backendFSPlugin] on domain [default] because there won't remain any enabled plugins.",
                ex.getCause().getMessage());
    }
}
