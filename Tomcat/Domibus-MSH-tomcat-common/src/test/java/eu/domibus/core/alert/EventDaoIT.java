package eu.domibus.core.alert;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.alerts.AlertLevel;
import eu.domibus.core.alerts.dao.EventDao;
import eu.domibus.core.alerts.model.common.AlertStatus;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.persist.AbstractEventProperty;
import eu.domibus.core.alerts.model.persist.Alert;
import eu.domibus.core.alerts.model.persist.Event;
import eu.domibus.core.alerts.model.persist.StringEventProperty;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Date;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author François GAUTIER
 * @since 5.2
 */
class EventDaoIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EventDaoIT.class);

    public static final String FROM_PARTY = "FROM_PARTY";

    @Autowired
    private EventDao eventDao;

    private Event createEvent(String fromParty) {
        Event event = new Event();

        event.addProperty(FROM_PARTY, getStringEventProperty(fromParty));
        event.setType(EventType.MSG_STATUS_CHANGED);
        event.setReportingTime(new Date());

        eventDao.create(event);

        return event;
    }

    private static Event createEvent(String propertyValue, String propertyName) {
        Event eventDb = new Event();
        eventDb.setType(EventType.MSG_STATUS_CHANGED);
        eventDb.setReportingTime(Calendar.getInstance().getTime());
        Alert alertDb = new Alert();
        alertDb.setAlertStatus(AlertStatus.FAILED);
        alertDb.setAlertType(AlertType.CERT_EXPIRED);
        alertDb.setMaxAttempts(1);
        alertDb.setAlertLevel(AlertLevel.HIGH);
        alertDb.addEvent(eventDb);
        eventDb.addAlert(alertDb);
        StringEventProperty propertyDb = new StringEventProperty();
        propertyDb.setStringValue(propertyValue);
        eventDb.addProperty(propertyName, propertyDb);
        return eventDb;
    }

    private static StringEventProperty getStringEventProperty(String fromParty) {
        final StringEventProperty from = new StringEventProperty();
        from.setStringValue(fromParty);
        return from;
    }

    @Test
    void findWithTypeAndPropertyValue() {
        createEvent("findWithTypeAndPropertyValue");

        Event event = eventDao.findWithTypeAndPropertyValue(EventType.MSG_STATUS_CHANGED, FROM_PARTY, "findWithTypeAndPropertyValue");
        for (Map.Entry<String, AbstractEventProperty> stringAbstractEventPropertyEntry : event.getProperties().entrySet()) {
            LOG.info("findWithTypeAndPropertyValue [{}] : [{}]", stringAbstractEventPropertyEntry.getKey(), stringAbstractEventPropertyEntry.getValue().toString());
        }
        assertNotNull(event);
        assertNotNull(event.toString());
        assertEquals(1, event.getProperties().size());

        eventDao.delete(event);
    }

    @Test
    void findWithTypeAndPropertyValue_deleteOnTime() {
        Event findWithTypeAndPropertyValue1 = createEvent("findWithTypeAndPropertyValue");
        // override the creation time with a native query
        executeInTransaction(() -> {
            em.createNativeQuery(
                            "UPDATE TB_EVENT SET CREATION_TIME = :creationTime WHERE ID_PK = :id")
                    .setParameter("creationTime", new java.sql.Timestamp(Date.from(LocalDate.now().minusDays(3).atStartOfDay().toInstant(ZoneOffset.UTC)).getTime()))
                    .setParameter("id", findWithTypeAndPropertyValue1.getEntityId())
                    .executeUpdate();
        });

        eventDao.findWithTypeAndPropertyValue(EventType.MSG_STATUS_CHANGED, FROM_PARTY, "findWithTypeAndPropertyValue");

        eventDao.deleteEventProperties(Date.from(LocalDate.now().minusDays(2).atStartOfDay().toInstant(ZoneOffset.UTC)));
        eventDao.deleteEvents(Date.from(LocalDate.now().minusDays(2).atStartOfDay().toInstant(ZoneOffset.UTC)));

        Event findWithTypeAndPropertyValue = eventDao.findWithTypeAndPropertyValue(EventType.MSG_STATUS_CHANGED, FROM_PARTY, "findWithTypeAndPropertyValue");
        assertNull(findWithTypeAndPropertyValue);
    }

    @Test
    public void testFindWithTypeAndPropertyValueWhenNotFound() {
        Event event = eventDao.findWithTypeAndPropertyValue(EventType.MSG_STATUS_CHANGED, "abc", "def");
        assertNull(event);
    }

    @Test
    public void testFindWithTypeAndPropertyValueWhenFound() {
        String propertyValue = "someValue";
        String propertyName = "someProperty";

        Event eventDb = createEvent(propertyValue, propertyName);
        eventDao.create(eventDb);

        Event event = eventDao.findWithTypeAndPropertyValue(EventType.MSG_STATUS_CHANGED, propertyName, propertyValue);

        assertEquals(eventDb, event);
    }
}
