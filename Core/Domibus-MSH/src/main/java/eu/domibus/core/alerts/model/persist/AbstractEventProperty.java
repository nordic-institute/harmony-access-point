package eu.domibus.core.alerts.model.persist;

import eu.domibus.api.model.AbstractBaseEntity;
import eu.domibus.core.alerts.model.common.EventType;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@Table(name = "TB_EVENT_PROPERTY")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@Entity

@NamedQueries({
        // no order by clause is needed here because any event property found would be reused (see EventServiceImpl.getOrCreatePersistedEvent) and it would slow down the performance
        @NamedQuery(name = "AbstractEventProperty.findWithTypeAndPropertyValue",
                query = "SELECT ep.event FROM AbstractEventProperty ep where ep.eventType=:TYPE and ep.key=:PROPERTY and ep.stringValue=:VALUE"),
        @NamedQuery(name = "AbstractEventProperty.deleteEventProperties",
                query = "DELETE FROM AbstractEventProperty                      " +
                        "        WHERE event.id IN (                            " +
                        "            SELECT e.id                                " +
                        "            FROM Event e                               " +
                        "            WHERE e.creationTime < :EVENT_LIMIT_DATE   " +
                        "        )                                              ")
})

public abstract class AbstractEventProperty<T> extends AbstractBaseEntity {

    @NotNull
    @Column(name = "PROPERTY_TYPE")
    protected String key; //NOSONAR

    @NotNull
    @ManyToOne
    @JoinColumn(name="FK_EVENT")
    private Event event; //NOSONAR

    /** This duplicates the value of event.type in order to optimize the query that is finding properties by event type and property value
     */
    @Column(name = "EVENT_TYPE")
    @Enumerated(EnumType.STRING)
    private EventType eventType;

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public Event getEvent() {
        return event;
    }

    public void setEvent(Event event) {
        this.event = event;
        if (event != null) {
            setEventType(event.getType());
        }
    }

    public EventType getEventType() {
        return eventType;
    }

    protected void setEventType(EventType eventType) {
        this.eventType = eventType;
    }

    @Transient
    public abstract T getValue();

}
