package eu.domibus.core.user.plugin;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.UserDomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthType;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.core.alerts.service.PluginUserAlertsServiceImpl;
import eu.domibus.core.converter.AuthCoreMapper;
import eu.domibus.core.user.plugin.security.PluginUserSecurityPolicyManager;
import eu.domibus.core.user.plugin.security.password.PluginUserPasswordHistoryDao;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * @author Ion Perpegel
 * @since 4.0
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "DataFlowIssue"})
@ExtendWith(JMockitExtension.class)
public class PluginUserServiceImplTest {

    @Tested
    private PluginUserServiceImpl pluginUserService;

    @Injectable
    @Qualifier("securityAuthenticationDAO")
    private AuthenticationDAO securityAuthenticationDAO;

    @Injectable
    private BCryptPasswordEncoder bcryptEncoder;

    @Injectable
    private UserDomainService userDomainService;

    @Injectable
    private DomainContextProvider domainProvider;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    PluginUserAlertsServiceImpl userAlertsService;

    @Injectable
    private PluginUserSecurityPolicyManager userSecurityPolicyManager;

    @Injectable
    PluginUserPasswordHistoryDao pluginUserPasswordHistoryDao;

    @Injectable
    private AuthCoreMapper authCoreMapper;

    @Test
    void testUpdateUsersWithDuplicateName() {
        AuthenticationEntity user1 = new AuthenticationEntity();
        user1.setUserName("username1");
        AuthenticationEntity user2 = new AuthenticationEntity();
        user2.setUserName("username1");

        List<AuthenticationEntity> addedUsers = Arrays.asList(user1, user2);
        List<AuthenticationEntity> updatedUsers = new ArrayList<>();
        List<AuthenticationEntity> removedUsers = new ArrayList<>();

        Assertions.assertThrows(UserManagementException.class, () -> pluginUserService.updateUsers(addedUsers, updatedUsers, removedUsers));
    }

    @Test
    void testUpdateUsersWithDuplicateCertificateId() {
        AuthenticationEntity user1 = new AuthenticationEntity();
        user1.setCertificateId("aaa");
        AuthenticationEntity user2 = new AuthenticationEntity();
        user2.setCertificateId("aaa");

        List<AuthenticationEntity> addedUsers = Arrays.asList(user1, user2);
        List<AuthenticationEntity> updatedUsers = new ArrayList<>();
        List<AuthenticationEntity> removedUsers = new ArrayList<>();

        Assertions.assertThrows(UserManagementException.class, () -> pluginUserService.updateUsers(addedUsers, updatedUsers, removedUsers));
    }

    @Test()
    public void testUpdateUsers() {
        Domain currentDomain = new Domain("d1", "D1");

        AuthenticationEntity added_user = new AuthenticationEntity();
        added_user.setCertificateId("added_user");
        added_user.setAuthRoles("ROLE_ADMIN");
        List<AuthenticationEntity> addedUsers = Collections.singletonList(added_user);

        AuthenticationEntity updated_user = new AuthenticationEntity();
        updated_user.setCertificateId("updated_user");
        updated_user.setAuthRoles("ROLE_ADMIN");
        List<AuthenticationEntity> updatedUsers = Collections.singletonList(updated_user);

        AuthenticationEntity deleted_user = new AuthenticationEntity();
        updated_user.setCertificateId("deleted_user");
        updated_user.setAuthRoles("ROLE_ADMIN");
        List<AuthenticationEntity> removedUsers = Collections.singletonList(deleted_user);

        new Expectations() {{
            domainProvider.getCurrentDomain();
            result = currentDomain;
        }};

        pluginUserService.updateUsers(addedUsers, updatedUsers, removedUsers);

        new Verifications() {{
            pluginUserService.insertNewUser(added_user, currentDomain);
            times = 1;

            pluginUserService.updateUser(updated_user);
            times = 1;

            pluginUserService.deleteUser(deleted_user);
            times = 1;
        }};
    }

    @Test()
    public void createFilterMapTest() {
        AuthType authType = AuthType.BASIC;
        AuthRole authRole = AuthRole.ROLE_ADMIN;
        String originalUser = "originalUser1";
        String userName = "userName1";

        Map<String, Object> filters = pluginUserService.createFilterMap(authType, authRole, originalUser, userName);

        Assertions.assertEquals("BASIC", filters.get("authType"));
        Assertions.assertEquals("ROLE_ADMIN", filters.get("authRoles"));
        Assertions.assertEquals("originalUser1", filters.get("originalUser"));
    }

