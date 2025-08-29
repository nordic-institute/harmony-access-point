package eu.domibus.core.alerts.configuration.global;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
public class CommonConfiguration {

    private final Integer alertLifeTimeInDays;

    private final Integer eventLifeTimeInDays;

    private final String sendFrom;

    private final String sendTo;

    public CommonConfiguration(final Integer alertLifeTimeInDays, Integer eventLifeTimeInDays, final String sendFrom, final String sendTo) {
        this.alertLifeTimeInDays = alertLifeTimeInDays;
        this.eventLifeTimeInDays = eventLifeTimeInDays;
        this.sendFrom = sendFrom;
        this.sendTo = sendTo;
    }

    public CommonConfiguration(final Integer alertLifeTimeInDays, Integer eventLifeTimeInDays) {
        this(alertLifeTimeInDays, eventLifeTimeInDays,"","");
    }


    public Integer getAlertLifeTimeInDays() {
        return alertLifeTimeInDays;
    }

    public Integer getEventLifeTimeInDays() {
        return eventLifeTimeInDays;
    }

    public String getSendFrom() {
        return sendFrom;
    }

    public String getSendTo() {
        return sendTo;
    }
}
