package eu.domibus.core.alerts.dao;

import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.persist.Event;
import eu.domibus.core.dao.BasicDao;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.Optional;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@Repository
public class EventDao extends BasicDao<Event> {

    public EventDao() {
        super(Event.class);
    }

    @Transactional(readOnly = true)
    public Event findWithTypeAndPropertyValue(EventType type, String property, String value) {
        TypedQuery<Event> namedQuery = em.createNamedQuery("AbstractEventProperty.findWithTypeAndPropertyValue", Event.class);
        namedQuery.setParameter("TYPE", type);
        namedQuery.setParameter("PROPERTY", property);
        namedQuery.setParameter("VALUE", value);
        namedQuery.setMaxResults(1);
        Optional<Event> existingEvent = namedQuery.getResultList().stream().findFirst();
        return existingEvent.map(event -> EventDao.init(event)).orElse(null);
    }

    private static Event init(Event event) {
        Hibernate.initialize(event.getProperties());
        Hibernate.initialize(event.getAlerts());
        return event;
    }

    @Transactional
    public void deleteEventProperties(Date eventLimitDate) {
        Query query = em.createNamedQuery("AbstractEventProperty.deleteEventProperties");
        query.setParameter("EVENT_LIMIT_DATE", eventLimitDate);
        query.executeUpdate();
    }

    @Transactional
    public void deleteEvents(Date eventLimitDate) {
        Query query = em.createNamedQuery("Event.deleteEvents");
        query.setParameter("EVENT_LIMIT_DATE", eventLimitDate);
        query.executeUpdate();
    }
}
