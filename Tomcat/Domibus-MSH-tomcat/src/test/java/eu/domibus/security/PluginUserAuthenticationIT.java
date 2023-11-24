package eu.domibus.security;

import eu.domibus.AbstractIT;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthenticationException;
import eu.domibus.api.security.BasicAuthentication;
import eu.domibus.core.message.UserMessageSecurityDefaultService;
import eu.domibus.core.security.AuthUtilsImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.UserMessageSampleUtil;
import eu.domibus.web.security.AuthenticationService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;

/**
 * @author soumya
 * @since 5.2
 */
@Transactional
@TestPropertySource(properties = {"domibus.auth.unsecureLoginAllowed=false"})
public class PluginUserAuthenticationIT extends AbstractIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PluginUserAuthenticationIT.class);


    @Autowired
    UserMessageSecurityDefaultService userMessageSecurityDefaultService;

    @Autowired
    protected AuthenticationService authenticationService;

    @Autowired
    private AuthUtilsImpl authUtilsImpl;

    @Test
    @Transactional
    public void checkMessageAuthorizationWithUnsecureLoginAllowed_roleUser_originalSenderMismatch() {

        final UserMessage userMessage = UserMessageSampleUtil.createUserMessage();
        String propertyName = "originalSender";
        setBasicAuthentication_RoleUser_invalidOriginalUser();

        try {
            userMessageSecurityDefaultService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, propertyName);
            Assertions.fail();
        } catch (AuthenticationException ex) {
            LOG.info(ex.getMessage(), ex);
            Assertions.assertTrue(ex.getMessage().contains("You are not allowed to handle this message"));
        }
    }

    @Test
    @Transactional
    public void checkMessageAuthorizationWithUnsecureLoginAllowed_roleUser_validOriginalSender() {

        final UserMessage userMessage = UserMessageSampleUtil.createUserMessage();
        String propertyName = "originalSender";
        setBasicAuthentication_RoleUser_validOriginalSender();
        userMessageSecurityDefaultService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, propertyName);

    }

    private static void setBasicAuthentication_RoleUser_invalidOriginalUser() {
        BasicAuthentication authentication = new BasicAuthentication("pluginUser1", "pwd");
        authentication.setAuthenticated(true);
        authentication.setAuthorityList(Collections.singleton(new SimpleGrantedAuthority(AuthRole.ROLE_USER.name())));
        authentication.setOriginalUser("urn:oasis:names:tc:ebcore:partyid-type:unregistered:C3");
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static void setBasicAuthentication_RoleUser_validOriginalSender() {
        BasicAuthentication authentication = new BasicAuthentication("pluginUser1", "pwd");
        authentication.setAuthenticated(true);
        authentication.setAuthorityList(Collections.singleton(new SimpleGrantedAuthority(AuthRole.ROLE_USER.name())));
        authentication.setOriginalUser("urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1");
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static void setBasicAuthentication_RoleUser_validFinalRecipient() {
        BasicAuthentication authentication = new BasicAuthentication("pluginUser1", "pwd");
        authentication.setAuthenticated(true);
        authentication.setAuthorityList(Collections.singleton(new SimpleGrantedAuthority(AuthRole.ROLE_USER.name())));
        authentication.setOriginalUser("urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4");
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    @Test
    @Transactional
    public void checkMessageAuthorizationWithUnsecureLoginAllowed_roleUser_finalRecipientMismatch() {
        final UserMessage userMessage = UserMessageSampleUtil.createUserMessage();
        String propertyName = "finalRecipient";
        setBasicAuthentication_RoleUser_invalidOriginalUser();

        try {
            userMessageSecurityDefaultService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, propertyName);
            Assertions.fail();
        } catch (AuthenticationException ex) {
            LOG.info(ex.getMessage(), ex);
            Assertions.assertTrue(ex.getMessage().contains("You are not allowed to handle this message"));
        }
    }

    @Test
    @Transactional
    public void checkMessageAuthorizationWithUnsecureLoginAllowed_roleUser_validFinalRecipient() {
        final UserMessage userMessage = UserMessageSampleUtil.createUserMessage();
        String propertyName = "finalRecipient";
        setBasicAuthentication_RoleUser_validFinalRecipient();
        userMessageSecurityDefaultService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, propertyName);
    }

    @Test
    @Transactional
    public void checkMessageAuthorizationWithUnsecureLoginAllowed_adminUser() {
        final UserMessage userMessage = UserMessageSampleUtil.createUserMessage();
        String propertyName = "finalRecipient";
        authUtilsImpl.setAuthenticationToSecurityContext("pluginUser1", "PluginUser@123", AuthRole.ROLE_ADMIN);

        userMessageSecurityDefaultService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, propertyName);
    }
}
