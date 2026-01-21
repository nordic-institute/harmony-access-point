package eu.domibus.core.util;

import eu.domibus.api.property.DomibusPropertyProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.text.SimpleDateFormat;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.Locale;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATE_TIME_PATTERN_ON_SENDING;

/**
 * @author Cosmin Baciu
 * @author François Gautier
 * @since 4.2
 * <p>
 * Example of valid dateTime:
 * 2020-06-02T20:00:00
 * 2020-06-02T20:00:00Z
 * 2020-06-02T09:00:00.000Z
 * 2020-06-02T23:00:00.000+03:00
 * 2020-06-02T23:00:00+03:00
 * <p>
 * Specifications: https://www.w3.org/TR/2004/REC-xmlschema-2-20041028/datatypes.html#dateTime
 * The ·lexical space· of dateTime consists of finite-length sequences of characters of the form:
 * '-'? yyyy '-' mm '-' dd 'T' hh ':' mm ':' ss ('.' s+)? (zzzzzz)?
 */
@Configuration
public class DateTimeFormatterConfiguration {

    public static final String DOMIBUS_DATE_TIME_FORMATTER_ON_RECEIVING_BEAN = "domibusDateTimeFormatterOnReceiving";

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public DateTimeFormatterConfiguration(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Bean(DOMIBUS_DATE_TIME_FORMATTER_ON_RECEIVING_BEAN)
    public DateTimeFormatter dateTimeFormatter() {
        return new DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .append(DateTimeFormatter.ISO_LOCAL_DATE)
                .appendLiteral('T')
                .appendValue(ChronoField.HOUR_OF_DAY, 2)
                .appendLiteral(':')
                .appendValue(ChronoField.MINUTE_OF_HOUR, 2)
                .appendLiteral(':')
                .appendValue(ChronoField.SECOND_OF_MINUTE, 2)
                .optionalStart()
                // "." + 1..9 digits (up to nanos)
                .appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true)
                .optionalEnd()
                .optionalStart()
                // "Z" or "+/-HH:MM"
                .appendOffsetId()
                .optionalEnd()
                .toFormatter(Locale.getDefault(Locale.Category.FORMAT))
                .withResolverStyle(ResolverStyle.STRICT);
    }

    @Bean("xmlDateTimeFormat")
    public SimpleDateFormat simpleDateFormat() {
        return new SimpleDateFormat(domibusPropertyProvider.getProperty(DOMIBUS_DATE_TIME_PATTERN_ON_SENDING));
    }
}
