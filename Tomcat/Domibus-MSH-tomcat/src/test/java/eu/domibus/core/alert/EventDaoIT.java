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

    private void createEvent(String fromParty) {
        Event event = new Event();

        event.addProperty(FROM_PARTY, getStringEventProperty(fromParty));
        event.setType(EventType.MSG_STATUS_CHANGED);
        event.setReportingTime(new Date());

        eventDao.create(event);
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
