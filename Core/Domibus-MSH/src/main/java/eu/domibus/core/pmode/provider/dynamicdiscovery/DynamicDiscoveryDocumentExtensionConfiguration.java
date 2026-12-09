package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.dynamicdiscovery.core.extension.impl.oasis10.OasisSMP10Extension;
import eu.europa.ec.dynamicdiscovery.core.extension.impl.oasis20.OasisSMP20Extension;
import eu.europa.ec.dynamicdiscovery.core.extension.impl.peppol.PeppolSMPExtension;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;

import java.util.List;

@Configuration
public class DynamicDiscoveryDocumentExtensionConfiguration {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryDocumentExtensionConfiguration.class);

    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    @Bean("oasisSMP10Extension")
    public OasisSMP10Extension oasisSMP10Extension(List<String> services) {
        return new OasisSMP10Extension.Builder()
                .addNaptrServices(services.toArray(new String[0]))
                .build();
    }

    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    @Bean("oasisSMP20Extension")
    public OasisSMP20Extension oasisSMP20Extension(List<String> services) {
        return new OasisSMP20Extension.Builder()
                .addNaptrServices(services.toArray(new String[0]))
                .build();
    }

    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    @Bean("peppolSMPExtension")
    public PeppolSMPExtension peppolSMPExtension(List<String> services) {
        return new PeppolSMPExtension.Builder()
                .addNaptrServices(services.toArray(new String[0]))
                .build();
    }


}