    @Test()
    public void triggerPasswordAlertsTest() {
        pluginUserService.triggerPasswordAlerts(() -> false);

        new Verifications() {{
            userAlertsService.triggerPasswordExpirationEvents((BooleanSupplier)any);
            times = 1;
        }};
    }

    @Test()
    public void reactivateSuspendedUsersTest() {
        pluginUserService.reactivateSuspendedUsers(() -> false);

        new Verifications() {{
            userSecurityPolicyManager.reactivateSuspendedUsers((BooleanSupplier)any);
            times = 1;
        }};
    }

    @Test
    public void testInsertNewUser(@Injectable AuthenticationEntity added_user,
                                  @Injectable Domain currentDomain) {

        final String userName = "user1";
        final String password = "Domibus-111";

        new Expectations() {{
            added_user.getUserName();
            result = userName;
            added_user.getPassword();
            result = password;
            bcryptEncoder.encode(password);
            result = "encodedPassword";
        }};

        pluginUserService.insertNewUser(added_user, currentDomain);

        new Verifications() {{

            userSecurityPolicyManager.validateComplexity(userName, password);
            times = 1;

            securityAuthenticationDAO.create(added_user);
            times = 1;

            userDomainService.setDomainForUser(added_user.getUniqueIdentifier(), currentDomain.getCode());
            times = 1;
        }};
    }

    @Test
    public void testInsertNewUserWhenInvalidPassword(@Injectable AuthenticationEntity added_user,
                                                     @Injectable Domain currentDomain) {

        final String userName = "admin";
        final String password = "Domibus";
        final String domain = "default";
        final String id = "id";
        final String errorMessage = "The password of admin user does not meet the minimum complexity requirements";

        new Expectations() {{
            added_user.getUserName();
            result = userName;
            added_user.getPassword();
            result = password;
            userSecurityPolicyManager.validateComplexity(userName, password);
            result = new DomibusCoreException(DomibusCoreErrorCode.DOM_001, errorMessage);
        }};

        try {
            pluginUserService.insertNewUser(added_user, currentDomain);
            Assertions.fail();
        } catch (DomibusCoreException e) {
            Assertions.assertEquals(e.getError(), DomibusCoreErrorCode.DOM_001);
        }

        new Verifications() {{

            userSecurityPolicyManager.validateComplexity(userName, password);
            times = 1;

            securityAuthenticationDAO.create(added_user);
            times = 0;

            bcryptEncoder.encode(password);
            times = 0;

            userDomainService.setDomainForUser(id, domain);
            times = 0;
        }};
    }

    @Test
    public void checkUsers_duplicateUserNames(@Injectable AuthenticationEntity user,
                                              @Injectable AuthenticationEntity nonDuplicate,
                                              @Injectable AuthenticationEntity duplicate) {
        // GIVEN
        final String duplicateUserName = "duplicateUserName";
        new Expectations() {{
            user.getUserName();
            result = duplicateUserName;
            duplicate.getUserName();
            result = duplicateUserName;
        }};

        // WHEN
        UserManagementException userManagementException = Assertions.assertThrows(UserManagementException.class,
                () -> pluginUserService.checkUsers(Arrays.asList(user, duplicate), new ArrayList<>()));

        Assertions.assertEquals("[DOM_001]:Cannot add user duplicateUserName more than once.", userManagementException.getMessage());

    }

    @Test
    public void checkUsers_duplicateCertificateIds(@Injectable AuthenticationEntity user,
                                                   @Injectable AuthenticationEntity nonDuplicate,
                                                   @Injectable AuthenticationEntity duplicate) {
        // GIVEN
        final String duplicateCertificateId = "duplicateCertificateId";
        new Expectations() {{
            user.getCertificateId();
            result = duplicateCertificateId;
            duplicate.getCertificateId();
            result = duplicateCertificateId;
        }};

        // WHEN
        UserManagementException userManagementException = Assertions.assertThrows(UserManagementException.class,
                () -> pluginUserService.checkUsers(Arrays.asList(user, duplicate), new ArrayList<>()));
        Assertions.assertEquals("[DOM_001]:Cannot add user with certificate duplicateCertificateId more than once.", userManagementException.getMessage());

    }

