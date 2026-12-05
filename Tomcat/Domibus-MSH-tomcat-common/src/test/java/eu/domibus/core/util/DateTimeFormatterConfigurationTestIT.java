package eu.domibus.core.util;

import eu.domibus.AbstractTomcatTestIT;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

import static eu.domibus.core.util.DateTimeFormatterConfiguration.DOMIBUS_DATE_TIME_FORMATTER_ON_RECEIVING_BEAN;

/**
 * @author François Gautier
 * @author Cosmin Baciu
 * @since 4.2
 */
public class DateTimeFormatterConfigurationTestIT extends AbstractTomcatTestIT {

    @Autowired
    @Qualifier(DOMIBUS_DATE_TIME_FORMATTER_ON_RECEIVING_BEAN)
    DateTimeFormatter dateTimeFormatter;


    private void parse(String s) {
        dateTimeFormatter.parse(s);
    }

    @Test
    public void format() {
        parse("2020-06-02T20:00:00");
    }

    @Test
    public void format_frac() {
        parse("2020-06-02T20:00:00.000");
    }

    @Test
    public void format_frac6() {
        parse("2020-06-02T20:00:00.000000");
    }

    @Test
    public void format_frac9() {
        parse("2020-06-02T20:00:00.000000000");
    }

    @Test
    public void format_frac7() {
        parse("2020-06-02T20:00:00.0000000");
    }

    @Test
    public void format_UTC() {
        parse("2020-06-02T20:00:00Z");
    }

    @Test
    public void format_FractionalSeconds1_UTC() {
        parse("2020-01-20T01:03:40.2Z");
    }

    /**
     * Strangely enough, this is an accepted
     */
    @Test
    public void format_FractionalSeconds2_UTC() {
        parse("2020-06-02T09:00:00.12Z");
    }

    @Test
    public void format_FractionalSeconds2() {
        parse("2020-06-02T09:00:00.12");
    }

    @Test
    public void format_FractionalSeconds3_UTC() {
        parse("2020-06-02T09:00:00.000Z");
    }

    @Test
    public void format_FractionalSeconds_timeZone() {
        parse("2020-06-02T23:00:00.000+03:00");
    }

    @Test
    public void format_FractionalSeconds6_timeZone() {
        parse("2020-06-02T23:00:00.000000+03:00");
    }

    @Test
    public void format_FractionalSeconds9_timeZone() {
        parse("2020-06-02T23:00:00.000000000+03:00");
    }

    @Test
    public void format_FractionalSeconds12_timeZone() {
        Assertions.assertThrows(DateTimeParseException.class, () -> parse("2020-06-02T23:00:00.000000000000+03:00"));
    }

    @Test
    public void format_timeZone() {
        parse("2020-06-02T23:00:00+03:00");
    }

    @Test
    public void format_z() {
        parse("2000-03-04T20:00:00z");
    }

    @Test
    public void format_leapDay() {
        parse("2024-02-29T11:22:33Z");
    }

    @Test
    public void format_FractionalSeconds1_NoTimezone() {
        parse("2020-06-02T09:00:00.0");
    }

    @Test
    public void format_zeroOffset() {
        parse("2021-10-05T12:15:30+00:00");
    }

    @Test
    public void format_negativeOffset() {
        parse("2025-01-20T10:00:00-13:00");
    }

    @Test
    public void format_invalidDay() {
        Assertions.assertThrows(DateTimeParseException.class, () -> parse("2021-04-31T10:15:30Z"));
    }

    @Test
    public void format_invalidDateTimeSeparator() {
        Assertions.assertThrows(DateTimeParseException.class, () -> parse("2021-10-05 10:15:30Z"));
    }

    @Test
    public void format_invalidLeapSecond() {
        Assertions.assertThrows(DateTimeParseException.class, () -> parse("2021-12-31T23:59:60Z"));
    }

    @Test
    public void format_invalidCommaFraction() {
        Assertions.assertThrows(DateTimeParseException.class, () -> parse("2021-10-05T10:15:30,123Z"));
    }

    @Test
    public void format_offsetWithoutColon() {
        Assertions.assertThrows(DateTimeParseException.class, () -> parse("2021-10-05T12:15:30+0200"));
    }
}
