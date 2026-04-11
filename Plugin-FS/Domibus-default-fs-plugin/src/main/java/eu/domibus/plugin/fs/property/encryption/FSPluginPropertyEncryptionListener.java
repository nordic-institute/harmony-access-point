package eu.domibus.plugin.fs.property.encryption;

import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.ext.services.*;
import eu.domibus.plugin.encryption.PluginPropertyEncryptionListener;
import eu.domibus.plugin.fs.property.FSPluginProperties;
import org.springframework.stereotype.Service;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@Service
public class FSPluginPropertyEncryptionListener extends PluginPropertyEncryptionListenerAbstract
        implements PluginPropertyEncryptionListener {

    protected FSPluginProperties propertyProvider;
    protected DomibusConfigurationExtService domibusConfigurationExtService;

    public FSPluginPropertyEncryptionListener(FSPluginProperties propertyProvider,
                                              PasswordEncryptionExtService pluginPasswordEncryptionService,
                                              DomibusConfigurationExtService domibusConfigurationExtService,
                                              DomibusPropertyExtService domibusPropertyExtService) {
        super(pluginPasswordEncryptionService, domibusPropertyExtService);

        this.propertyProvider = propertyProvider;
        this.domibusConfigurationExtService = domibusConfigurationExtService;
    }

    @Override
    protected PluginPasswordEncryptionContext getDomainPasswordEncryptionContextDomain(DomainDTO domain) {
        return new FSPluginDomainPasswordEncryptionContext(propertyProvider, domibusConfigurationExtService, pluginPasswordEncryptionService, domain);
    }

    @Override
    protected PluginPasswordEncryptionContext getGlobalPasswordEncryptionContext() {
        return new FSPluginGlobalPasswordEncryptionContext(propertyProvider, domibusConfigurationExtService, pluginPasswordEncryptionService);
    }

}