    @Test
    public void checkUsers_nonAdminPluginUsersAddedWithoutOriginalUser(@Injectable AuthenticationEntity adminUser,
                                                                       @Injectable AuthenticationEntity validUser,
                                                                       @Injectable AuthenticationEntity nonValidUser) {
        // GIVEN
        new Expectations() {{
            adminUser.getAuthRoles();
            result = AuthRole.ROLE_ADMIN.name();
            adminUser.getUserName();
            result = "adminUser";
            validUser.getUserName();
            result = "validUser";
            validUser.getAuthRoles();
            result = AuthRole.ROLE_USER.name();
            validUser.getOriginalUser();
            result = "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1";
            nonValidUser.getUserName();
            result = "nonValidUser";
            nonValidUser.getAuthRoles();
            result = AuthRole.ROLE_USER.name();
        }};

        // WHEN
        UserManagementException userManagementException = Assertions.assertThrows(UserManagementException.class,
                () -> pluginUserService.checkUsers(Arrays.asList(adminUser, validUser, nonValidUser), new ArrayList<>()));

        Assertions.assertEquals("[DOM_001]:Cannot add or update the user nonValidUser having the ROLE_USER role without providing the original user value.", userManagementException.getMessage());

    }

    @Test
    public void checkUsers_nonAdminPluginUsersUpdatedWithoutOriginalUser(@Injectable AuthenticationEntity adminUser,
                                                                         @Injectable AuthenticationEntity validUser,
                                                                         @Injectable AuthenticationEntity nonValidUser) {
        // GIVEN
        new Expectations() {{
            adminUser.getAuthRoles();
            result = AuthRole.ROLE_ADMIN.name();
            validUser.getAuthRoles();
            result = AuthRole.ROLE_USER.name();
            validUser.getOriginalUser();
            result = "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1";
            nonValidUser.getUserName();
            result = "nonValidUser";
            nonValidUser.getAuthRoles();
            result = AuthRole.ROLE_USER.name();
        }};

        // WHEN
        UserManagementException userManagementException = Assertions.assertThrows(UserManagementException.class,
                () -> pluginUserService.checkUsers(new ArrayList<>(), Arrays.asList(adminUser, validUser, nonValidUser)));

        Assertions.assertEquals("[DOM_001]:Cannot add or update the user nonValidUser having the ROLE_USER role without providing the original user value.", userManagementException.getMessage());

    }

    @Test
    public void checkUsers_InvalidUserName_SplChar(@Injectable AuthenticationEntity addedUser) {
        new Expectations() {{
            addedUser.getUserName();
            result = "AdminUser!1234";
        }};

        UserManagementException userManagementException = Assertions.assertThrows(UserManagementException.class,
                () -> pluginUserService.checkUsers(Collections.singletonList(addedUser), new ArrayList<>()));

        Assertions.assertEquals("[DOM_001]:Plugin User username contains unsupported characters. Allowed characters are: letters (a-z, A-Z), digits (0-9), and the symbols '.', '@', '_' and '-'.", userManagementException.getMessage());

    }

    @Test
    public void checkUsers_InvalidUserName_length(@Injectable AuthenticationEntity addedUser) {
        new Expectations() {{
            addedUser.getUserName();
            result = "Ad1";
        }};

        UserManagementException userManagementException = Assertions.assertThrows(UserManagementException.class,
                () -> pluginUserService.checkUsers(Collections.singletonList(addedUser), new ArrayList<>()));
        Assertions.assertEquals("[DOM_001]:Plugin User username should be between 4 and 255 characters long.", userManagementException.getMessage());
    }

    @Test
    public void checkUsers_InvalidOriginalUserPattern(@Injectable AuthenticationEntity addedUser) {
        String testOriginalUser = "urn:oasis:names:tc:ebcore:partyid-type:test1";
        new Expectations() {{
            addedUser.getUserName();
            result = "User_1234";
            addedUser.getAuthRoles();
            result = AuthRole.ROLE_USER.name();
            addedUser.getOriginalUser();
            result = testOriginalUser;

        }};

        pluginUserService.checkUsers(Collections.singletonList(addedUser), new ArrayList<>());
    }


}