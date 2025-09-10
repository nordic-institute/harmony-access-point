package eu.domibus.core.cxf;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.ebms3.ws.attachment.AttachmentCleanupInterceptor;
import eu.domibus.core.ssl.offload.SslOffloadService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.Bus;
import org.apache.cxf.bus.spring.BusExtensionPostProcessor;
import org.apache.cxf.bus.spring.BusWiringBeanFactoryPostProcessor;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.ws.addressing.EndpointReferenceType;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;

import java.io.IOException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CXF_CACHED_OUTPUT_STREAM_CLEANER_DELAY;
import static java.util.Collections.singletonList;

/**
 * @author François Gautier
 * @since 4.2
 */
@Configuration
public class CxfConfiguration {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CxfConfiguration.class);
    private static final String BUS_IO_CACHED_OUTPUT_STREAM_CLEANER_DELAY = "bus.io.CachedOutputStreamCleaner.Delay";

    @Bean(name = Bus.DEFAULT_BUS_ID, destroyMethod = "shutdown")
    public DomibusBus busCore(AttachmentCleanupInterceptor attachmentCleanupInterceptor, DomibusPropertyProvider domibusPropertyProvider) {

        final Long cxfCachedOutputStreamCleanerDelay = domibusPropertyProvider.getLongProperty(DOMIBUS_CXF_CACHED_OUTPUT_STREAM_CLEANER_DELAY);
        LOG.info("Setting the bus.io.CachedOutputStreamCleaner.Delay property to [{}]", cxfCachedOutputStreamCleanerDelay);

        DomibusBus domibusBus = new DomibusBus();
        domibusBus.setOutInterceptors(singletonList(attachmentCleanupInterceptor));
        domibusBus.setOutFaultInterceptors(singletonList(attachmentCleanupInterceptor));
        domibusBus.getProperties().put(BUS_IO_CACHED_OUTPUT_STREAM_CLEANER_DELAY, cxfCachedOutputStreamCleanerDelay);

        return domibusBus;
    }

    //the following beans were migrated from classpath:META-INF/cxf/cxf.xml
    @Bean("attachmentCleanupInterceptor")
    public AttachmentCleanupInterceptor attachmentCleanupInterceptor() {
        return new AttachmentCleanupInterceptor();
    }

    @Bean("org.apache.cxf.bus.spring.BusWiringBeanFactoryPostProcessor")
    public BusWiringBeanFactoryPostProcessor busWiringBeanFactoryPostProcessor() {
        return new BusWiringBeanFactoryPostProcessor();
    }

    @Bean("org.apache.cxf.bus.spring.BusExtensionPostProcessor")
    public BusExtensionPostProcessor jsr250BeanPostProcessor() {
        return new BusExtensionPostProcessor();
    }

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public DomibusURLConnectionHTTPConduit domibusURLConnectionHTTPConduit(DomibusHttpsURLConnectionFactory domibusHttpsURLConnectionFactory,
                                                                           SslOffloadService sslOffloadService,
                                                                           DomibusBus bus,
                                                                           EndpointInfo endpointInfo,
                                                                           EndpointReferenceType target) throws IOException {
        return new DomibusURLConnectionHTTPConduit(domibusHttpsURLConnectionFactory, sslOffloadService, bus, endpointInfo, target);
    }
}
