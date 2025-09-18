package eu.domibus.plugin.ws.webservice;

import org.springframework.stereotype.Service;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.GregorianCalendar;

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
        return xmlGregorianCalendar.toGregorianCalendar().toZonedDateTime().toLocalDateTime();
    }
}
