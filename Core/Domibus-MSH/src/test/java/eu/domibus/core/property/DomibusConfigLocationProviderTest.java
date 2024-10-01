package eu.domibus.core.property;

import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.servlet.ServletContext;

/**
 * @author Cosmin Baciu
 * @since 4.2
 */
@ExtendWith(JMockitExtension.class)
public class DomibusConfigLocationProviderTest {

    @Tested
    DomibusConfigLocationProvider domibusConfigLocationProvider;

    @Test
    public void getDomibusConfigLocation(@Injectable ServletContext servletContext) {
        String systemConfigLocation = "systemConfigLocation";

        new MockUp<System>() {
            @Mock
            String getProperty(String key) {
                return systemConfigLocation;
            }
        };


        Assertions.assertTrue(domibusConfigLocationProvider.getDomibusConfigLocation().contains(systemConfigLocation));
    }
}
