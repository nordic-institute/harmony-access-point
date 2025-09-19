package eu.domibus.core.alert;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.alerts.AlertLevel;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.util.DateUtil;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.alerts.dao.AlertDao;
import eu.domibus.core.alerts.dao.EventDao;
import eu.domibus.core.alerts.model.common.AlertCriteria;
import eu.domibus.core.alerts.model.common.AlertStatus;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.persist.Alert;
import eu.domibus.core.alerts.model.persist.Event;
import eu.domibus.core.alerts.model.persist.StringEventProperty;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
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
@Transactional
public class AlertDaoIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(AlertDaoIT.class);

    @Autowired
    private AlertDao alertDao;

    @Autowired
    private EventDao eventDao;

    @Autowired
    private DateUtil dateUtil;

    @BeforeEach
    public void setUp() {
        final LocalDateTime now = LocalDateTime.now();
        createAlert("blue_gw", "red_gw", false, null);
        createAlert("blue_gw", "red_gw", true, null);
        createAlert("green_gw", "black_gw", true, asDate(now.minusMinutes(10)));
        createAlert("green_gw", "black_gw", true, asDate(now.minusMinutes(20)));
        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }


    public void createAlert(String fromParty, String toParty, boolean processed, Date reportingTime) {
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
    }

    @Test
    @Transactional
    public void findRetryAlertsOnParty() {

        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "blue_gw");
        alertCriteria.getParameters().put("TO_PARTY", "red_gw");
        alertCriteria.setPage(0);
        alertCriteria.setPageSize(10);
        final List<Alert> alerts = alertDao.filterAlerts(alertCriteria);
        assertEquals(2, alerts.size());
        alerts.forEach(alert1 -> alert1.getEvents().
                forEach(event1 -> event1.getProperties().
                        forEach((ke, eventProperty) -> LOG.info("Key[{}] value[{}]", ke, eventProperty.getValue()))));
    }

    @Test
    @Transactional
    public void findRetryAlertsOnPartyButProcessed() {
        createAlert("black_gw", "red_gw", true, null);
        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "black_gw");
        alertCriteria.getParameters().put("TO_PARTY", "red_gw");
        alertCriteria.setProcessed(true);
        alertCriteria.setPage(0);
        alertCriteria.setPageSize(10);
        final List<Alert> alerts = alertDao.filterAlerts(alertCriteria);
        assertEquals(1, alerts.size());
        alerts.forEach(alert1 -> alert1.getEvents().
                forEach(event1 -> event1.getProperties().
                        forEach((ke, eventProperty) -> LOG.info("Key[{}] value[{}]", ke, eventProperty.getValue()))));
    }

    @Test
    public void findRetryAlertsOnPartyAndReportingTime() {
        final LocalDateTime now = LocalDateTime.now();
        final Date reportingDate = asDate(now.minusMinutes(15));
        final Date reportingFrom = asDate(now.minusMinutes(16));
        final Date reportingTo = asDate(now.minusMinutes(14));
        createAlert("blue_gw", "red_gw", true, reportingDate);
        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "blue_gw");
        alertCriteria.getParameters().put("TO_PARTY", "red_gw");
        alertCriteria.setReportingFrom(reportingFrom);
        alertCriteria.setReportingTo(reportingTo);
        alertCriteria.setProcessed(true);
        alertCriteria.setPage(0);
        alertCriteria.setPageSize(10);
        final List<Alert> alerts = alertDao.filterAlerts(alertCriteria);
        assertEquals(1, alerts.size());
        Alert alert = alerts.get(0);
        assertNotNull(alert.getCreationTime());
        assertNotNull(alert.getModificationTime());

        assertEquals(alert.getCreationTime(), alert.getModificationTime());
    }

    @Test
    public void countAlerts() {
        final LocalDateTime now = LocalDateTime.now();
        final Date reportingDate = asDate(now.minusMinutes(25));
        final Date reportingFrom = asDate(now.minusMinutes(26));
        final Date reportingTo = asDate(now.minusMinutes(24));
        createAlert("blue_gw", "red_gw", true, reportingDate);
        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "blue_gw");
        alertCriteria.getParameters().put("TO_PARTY", "red_gw");
        alertCriteria.setReportingFrom(reportingFrom);
        alertCriteria.setReportingTo(reportingTo);
        alertCriteria.setProcessed(true);
        final Long count = alertDao.countAlerts(alertCriteria);
        assertEquals(1, count.intValue());
    }

    @Test
    public void countAlertsFrom() {
        final LocalDateTime now = LocalDateTime.now();

        final AlertCriteria alertCriteria = new AlertCriteria();
        alertCriteria.getParameters().put("FROM_PARTY", "green_gw");
        alertCriteria.getParameters().put("TO_PARTY", "black_gw");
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
        alertCriteria.getParameters().put("FROM_PARTY", "green_gw");
        alertCriteria.getParameters().put("TO_PARTY", "black_gw");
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
        final Date deletionDate = asDate(now.plusDays(1));
        final Date reportingDate = asDate(now);
        createAlert("blue_gw", "red_gw", true, reportingDate);
        alertDao.deleteAlerts(deletionDate);
        assertEquals(Collections.emptyList(), alertDao.findRetryAlerts());
    }
}
