package eu.domibus.security;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.common.JPAConstants;
import eu.domibus.core.multitenancy.dao.UserDomainDao;
import eu.domibus.core.user.ui.User;
import eu.domibus.core.user.ui.UserDao;
import eu.domibus.core.user.ui.UserRole;
import eu.domibus.core.user.ui.UserRoleDao;
import eu.domibus.core.user.ui.security.ConsoleUserSecurityPolicyManager;
import eu.domibus.core.user.ui.security.password.ConsoleUserPasswordHistoryDao;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Ion Perpegel
 * @since 4.1
 */
@Transactional
public class ConsoleUserSecurityPolicyManagerTestIT extends AbstractTomcatTestIT {

    /**
     * The one moment every history entry of the tie case carries. Explicit, and inside the range
     * every engine holds.
     */
    private static final LocalDateTime ONE_MOMENT = LocalDateTime.of(2000, 1, 1, 0, 0);

    @Autowired
    ConsoleUserSecurityPolicyManager userSecurityPolicyManager;

    @Autowired
    private ConsoleUserPasswordHistoryDao userPasswordHistoryDao;

    @Autowired
    private UserRoleDao userRoleDao;

    @Autowired
    protected UserDao userDao;

    @Autowired
    UserDomainDao userDomainDao;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    private DomibusTaskExecutor domainTaskExecutor;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager entityManager;

    @Test
    @Transactional
    @Rollback
    public void testPasswordReusePolicy_shouldPass() {
        User user = initTestUser("testUser1");
        userSecurityPolicyManager.changePassword(user, "Password-1111111");
        userSecurityPolicyManager.changePassword(user, "Password-2222222");
        userSecurityPolicyManager.changePassword(user, "Password-3333333");
        userSecurityPolicyManager.changePassword(user, "Password-4444444");
        userSecurityPolicyManager.changePassword(user, "Password-5555555");
        userSecurityPolicyManager.changePassword(user, "Password-6666666");
        userSecurityPolicyManager.changePassword(user, "Password-1111111");
    }

    /**
     * The reuse window when every entry of the history carries one date, which is what a run of
     * password changes inside a single second produces on the engines Harmony deploys on.
     * The three halves of the contract hold together or the window means nothing: the last N
     * entries survive the trim, none of them can be reused, and the one the trim dropped can.
     * The date is forced rather than waited for, because a case that hopes two changes land in
     * different seconds is testing the clock.
     */
    @Test
    @Transactional
    @Rollback
    public void theReuseWindowHoldsWhenEveryEntryCarriesOneDate() {
        int retained = domibusPropertyProvider.getIntegerProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_DONT_REUSE_LAST);
        User user = initTestUser("testUser3");
        String evicted = user.getPassword();

        List<String> retainedPasswords = new ArrayList<>();
        for (int change = 1; change <= retained + 1; change++) {
            String password = "Password-" + change + "111111";
            user.setPasswordChangeDate(ONE_MOMENT);
            userSecurityPolicyManager.changePassword(user, password);
            retainedPasswords.add(password);
        }
        retainedPasswords.remove(retainedPasswords.size() - 1);

        assertEquals(retained, userPasswordHistoryDao.getPasswordHistory(user, 0).size(),
                "The trim keeps exactly the configured number of entries");
        retainedPasswords.forEach(password ->
                Assertions.assertThrows(DomibusCoreException.class,
                        () -> userSecurityPolicyManager.validateHistory(user.getUserName(), password),
                        "A password still inside the window cannot be reused"));
        userSecurityPolicyManager.validateHistory(user.getUserName(), evicted);
    }

    @Test
    @Transactional
    @Rollback
    public void testPasswordReusePolicy_shouldFail() {
        User user = initTestUser("testUser2");
        Assertions.assertThrows(DomibusCoreException.class, () -> {
                    userSecurityPolicyManager.changePassword(user, "Password-1111111");
                    userSecurityPolicyManager.changePassword(user, "Password-2222222");
                    userSecurityPolicyManager.changePassword(user, "Password-3333333");
                    userSecurityPolicyManager.changePassword(user, "Password-4444444");
                    userSecurityPolicyManager.changePassword(user, "Password-5555555");
                    userSecurityPolicyManager.changePassword(user, "Password-1111111");
                }
        );

    }

    @Test
    @Transactional
    @Rollback
    public void testPasswordComplexity_blankPasswordShouldFail() {
        User user = initTestUser("testUser3");
        Assertions.assertThrows(DomibusCoreException. class,() -> userSecurityPolicyManager.changePassword(user, ""));
    }

    @Test
    @Transactional
    @Rollback
    public void testPasswordComplexity_shortPasswordShouldFail() {
        final String initialValue = domibusPropertyProvider.getProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_PATTERN);

        try {
            domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_PATTERN, "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[~`!@#$%^&+=\\\\-_<>.,?:;*/()|\\\\[\\\\]{}'\"\\\\\\\\]).{16,32}$");
            User user = initTestUser("testUser4");
            Assertions.assertThrows(DomibusCoreException. class,() -> userSecurityPolicyManager.changePassword(user, "Aa-1"));
        } finally {
            domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_PATTERN, initialValue);
        }

    }

    @Test
    @Transactional
    @Rollback
    public void test_validateUniqueUser() {
        User user = initTestUser("testUser_Unique");
        Assertions.assertThrows(UserManagementException. class,() -> userSecurityPolicyManager.validateUniqueUser(user));
    }

    private User initTestUser(String userName) {
        UserRole userRole = userRoleDao.findByName("ROLE_USER");
        if (userRole == null) {
            userRole = new UserRole("ROLE_USER");
            entityManager.persist(userRole);
        }
        User user = new User();
        user.setUserName(userName);
        user.setPassword("Password-0");
        user.addRole(userRole);
        user.setEmail("test@mailinator.com");
        user.setActive(true);
        userDao.create(user);

        if (domibusPropertyProvider.isMultiTenantAware()) {
            String domainCode = domainContextProvider.getCurrentDomainSafely().getCode();
            domainTaskExecutor.submit(() -> userDomainDao.updateOrCreateUserDomain(userName, domainCode));
        }

        return user;
    }
}
