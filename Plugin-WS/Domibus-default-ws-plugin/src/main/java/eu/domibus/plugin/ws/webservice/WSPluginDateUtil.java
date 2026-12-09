package eu.domibus.plugin.ws.webservice;

import org.springframework.stereotype.Service;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;

@Service
public class WSPluginDateUtil {

    public XMLGregorianCalendar fromLocalDateTime(LocalDateTime dateTime) {
        if(dateTime == null) {
            return null;
        }

        final ZonedDateTime zonedDateTime = ZonedDateTime.ofInstant(dateTime.toInstant(ZoneOffset.UTC), ZoneId.systemDefault());
        GregorianCalendar gcal = GregorianCalendar.from(zonedDateTime);
        try {
            XMLGregorianCalendar xcal = DatatypeFactory.newInstance().newXMLGregorianCalendar(gcal);
            return xcal;
        } catch (DatatypeConfigurationException e) {
            throw new RuntimeException(e);
        }
    }

    public XMLGregorianCalendar fromNow() {
        final GregorianCalendar gregorianCalendar = GregorianCalendar.from(ZonedDateTime.now(ZoneOffset.UTC));
        try {
            final XMLGregorianCalendar xmlGregorianCalendar = DatatypeFactory.newInstance().newXMLGregorianCalendar(gregorianCalendar);
            return xmlGregorianCalendar;
        } catch (DatatypeConfigurationException e) {
            throw new RuntimeException(e);
        }
    }

    public LocalDateTime toLocalDateTime(XMLGregorianCalendar xmlGregorianCalendar) {
        if(xmlGregorianCalendar == null) {
            return null;
        }
        requireDateTime(xmlGregorianCalendar);
        return xmlGregorianCalendar.toGregorianCalendar().toZonedDateTime().toLocalDateTime();
    }

    /**
     * Validates that the given {@link XMLGregorianCalendar} represents an xsd:dateTime value.
     * JAXB 4.x no longer enforces {@code @XmlSchemaType(name = "dateTime")} during unmarshalling.
     *
     * @param calendar the XMLGregorianCalendar to validate
     * @throws IllegalArgumentException if the value is not xsd:dateTime
     */
    private static void requireDateTime(XMLGregorianCalendar calendar) {
        if (calendar != null && !DatatypeConstants.DATETIME.equals(calendar.getXMLSchemaType())) {
            throw new IllegalArgumentException("Expected xsd:dateTime but got " +
                    calendar.getXMLSchemaType().getLocalPart() + ": [" + calendar + "]");
        }
    }

    public XMLGregorianCalendar fromDate(Date timestamp) {
        if(timestamp == null) {
            return null;
        }
        final GregorianCalendar gregorianCalendar = new GregorianCalendar(TimeZone.getTimeZone(ZoneOffset.UTC));
        gregorianCalendar.setTime(timestamp);
        try {
            return DatatypeFactory.newInstance().newXMLGregorianCalendar(gregorianCalendar);
        } catch (DatatypeConfigurationException e) {
            throw new RuntimeException(e);
        }
    }
}
