package eu.domibus.plugin.fs.worker;

import eu.domibus.ext.exceptions.AuthenticationExtException;
import eu.domibus.ext.exceptions.DomibusErrorCode;
import eu.domibus.ext.services.AuthenticationExtService;
import eu.domibus.ext.services.DomibusConfigurationExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.fs.property.FSPluginProperties;
import org.springframework.stereotype.Service;

@Service
public class FSAuthenticationService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FSAuthenticationService.class);

    protected FSPluginProperties fsPluginProperties;
    protected DomibusConfigurationExtService domibusConfigurationExtService;
    protected AuthenticationExtService authenticationExtService;

    public FSAuthenticationService(FSPluginProperties fsPluginProperties,
                                   DomibusConfigurationExtService domibusConfigurationExtService,
                                   AuthenticationExtService authenticationExtService) {
        this.fsPluginProperties = fsPluginProperties;
        this.domibusConfigurationExtService = domibusConfigurationExtService;
        this.authenticationExtService = authenticationExtService;
    }

    /**
     * It will check authentication username and password presence
     *
     * @param domain
     */
    public void authenticateForDomain(String domain) throws AuthenticationExtException {

        if (!domibusConfigurationExtService.isSecuredLoginRequired()) {
            LOG.trace("Skip authentication for domain [{}]", domain);
            return;
        }

        // this is used only here, so it's clear that it's not done somewhere else
        String user = fsPluginProperties.getAuthenticationUser(domain);
        if (user == null) {
            LOG.error("Authentication User not defined for domain [{}]", domain);
            throw new AuthenticationExtException(DomibusErrorCode.DOM_002, "Authentication User not defined for domain [" + domain + "]");
        }

        String password = fsPluginProperties.getAuthenticationPassword(domain);
        if (password == null) {
            LOG.error("Authentication Password not defined for domain [{}]", domain);
            throw new AuthenticationExtException(DomibusErrorCode.DOM_002, "Authentication Password not defined for domain [" + domain + "]");
        }

        authenticationExtService.basicAuthenticate(user, password);
    }
}
