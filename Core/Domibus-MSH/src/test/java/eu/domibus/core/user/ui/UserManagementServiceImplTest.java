package eu.domibus.core.user.ui;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.UserDomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.security.functions.AuthenticatedFunction;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.core.alerts.service.ConsoleUserAlertsServiceImpl;
import eu.domibus.core.converter.AuthCoreMapper;
import eu.domibus.core.user.UserPersistenceService;
import eu.domibus.core.user.ui.security.ConsoleUserSecurityPolicyManager;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@ExtendWith(JMockitExtension.class)
public class UserManagementServiceImplTest {

    @Tested
    private UserManagementServiceImpl userManagementService;

    @Injectable
    ConsoleUserSecurityPolicyManager userPasswordManager;

    @Injectable
    protected UserDao userDao;

    @Injectable
    UserRoleDao userRoleDao;

    @Injectable
    UserPersistenceService userPersistenceService;

    @Injectable
    UserDomainService userDomainService;

    @Injectable
    ConsoleUserAlertsServiceImpl consoleUserAlertsService;

    @Injectable
    protected AuthUtils authUtils;

    @Injectable
    UserFilteringDao userFilteringDao;

    @Injectable
    DomainService domainService;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    AuthCoreMapper authCoreMapper;

    @Test
    public void findUsersTest() {
        User userEntity = new User();
        userEntity.setPassword("user1");
        List<User> userEntities = Collections.singletonList(userEntity);
        eu.domibus.api.user.User user = new eu.domibus.api.user.User();
        user.setUserName("user1");
        List<eu.domibus.api.user.User> users = Collections.singletonList(user);
        String domainCode = "default";

        new Expectations() {{
            userDao.listUsers();
            result = userEntities;
            authCoreMapper.userSecurityToUserApi(userEntity);
            result = user;
            userDomainService.getDomainForUser(user.getUserName());
            result = domainCode;
        }};

        List<eu.domibus.api.user.User> result = userManagementService.findUsers();

        Assertions.assertEquals(users, result);
        Assertions.assertEquals(domainCode, result.get(0).getDomain());
    }

    @Test
    public void findUserRoles() {
        UserRole userEntity = new UserRole("userRole1");
        List<UserRole> userEntities = Collections.singletonList(userEntity);

        new Expectations() {{
            userRoleDao.listRoles();
            result = userEntities;
        }};

        List<eu.domibus.api.user.UserRole> result = userManagementService.findUserRoles();

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals("userRole1", result.get(0).getRole());
    }

    @Test
    public void handleAuthenticationPolicyNoAttemptUpgrade(final @Mocked User user) {
        String userName = "user1";
        userManagementService.handleWrongAuthentication(userName);
        new Verifications() {{
            authUtils.runFunctionWithDomibusSecurityContext((AuthenticatedFunction) any, AuthRole.ROLE_ADMIN, true);
            times = 1;
        }};
    }

    @Test
    public void undoUserSuspension() {
        userManagementService.reactivateSuspendedUsers(() -> false);

        new Verifications() {{
            userPasswordManager.reactivateSuspendedUsers((BooleanSupplier)any);
            times = 1;
        }};
    }

    @Test
    public void handleCorrectAuthenticationWithSomeFaileAttempts() {
        String userName = "user1";
        userManagementService.handleCorrectAuthentication(userName);
        new Verifications() {{
            userPasswordManager.handleCorrectAuthentication(userName);
            times = 1;
        }};
    }

    @Test
    public void handleCorrectAuthenticationTest() {
        String userName = "user1";
        userManagementService.handleCorrectAuthentication(userName);
        new Verifications() {{
            userPasswordManager.handleCorrectAuthentication(userName);
            times = 1;
        }};
    }

    @Test
    void getUserWithName_null() {
        new Expectations() {{
            userDao.findByUserName("username");
            result = null;
        }};
        Assertions.assertThrows(UserManagementException. class,() -> userManagementService.getUserWithName("username"));
    }

    @Test
    void getUserWithName_ok() {
        new Expectations() {{
            userDao.findByUserName("username");
            result = null;
        }};
        Assertions.assertThrows(UserManagementException. class,() -> userManagementService.getUserWithName("username"));
    }

