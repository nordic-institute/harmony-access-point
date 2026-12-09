package eu.domibus.core.alert;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.alerts.AlertLevel;
import eu.domibus.core.alerts.dao.AlertDao;
import eu.domibus.core.alerts.model.common.AlertCriteria;
import eu.domibus.core.alerts.model.common.AlertStatus;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.persist.Alert;
import eu.domibus.core.alerts.model.persist.Event;
import eu.domibus.core.alerts.model.persist.StringEventProperty;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
public class AlertDaoIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(AlertDaoIT.class);

    @Autowired
    private AlertDao alertDao;

    private Alert a1;
    private Alert a2;
    private Alert a3;
    private Alert a4;
    private Alert a5;

    @BeforeEach
    public void setUp() {
        final LocalDateTime now = LocalDateTime.now();
        a1 = createAlert("AlertDaoIT_blue_gw", "AlertDaoIT_red_gw", false, null);
        a2 = createAlert("AlertDaoIT_blue_gw", "AlertDaoIT_red_gw", true, null);
        a3 = createAlert("AlertDaoIT_green_gw", "AlertDaoIT_black_gw", true, asDate(now.minusMinutes(10)));
        a4 = createAlert("AlertDaoIT_green_gw", "AlertDaoIT_black_gw", true, asDate(now.minusMinutes(20)));
        a5 = createAlert("AlertDaoIT_black_gw", "AlertDaoIT_red_gw", true, null);

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }

    @AfterEach
    public void tearDown() {
        alertDao.delete(a1);
        alertDao.delete(a2);
        alertDao.delete(a3);
        alertDao.delete(a4);
        alertDao.delete(a5);
    }

    public Alert createAlert(String fromParty, String toParty, boolean processed, Date reportingTime) {
        Event event = new Event();
        final StringEventProperty fromProperty = new StringEventProperty();
        fromProperty.setStringValue(fromParty);

        final StringEventProperty toProperty = new StringEventProperty();
        toProperty.setStringValue(toParty);

        final StringEventProperty roleProperty = new StringEventProperty();
        roleProperty.setStringValue("SENDER");

        event.addProperty("FROM_PARTY", fromProperty);
        event.addProperty("TO_PARTY", toProperty);
        event.addProperty("ROLE", roleProperty);
        event.setType(EventType.MSG_STATUS_CHANGED);
        event.setReportingTime(new Date());


        Alert alert = new Alert();
        alert.setAlertStatus(AlertStatus.FAILED);
        alert.setAlertType(AlertType.MSG_STATUS_CHANGED);
        alert.addEvent(event);
        alert.setAlertLevel(AlertLevel.MEDIUM);
        alert.setMaxAttempts(1);
        alert.setCreationTime(new Date());
        alert.setProcessed(processed);
        alert.setReportingTime(reportingTime);


        alertDao.create(alert);

        return alert;
    }

    @Test
    public void findRetryAlertsOnParty() {

        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "AlertDaoIT_blue_gw");
        alertCriteria.getParameters().put("TO_PARTY", "AlertDaoIT_red_gw");
        alertCriteria.setPage(0);
        alertCriteria.setPageSize(10);
        executeInTransaction(() -> {
            final List<Alert> alerts = alertDao.filterAlerts(alertCriteria);
            assertEquals(2, alerts.size());
            alerts.forEach(alert1 -> alert1.getEvents().
                    forEach(event1 -> event1.getProperties().
                            forEach((ke, eventProperty) -> LOG.info("Key[{}] value[{}]", ke, eventProperty.getValue()))));

        });
    }

    @Test
    public void findRetryAlertsOnPartyButProcessed() {
        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "AlertDaoIT_black_gw");
        alertCriteria.getParameters().put("TO_PARTY", "AlertDaoIT_red_gw");
        alertCriteria.setProcessed(true);
        alertCriteria.setPage(0);
        alertCriteria.setPageSize(10);
        executeInTransaction(() -> {
            final List<Alert> alerts = alertDao.filterAlerts(alertCriteria);
            assertEquals(1, alerts.size());
            alerts.forEach(alert1 -> alert1.getEvents().
                    forEach(event1 -> event1.getProperties().
                            forEach((ke, eventProperty) -> LOG.info("Key[{}] value[{}]", ke, eventProperty.getValue()))));
        });
    }

    @Test
    public void findRetryAlertsOnPartyAndReportingTime() {
        final Date reportingFrom = asDate(LocalDateTime.now().minusMinutes(11));
        final Date reportingTo = asDate(LocalDateTime.now().minusMinutes(9));
        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "AlertDaoIT_green_gw");
        alertCriteria.getParameters().put("TO_PARTY", "AlertDaoIT_black_gw");
        alertCriteria.setReportingFrom(reportingFrom);
        alertCriteria.setReportingTo(reportingTo);
        alertCriteria.setProcessed(true);
        alertCriteria.setPage(0);
        alertCriteria.setPageSize(10);
        final List<Alert> alerts = alertDao.filterAlerts(alertCriteria);
        assertEquals(1, alerts.size());
        Alert alert = alerts.getFirst();
        assertNotNull(alert.getCreationTime());
        assertNotNull(alert.getModificationTime());

        assertEquals(alert.getCreationTime(), alert.getModificationTime());
    }

    @Test
    public void countAlerts() {

        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "AlertDaoIT_green_gw");
        alertCriteria.getParameters().put("TO_PARTY", "AlertDaoIT_black_gw");
        alertCriteria.setReportingFrom(asDate(LocalDateTime.now().minusMinutes(21)));
        alertCriteria.setReportingTo(asDate(LocalDateTime.now().minusMinutes(19)));
        alertCriteria.setProcessed(true);
        final Long count = alertDao.countAlerts(alertCriteria);
        assertEquals(1, count.intValue());
    }

    @Test
    public void countAlertsFrom() {
        final LocalDateTime now = LocalDateTime.now();

        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "AlertDaoIT_green_gw");
        alertCriteria.getParameters().put("TO_PARTY", "AlertDaoIT_black_gw");
        alertCriteria.setProcessed(true);

        alertCriteria.setReportingFrom(asDate(now.minusMinutes(25)));
        Long count = alertDao.countAlerts(alertCriteria);
        assertEquals(2, count.intValue());

        alertCriteria.setReportingFrom(asDate(now.minusMinutes(15)));
        count = alertDao.countAlerts(alertCriteria);
        assertEquals(1, count.intValue());

        alertCriteria.setReportingFrom(asDate(now.minusMinutes(5)));
        count = alertDao.countAlerts(alertCriteria);
        assertEquals(0, count.intValue());
    }

    @Test
    public void countAlertsTo() {
        final LocalDateTime now = LocalDateTime.now();

        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "AlertDaoIT_green_gw");
        alertCriteria.getParameters().put("TO_PARTY", "AlertDaoIT_black_gw");
        alertCriteria.setProcessed(true);

        alertCriteria.setReportingTo(asDate(now.minusMinutes(25)));
        Long count = alertDao.countAlerts(alertCriteria);
        assertEquals(0, count.intValue());

        alertCriteria.setReportingTo(asDate(now.minusMinutes(15)));
        count = alertDao.countAlerts(alertCriteria);
        assertEquals(1, count.intValue());

        alertCriteria.setReportingTo(asDate(now.minusMinutes(5)));
        count = alertDao.countAlerts(alertCriteria);
        assertEquals(2, count.intValue());
    }

    public static Date asDate(LocalDateTime localDate) {
        return Date.from(localDate.atZone(ZoneOffset.UTC).toInstant());
    }

    @Test
    public void deleteAlerts() {
        final LocalDateTime now = LocalDateTime.now();
        final Date deletionDate = asDate(now.minusDays(1));
        final Date reportingDate = asDate(now);
        createAlert("AlertDaoIT_blue_gw", "AlertDaoIT_red_gw", true, reportingDate);
        alertDao.deleteAlerts(deletionDate);
        assertEquals(Collections.emptyList(), alertDao.findRetryAlerts());
    }
}
