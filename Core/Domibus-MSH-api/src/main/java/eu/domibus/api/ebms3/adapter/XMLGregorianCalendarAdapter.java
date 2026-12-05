package eu.domibus.api.ebms3.adapter;

import eu.domibus.api.exceptions.DomibusDateTimeException;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/**
 *
 * XMLAdapter to transform XMLGregorianCalendar to Date with timezone=UTC
 *
 * @author Christian Koch, Stefan Mueller
 * @version 1.0
 * @since 3.0
 */
public class XMLGregorianCalendarAdapter extends XmlAdapter<XMLGregorianCalendar, Date> {
    private final DatatypeFactory datatypeFactory;

    public XMLGregorianCalendarAdapter() throws DatatypeConfigurationException {
        this.datatypeFactory = DatatypeFactory.newInstance();
    }

    @Override
    /**
     * {@inheritDoc}
     */
    public Date unmarshal(final XMLGregorianCalendar xmlGregorianCalendar) throws Exception {
        requireDateTime(xmlGregorianCalendar);
        final GregorianCalendar utcGregorianCalendar = xmlGregorianCalendar.toGregorianCalendar();
        utcGregorianCalendar.setTimeZone(TimeZone.getTimeZone("UTC"));
        return utcGregorianCalendar.getTime();
    }

    /**
     * Validates that the given {@link XMLGregorianCalendar} represents an xsd:dateTime value.
     * <p>
     * JAXB 4.x (Jakarta XML Binding) no longer enforces {@code @XmlSchemaType(name = "dateTime")}
     * during unmarshalling, accepting any valid XML Schema temporal type (xsd:date, xsd:time, etc.).
     * This method restores the xsd:dateTime enforcement required by ebMS 3.0 Section 5.2.2.1.
     *
     * @param calendar the XMLGregorianCalendar to validate
     * @throws DomibusDateTimeException if the value is not xsd:dateTime
     */
    public static void requireDateTime(XMLGregorianCalendar calendar) {
        if (calendar != null && !DatatypeConstants.DATETIME.equals(calendar.getXMLSchemaType())) {
            throw new DomibusDateTimeException(calendar.toString());
        }
    }

    @Override
    /**
     * {@inheritDoc}
     */
    public XMLGregorianCalendar marshal(final Date date) throws Exception {
        final GregorianCalendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        calendar.setTime(date);
        return this.datatypeFactory.newXMLGregorianCalendar(calendar);
    }
}
