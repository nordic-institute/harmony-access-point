package eu.domibus.security;

import eu.domibus.AbstractIT;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.UserDomainService;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthenticationException;
import eu.domibus.api.user.UserState;
import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.core.message.UserMessageSecurityDefaultService;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.security.AuthUtilsImpl;
import eu.domibus.core.user.plugin.AuthenticationDAO;
import eu.domibus.core.user.ui.User;
import eu.domibus.core.user.ui.UserRole;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.UserMessageSampleUtil;
import eu.domibus.web.security.AuthenticationService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_AUTH_UNSECURE_LOGIN_ALLOWED;

@Transactional
@TestPropertySource(properties = {"domibus.auth.unsecureLoginAllowed=false"})
public class PluginUserAuthenticationIT extends AbstractIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PluginUserAuthenticationIT.class);

    private static final String LOGGED_USER = "test_user";

    @Autowired
    UserMessageSecurityDefaultService userMessageSecurityDefaultService;

    @Autowired
    protected AuthenticationService authenticationService;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    @Qualifier("securityAuthenticationDAO")
    private AuthenticationDAO authenticationDAO;

    @Autowired
    private UserDomainService userDomainService;

    @Autowired
    private DomainContextProvider domainProvider;

    @Autowired
    private BCryptPasswordEncoder bcryptEncoder;

    @Autowired
    private AuthUtilsImpl authUtilsImpl;

    @Autowired
    private GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Test
    @Transactional
  //  @WithMockUser(username = "pluginuser", roles = {"AP_ADMIN"})
  //  @WithUserDetails(value = LOGGED_USER, userDetailsServiceBeanName = "testUserDetailService")
    public void checkMessageAuthorizationWithUnsecureLoginAllowed() {
        String originalValue = domibusPropertyProvider.getProperty(DOMIBUS_AUTH_UNSECURE_LOGIN_ALLOWED);

        insertNewPluginUser();
        final UserMessage userMessage = UserMessageSampleUtil.createUserMessage();
        String propertyName ="originalSender";
        authUtilsImpl.setAuthenticationToSecurityContext("pluginUser1", "pwd", AuthRole.ROLE_USER);

        try {
            userMessageSecurityDefaultService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, propertyName);
            Assertions.fail();
        } catch (AuthenticationException ex) {
            LOG.info(ex.getMessage(), ex);
            Assertions.assertTrue(ex.getMessage().contains("You are not allowed to handle this message"));
        }
        domibusPropertyProvider.setProperty(propertyName, originalValue);
    }

    protected void insertNewPluginUser() {
        AuthenticationEntity authenticationEntity = new AuthenticationEntity();
        authenticationEntity.setUserName("pluginUser1");
        authenticationEntity.setPassword(bcryptEncoder.encode("PluginUser@123"));
        authenticationEntity.setAuthRoles("AP_ADMIN");
        final Domain currentDomain = domainProvider.getCurrentDomain();
        authenticationDAO.create(authenticationEntity);

        userDomainService.setDomainForUser(authenticationEntity.getUniqueIdentifier(), currentDomain.getCode());
    }

}
