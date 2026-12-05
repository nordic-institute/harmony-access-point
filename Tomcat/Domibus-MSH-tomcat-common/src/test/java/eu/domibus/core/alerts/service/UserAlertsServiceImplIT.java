package eu.domibus.core.alerts.service;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.core.alerts.dao.AlertDao;
import eu.domibus.core.alerts.model.common.AlertCriteria;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.persist.Alert;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.user.plugin.AuthenticationDAO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION;

class UserAlertsServiceImplIT extends AbstractTomcatTestIT {

    @Autowired
    protected AuthenticationDAO authenticationDAO;

    @Autowired
    protected AlertDao alertDao;

    @Autowired
    @Qualifier("pluginUserAlertsServiceImpl")
    private UserAlertsServiceImpl userAlertsService;

    @Autowired
    private HarmonyPropertyStore propertyStore;

    private AuthenticationEntity authEntityDefaultMinus20d;
    private AuthenticationEntity authEntityMinus100d;
    private AuthenticationEntity authEntityMinus80d;
    private AuthenticationEntity authEntityDefault;
    private AuthenticationEntity authEntity;

    @BeforeEach
    void setup() {
        createUsers();
    }

    private void createUsers() {
        authEntityDefaultMinus20d = getAuthEntity(LocalDateTime.now().minusDays(20), true);
        authenticationDAO.create(authEntityDefaultMinus20d);
        authEntityMinus100d = getAuthEntity(LocalDateTime.now().minusDays(100), false);
        authenticationDAO.create(authEntityMinus100d);
        authEntityMinus80d = getAuthEntity(LocalDateTime.now().minusDays(80), false);
        authenticationDAO.create(authEntityMinus80d);
        authEntityDefault = getAuthEntity(LocalDateTime.now(), true);
        authenticationDAO.create(authEntityDefault);
        authEntity = getAuthEntity(LocalDateTime.now(), false);
        authenticationDAO.create(authEntity);
    }

    @AfterEach
    void tearDown() {
        deleteUsers();
    }

    private void deleteUsers() {
        authenticationDAO.delete(authEntityDefaultMinus20d);
        authenticationDAO.delete(authEntityMinus100d);
        authenticationDAO.delete(authEntityMinus80d);
        authenticationDAO.delete(authEntityDefault);
        authenticationDAO.delete(authEntity);
    }

    private AuthenticationEntity getAuthEntity(LocalDateTime pwdChangedDate, boolean defaultPassword) {
        AuthenticationEntity authenticationEntity = new AuthenticationEntity();
        authenticationEntity.setAuthRoles("AuthRoles");
        authenticationEntity.setOriginalUser("OriginalUser:defaultPwd:" + defaultPassword + ":pwdChangedDate:" + pwdChangedDate);
        authenticationEntity.setPassword("Password");
        authenticationEntity.setBackend("Backend");
        authenticationEntity.setUserName("UserAlertsServiceImplIT" + UUID.randomUUID());
        authenticationEntity.setDefaultPassword(defaultPassword);
        authenticationEntity.setPasswordChangeDate(pwdChangedDate);

        return authenticationEntity;
    }

    @Test
    void triggerPasswordExpirationEvents2() {
        boolean hadOverride = propertyStore.hasRow(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION);
        String previousValue = domibusPropertyProvider.getProperty(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION);
        try {
            domibusPropertyProvider.setProperty(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION, "90");
            userAlertsService.triggerPasswordExpirationEvents(() -> false);
            checkAndClean(AlertType.PLUGIN_PASSWORD_IMMINENT_EXPIRATION, 4);
            checkAndClean(AlertType.PLUGIN_PASSWORD_EXPIRED, 2);
        } finally {
            if (hadOverride) {
                domibusPropertyProvider.setProperty(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION, previousValue);
            } else {
                domibusPropertyProvider.resetProperty(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION);
            }
            Assertions.assertEquals(hadOverride, propertyStore.hasRow(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION));
            Assertions.assertEquals(previousValue,
                    domibusPropertyProvider.getProperty(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION));
        }
    }

    private void checkAndClean(AlertType pluginPasswordImminentExpiration, int expected) {
        List<Alert> alertsImmExp = getAlerts(pluginPasswordImminentExpiration);
        try {
            Assertions.assertEquals(expected, alertsImmExp.size());
        } finally {
            alertDao.deleteAll(alertsImmExp);
        }
    }

    private List<Alert> getAlerts(AlertType pluginPasswordImminentExpiration) {
        AlertCriteria ac = new AlertCriteria();
        ac.setPageSize(10);
        ac.setAsc(false);
        ac.setAlertType(pluginPasswordImminentExpiration);
        ac.setUniqueDynamicDateParameter("EXPIRATION_DATE");
        return alertDao.filterAlerts(ac);
    }
}
