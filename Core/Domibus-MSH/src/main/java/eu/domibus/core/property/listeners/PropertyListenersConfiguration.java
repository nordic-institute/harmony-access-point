package eu.domibus.core.property.listeners;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.web.multipart.DynamicMultipartResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_FILE_UPLOAD_MAX_SIZE;

/**
 * @author Ion Perpegel
 * @since 4.2
 */
@Configuration
public class PropertyListenersConfiguration {

    protected DomibusPropertyProvider domibusPropertyProvider;

    public PropertyListenersConfiguration(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Bean("multipartResolver")
    public DynamicMultipartResolver multipartResolver(DomibusPropertyProvider domibusPropertyProvider) {
        //Global DOMIBUS_FILE_UPLOAD_MAX_SIZE property value is used here
        int size = domibusPropertyProvider.getIntegerProperty(DOMIBUS_FILE_UPLOAD_MAX_SIZE);
        return new DynamicMultipartResolver(size);
    }

}
