package eu.domibus.core.alerts.service;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.alerts.dao.AlertDao;
import eu.domibus.core.alerts.listener.AlertListener;
import eu.domibus.core.alerts.model.common.AlertCriteria;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.persist.Alert;
import eu.domibus.core.user.plugin.AuthenticationDAO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.internal.util.StringUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.UUID;

class UserAlertsServiceImplIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserAlertsServiceImplIT.class);

    @Autowired
    protected AuthenticationDAO authenticationDAO;

    @Autowired
    protected EventService eventService;

    @Autowired
    protected AlertListener alertListener;

    @Autowired
    protected AlertDao alertDao;

    @Autowired
    protected DateUtil dateUtil;

    @Autowired
    @Qualifier("pluginUserAlertsServiceImpl")
    private UserAlertsServiceImpl userAlertsService;

    private AuthenticationEntity authEntityDefaultMinus20d;
    private AuthenticationEntity authEntityMinus100d;
    private AuthenticationEntity authEntityMinus80d;
    private AuthenticationEntity authEntityDefault;
    private AuthenticationEntity authEntity;

    @BeforeEach
    void setup() {
        createUsers();
        for (AuthenticationEntity authenticationEntity : authenticationDAO.findAll()) {
            LOG.info(authenticationEntity.getUserName() + authenticationEntity.getPassword() + authenticationEntity.getPassword());
        }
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
        userAlertsService.triggerPasswordExpirationEvents(() -> false);
        checkAndClean(AlertType.PLUGIN_PASSWORD_IMMINENT_EXPIRATION, 4);
        checkAndClean(AlertType.PLUGIN_PASSWORD_EXPIRED, 2);
    }

    private void checkAndClean(AlertType pluginPasswordImminentExpiration, int expected) {
        List<Alert> alertsImmExp = getAlerts(pluginPasswordImminentExpiration);
        LOG.info(StringUtil.join(alertsImmExp));
        Assertions.assertEquals(expected, alertsImmExp.size());
        alertDao.deleteAll(alertsImmExp);
    }

    private List<Alert> getAlerts(AlertType pluginPasswordImminentExpiration) {
        AlertCriteria ac = new AlertCriteria();
        ac.setCreationTo(new Date());
        ac.setPageSize(10);
        ac.setAsc(false);
        ac.setAlertType(pluginPasswordImminentExpiration);
        ac.setUniqueDynamicDateParameter("EXPIRATION_DATE");
        return alertDao.filterAlerts(ac);
    }
}