    @Test
    public void validateExpiredPasswordTest() {
        final LocalDateTime passwordChangeDate = LocalDateTime.of(2018, 9, 15, 15, 58, 59);
        final String username = "user1";
        final User user = new User();
        user.setUserName(username);
        user.setPasswordChangeDate(passwordChangeDate);
        user.setDefaultPassword(true);

        new Expectations() {{
            userDao.findByUserName(username);
            result = user;
        }};

        userManagementService.validateExpiredPassword(username);

        new Verifications() {{
            userPasswordManager.validatePasswordExpired(username, true, passwordChangeDate);
            times = 1;
        }};
    }

    @Test
    public void testValidateDaysTillExpiration() {
        final LocalDateTime passwordChangeDate = LocalDateTime.of(2018, 9, 15, 15, 58, 59);

        final String username = "user1";
        final User user = new User();
        user.setUserName(username);
        user.setPasswordChangeDate(passwordChangeDate);
        user.setDefaultPassword(true);

        new Expectations() {{
            userDao.findByUserName(username);
            result = user;
        }};

        Integer result = userManagementService.getDaysTillExpiration(username);

        Assertions.assertEquals(0, result.longValue());
        new Verifications() {{
            userPasswordManager.getDaysTillExpiration(username, true, passwordChangeDate);
            times = 1;
        }};
    }

    @Test
    public void validateAtLeastOneOfRoleTest_nok() {

        User deletedUser = new User() {{
            setDeleted(true);
            setActive(true);
        }};
        User inactiveUser = new User() {{
            setDeleted(true);
            setActive(true);
        }};
        List<User> users = Arrays.asList(
                deletedUser,
                inactiveUser);
        new Expectations() {{
            userDao.findByRole(AuthRole.ROLE_ADMIN);
            result = users;
        }};
        try {
            userManagementService.ensureAtLeastOneActiveAdmin();
            Assertions.fail();
        } catch (UserManagementException ex) {
            Assertions.assertEquals(DomibusCoreErrorCode.DOM_001, ex.getError());
        }
    }

    @Test
    public void validateAtLeastOneOfRoleTest_ok() {
        User validUser = new User() {{
            setDeleted(false);
            setActive(true);
        }};
        User deletedUser = new User() {{
            setDeleted(true);
            setActive(true);
        }};
        User inactiveUser = new User() {{
            setDeleted(true);
            setActive(true);
        }};
        List<User> users = Arrays.asList(validUser,
                deletedUser,
                inactiveUser);

        new Expectations() {{
            userDao.findByRole(AuthRole.ROLE_ADMIN);
            result = users;
        }};
        userManagementService.ensureAtLeastOneActiveAdmin();

        new FullVerifications() {
        };
    }

    @Test
    public void prepareUsers(@Mocked Function<eu.domibus.api.user.User, String> getDomainForUserFn) {
        User userEntity = new User();
        userEntity.setPassword("user1");
        List<User> userEntities = Collections.singletonList(userEntity);
        eu.domibus.api.user.User user = new eu.domibus.api.user.User();
        user.setUserName("user1");
        List<eu.domibus.api.user.User> users = Collections.singletonList(user);

        new Expectations(userManagementService) {{
            userManagementService.convertAndPrepareUser(getDomainForUserFn, userEntity);
            result = user;
        }};

        List<eu.domibus.api.user.User> result = userManagementService.prepareUsers(getDomainForUserFn, userEntities);

        Assertions.assertEquals(users, result);
    }

    @Test
    public void convertAndPrepareUser(@Mocked Function<eu.domibus.api.user.User, String> getDomainForUserFn) {
        User userEntity = new User();
        userEntity.setPassword("user1");
        eu.domibus.api.user.User user = new eu.domibus.api.user.User();
        user.setUserName("user1");
        String domainCode = "default";
        LocalDateTime expDate = LocalDateTime.now().plusDays(30);

        new Expectations() {{
            authCoreMapper.userSecurityToUserApi(userEntity);
            result = user;
            getDomainForUserFn.apply(user);
            result = domainCode;
            userPasswordManager.getExpirationDate(userEntity);
            result = expDate;
        }};

        eu.domibus.api.user.User result = userManagementService.convertAndPrepareUser(getDomainForUserFn, userEntity);

        Assertions.assertEquals(user, result);
        Assertions.assertEquals(domainCode, result.getDomain());
        Assertions.assertEquals(expDate, result.getExpirationDate());
    }

