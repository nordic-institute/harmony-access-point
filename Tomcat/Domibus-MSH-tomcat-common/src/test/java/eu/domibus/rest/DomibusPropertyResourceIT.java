package eu.domibus.rest;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.property.DomibusProperty;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.core.property.DomibusPropertiesFilter;
import eu.domibus.core.property.DomibusPropertyResourceHelper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;


public class DomibusPropertyResourceIT extends AbstractTomcatTestIT {

    @Autowired
    DomibusPropertyResourceHelper domibusPropertyResourceHelper;

    @Test
    public void testFind() {
        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName("title");
        filter.setShowDomain(true);
        filter.setWritable(true);

        List<DomibusProperty> list = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertTrue(list.size() > 0);

        filter.setName("domibus.ui.title.name");
        List<DomibusProperty> list2 = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertEquals(1, list2.size());
    }

    @Test
    public void testSet() {

        String name = DOMIBUS_UI_TITLE_NAME;

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(true);
        filter.setWritable(true);

        List<DomibusProperty> list = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertEquals(1, list.size());

        String originalValue = list.get(0).getValue();
        String newValue = originalValue + "MODIFIED";

        try {
            domibusPropertyResourceHelper.setPropertyValue(name, true, newValue);

            list = domibusPropertyResourceHelper.getAllProperties(filter);
            Assertions.assertEquals(1, list.size());

            String actualValue = list.get(0).getValue();
            Assertions.assertEquals(newValue, actualValue);
        } finally {
            // leave the shared context as found: the title is asserted by other suites
            domibusPropertyResourceHelper.setPropertyValue(name, true, originalValue);
        }
    }

    @Test
    public void testSetCronExpression() {

        String name = DOMIBUS_RETENTION_WORKER_CRON_EXPRESSION;
        String newValue = "0 0/5 * * * ?"; // every 5 minutes

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(true);
        filter.setWritable(true);

        domibusPropertyResourceHelper.setPropertyValue(name, true, newValue);

        List<DomibusProperty> list = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertEquals(1, list.size());

        String actualValue = list.get(0).getValue();
        Assertions.assertEquals(newValue, actualValue);
    }

    @Test
    public void testSetConcurrency() {
        String name = DOMIBUS_PULL_QUEUE_CONCURENCY;

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(true);
        filter.setWritable(true);

        String newValue = "1-1";

        domibusPropertyResourceHelper.setPropertyValue(name, true, newValue);

        List<DomibusProperty> list = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertEquals(1, list.size());
        String actualValue = list.get(0).getValue();
        Assertions.assertEquals(newValue, actualValue);

        //wrong value
        list = domibusPropertyResourceHelper.getAllProperties(filter);
        String oldValue = list.get(0).getValue();
        String wrongValue = "1-1-";

        try {
            domibusPropertyResourceHelper.setPropertyValue(name, true, wrongValue);
        } catch (DomibusPropertyException ex) {
            list = domibusPropertyResourceHelper.getAllProperties(filter);
            Assertions.assertEquals(1, list.size());
            actualValue = list.get(0).getValue();
            Assertions.assertEquals(oldValue, actualValue);
        }
    }

    @Test
    public void testSetNumeric() {
        String name = DOMIBUS_ALERT_CERT_EXPIRED_DURATION_DAYS;

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(true);
        filter.setWritable(true);

        //correct value
        String newValue = "-15";

        domibusPropertyResourceHelper.setPropertyValue(name, true, newValue);

        List<DomibusProperty> list = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertEquals(1, list.size());
        String actualValue = list.get(0).getValue();
        Assertions.assertEquals(newValue, actualValue);

        //correct value
        newValue = "-0.23";

        domibusPropertyResourceHelper.setPropertyValue(name, true, newValue);

        list = domibusPropertyResourceHelper.getAllProperties(filter);
        Assertions.assertEquals(1, list.size());
        actualValue = list.get(0).getValue();
        Assertions.assertEquals(newValue, actualValue);
        
        //wrong value
        list = domibusPropertyResourceHelper.getAllProperties(filter);
        String oldValue = list.get(0).getValue();
        String wrongValue = "11q";

        try {
            domibusPropertyResourceHelper.setPropertyValue(name, true, wrongValue);
        } catch (DomibusPropertyException ex) {
            list = domibusPropertyResourceHelper.getAllProperties(filter);
            Assertions.assertEquals(1, list.size());
            actualValue = list.get(0).getValue();
            Assertions.assertEquals(oldValue, actualValue);
        }
    }

    @Test
    public void testGetProperty() {
        DomibusProperty prop = domibusPropertyResourceHelper.getProperty(DOMIBUS_UI_TITLE_NAME);
        Assertions.assertNotNull(prop);
        Assertions.assertEquals(DOMIBUS_UI_TITLE_NAME, prop.getMetadata().getName());
    }
}
