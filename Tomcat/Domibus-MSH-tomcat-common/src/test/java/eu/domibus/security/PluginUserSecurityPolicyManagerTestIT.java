package eu.domibus.security;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.common.JPAConstants;
import eu.domibus.core.multitenancy.dao.UserDomainDao;
import eu.domibus.core.user.plugin.AuthenticationDAO;
import eu.domibus.core.user.plugin.security.PluginUserSecurityPolicyManager;
import eu.domibus.core.user.plugin.security.password.PluginUserPasswordHistoryDao;
import eu.domibus.core.user.ui.UserRoleDao;
import eu.domibus.test.ITTestsService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
public class PluginUserSecurityPolicyManagerTestIT extends AbstractTomcatTestIT {

    /**
     * The moment every history entry of the tie case carries, as in
     * ConsoleUserSecurityPolicyManagerTestIT.
     */
    private static final LocalDateTime ONE_MOMENT = LocalDateTime.of(2000, 1, 1, 0, 0);

    @Autowired
    PluginUserSecurityPolicyManager userSecurityPolicyManager;

    @Autowired
    private PluginUserPasswordHistoryDao userPasswordHistoryDao;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected AuthenticationDAO userDao;

    @Autowired
    protected UserRoleDao userRoleDao;

    @Autowired
    UserDomainDao userDomainDao;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    protected DomibusConfigurationService domibusConfigurationService;

    @Autowired
    private DomibusTaskExecutor domainTaskExecutor;

    @Autowired
    ITTestsService itTestsService;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager entityManager;

    @Test
    @Transactional
    public void testPasswordReusePolicy_shouldPass() {
        AuthenticationEntity user = initTestUser("testUser1");
        userSecurityPolicyManager.changePassword(user, "Password-1111111");
        userSecurityPolicyManager.changePassword(user, "Password-2222222");
        userSecurityPolicyManager.changePassword(user, "Password-3333333");
        userSecurityPolicyManager.changePassword(user, "Password-4444444");
        userSecurityPolicyManager.changePassword(user, "Password-5555555");
        userSecurityPolicyManager.changePassword(user, "Password-6666666");
        userSecurityPolicyManager.changePassword(user, "Password-1111111");
    }

    @Test
    @Transactional
    public void testPasswordReusePolicy_shouldFail() {
        AuthenticationEntity user = initTestUser("testUser2");
        Assertions.assertThrows(DomibusCoreException.class, () -> {

            userSecurityPolicyManager.changePassword(user, "Password-1111111");
            userSecurityPolicyManager.changePassword(user, "Password-2222222");
            userSecurityPolicyManager.changePassword(user, "Password-3333333");
            userSecurityPolicyManager.changePassword(user, "Password-4444444");
            userSecurityPolicyManager.changePassword(user, "Password-5555555");
            userSecurityPolicyManager.changePassword(user, "Password-1111111");
        });

    }

    @Test
    @Transactional
    public void testPasswordComplexity_blankPasswordShouldFail() {
        AuthenticationEntity user = initTestUser("testUser3");
        Assertions.assertThrows(DomibusCoreException.class, () -> userSecurityPolicyManager.changePassword(user, ""));
    }

    @Test
    @Transactional
    public void testPasswordComplexity_shortPasswordShouldFail() {
        AuthenticationEntity user = initTestUser("testUser4");
        Assertions.assertThrows(DomibusCoreException. class,() -> userSecurityPolicyManager.changePassword(user, "Aa-1"));
    }

    @Test
    @Transactional
    public void test_validateUniqueUser() {
        AuthenticationEntity user = initTestUser("testUser_Unique");
        Assertions.assertThrows(UserManagementException. class,() -> userSecurityPolicyManager.validateUniqueUser(user));
    }

    /** The reuse window under a tied history date, as in ConsoleUserSecurityPolicyManagerTestIT. */
    @Test
    @Transactional
    public void theReuseWindowHoldsWhenEveryEntryCarriesOneDate() {
        int retained = domibusPropertyProvider.getIntegerProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_PLUGIN_DONT_REUSE_LAST);
        AuthenticationEntity user = initTestUser("testUserOneDate");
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

    private AuthenticationEntity initTestUser(String userName) {
        return itTestsService.createPluginUser(AuthRole.ROLE_USER, userName + "PluginUserSecurityPolicyManagerTestIT", "Password-0");
    }
}