    @Test
    public void updateUsers() {
        ArrayList<eu.domibus.api.user.User> users = new ArrayList<>();

        new Expectations(userManagementService) {{
            domibusPropertyProvider.isMultiTenantAware();
            result = false;

            userManagementService.ensureAtLeastOneActiveAdmin();
        }};

        userManagementService.updateUsers(users);

        new FullVerifications() {{
            userPersistenceService.updateUsers(users);
            times = 1;
        }};

    }

    @Test
    public void updateUsers_multitenant() {
        ArrayList<eu.domibus.api.user.User> users = new ArrayList<>();

        new Expectations() {{
            domibusPropertyProvider.isMultiTenantAware();
            result = true;
        }};

        userManagementService.updateUsers(users);

        new FullVerifications() {{
            userPersistenceService.updateUsers(users);
            times = 1;
        }};

    }

    @Test
    public void triggerPasswordAlerts() {
        userManagementService.triggerPasswordAlerts(() -> false);

        new FullVerifications() {{
            consoleUserAlertsService.triggerPasswordExpirationEvents((BooleanSupplier)any);
            times = 1;
        }};
    }

    @Test
    public void changePassword() {
        String username = "username";
        String currentPassword = "currentPassword";
        String newPassword = "newPassword";
        userManagementService.changePassword(username,
                currentPassword,
                newPassword);

        new FullVerifications() {{
            userPersistenceService.changePassword(username, currentPassword, newPassword);
            times = 1;
        }};
    }

    @Test
    public void findUsersWithFiltersTest(@Injectable User userEntity,
                                         @Injectable eu.domibus.api.user.User user,
                                         @Injectable Function<eu.domibus.api.user.User, String> getDomainForUserFn) {

        List<User> userEntities = Collections.singletonList(userEntity);
        List<eu.domibus.api.user.User> users = Collections.singletonList(user);
        Map<String, Object> filters = new HashMap<>();

        new Expectations(userManagementService) {{
            userManagementService.createFilterMap("admin", "true", AuthRole.ROLE_ADMIN);
            result = filters;
            userFilteringDao.findPaged(1 * 10, 10, "entityId", true, filters);
            result = userEntities;
            userManagementService.prepareUsers(getDomainForUserFn, userEntities);
            result = users;
        }};

        List<eu.domibus.api.user.User> result = userManagementService.findUsersWithFilters(AuthRole.ROLE_ADMIN, "admin", "true", 1, 10, getDomainForUserFn);
        Assertions.assertEquals(users, result);

        new FullVerifications() {{

        }};
    }

    @Test
    public void findUsersWithFilters(@Injectable Function<eu.domibus.api.user.User, String> getDomainForUserFn) {

        userManagementService.findUsersWithFilters(AuthRole.ROLE_ADMIN, "admin", "true", 1, 10);

        new FullVerifications(userManagementService) {{
            userManagementService.findUsersWithFilters(AuthRole.ROLE_ADMIN, "admin", "true", 1, 10, getDomainForUserFn);
        }};
    }

    @Test
    public void countUsers(@Injectable User userEntity, @Injectable eu.domibus.api.user.User user) {

        Map<String, Object> filters = new HashMap<>();

        new Expectations(userManagementService) {{
            userManagementService.createFilterMap("admin", "true", AuthRole.ROLE_ADMIN);
            result = filters;
        }};

        userManagementService.countUsers(AuthRole.ROLE_ADMIN, "admin", "true");

        new FullVerifications() {{
            userFilteringDao.countEntries(filters);
        }};
    }

    @Test
    public void createFilterMap(@Injectable User userEntity, @Injectable eu.domibus.api.user.User user) {

        Map<String, Object> filters = userManagementService.createFilterMap("admin", "true", AuthRole.ROLE_ADMIN);

        Assertions.assertEquals(3, filters.size());
    }

    @Test
    public void createDefaultUserIfApplicable_EuLogin() {
        // WHEN
        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED);
            result = true;
        }};

        //GIVEN
        userManagementService.createDefaultUserIfApplicable();

        // THEN
        new FullVerifications() {};
    }
}
