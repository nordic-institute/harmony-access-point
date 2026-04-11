package eu.domibus.core.alerts.service;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.alerts.AlertLevel;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.core.alerts.dao.AlertDao;
import eu.domibus.core.alerts.model.common.AlertStatus;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.service.Alert;
import eu.domibus.core.alerts.model.service.Event;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import static eu.domibus.core.alerts.model.common.AlertStatus.RETRY;

/**
 * @author François Gautier
 * @since 5.2
 */
class AlertServiceImplIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AlertServiceImplIT.class);

    @Autowired
    private AlertServiceImpl alertService;

    @Autowired
    private AlertDao alertDao;

    @Test
    void handleAlertStatus_reprogramme() {
        eu.domibus.core.alerts.model.persist.Alert a = getAndSaveAlert();
        Alert a2 = getAlert(a.getEntityId());
        alertService.handleAlertStatus(a2);

        executeInTransaction(() -> {
            Assertions.assertEquals(RETRY, alertDao.findByReference(a2.getEntityId()).getAlertStatus());
        });

        alertDao.delete(a);
    }

    @Test
    void handleAlertStatus_reprogramme_super() {
        domainContextProvider.clearCurrentDomain();

        eu.domibus.core.alerts.model.persist.Alert a = getAndSaveAlert();
        Alert a2 = getAlert(a.getEntityId());
        alertService.handleAlertStatus(a2);
        executeInTransaction(() -> {
            Assertions.assertEquals(RETRY, alertDao.findByReference(a2.getEntityId()).getAlertStatus());
        });

        alertDao.delete(a);
        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
    }

    private eu.domibus.core.alerts.model.persist.Alert getAndSaveAlert() {
        eu.domibus.core.alerts.model.persist.Alert a = new eu.domibus.core.alerts.model.persist.Alert();
        a.setAlertLevel(AlertLevel.HIGH);
        a.setAlertStatus(AlertStatus.FAILED);
        a.setAlertType(AlertType.PASSWORD_EXPIRED);
        a.setAttempts(1);
        a.setMaxAttempts(10);
        a.setReportingTime(new Date());
        eu.domibus.core.alerts.model.persist.Event e = new eu.domibus.core.alerts.model.persist.Event();
        e.setType(EventType.PASSWORD_EXPIRED);
        e.setReportingTime(new Date());
        a.addEvent(e);
        alertDao.create(a);
        return a;
    }

    private Alert getAlert(long entityId) {
        Alert a = new Alert();
        a.setEntityId(entityId);
        a.setAlertLevel(AlertLevel.HIGH);
        a.setAlertStatus(AlertStatus.FAILED);
        a.setAlertType(AlertType.PASSWORD_EXPIRED);
        Set<Event> events = new HashSet<>();
        events.add(new Event());
        a.setEvents(events);
        return a;
    }
}
