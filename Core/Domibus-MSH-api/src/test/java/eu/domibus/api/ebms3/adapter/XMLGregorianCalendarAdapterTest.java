package eu.domibus.api.ebms3.adapter;

import eu.domibus.api.exceptions.DomibusDateTimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class XMLGregorianCalendarAdapterTest {

    private XMLGregorianCalendarAdapter adapter;
    private DatatypeFactory datatypeFactory;

    @BeforeEach
    void setUp() throws Exception {
        adapter = new XMLGregorianCalendarAdapter();
        datatypeFactory = DatatypeFactory.newInstance();
    }

    @Test
    void unmarshal_withDateTimeUTC_returnsDate() throws Exception {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11T00:00:00Z");

        Date result = adapter.unmarshal(calendar);

        assertNotNull(result);
    }

    @Test
    void unmarshal_withDateTimeNoTZ_returnsDate() throws Exception {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11T00:00:00");

        Date result = adapter.unmarshal(calendar);

        assertNotNull(result);
    }

    @Test
    void unmarshal_withDateTimeMillis_returnsDate() throws Exception {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11T00:00:00.000Z");

        Date result = adapter.unmarshal(calendar);

        assertNotNull(result);
    }

    @Test
    void unmarshal_withDateTimeOffset_returnsDate() throws Exception {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11T23:00:00+03:00");

        Date result = adapter.unmarshal(calendar);

        assertNotNull(result);
    }

    @Test
    void unmarshal_withDateOnly_throwsException() {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11");

        assertThrows(DomibusDateTimeException.class, () -> adapter.unmarshal(calendar));
    }

    @Test
    void unmarshal_withTimeOnly_throwsException() {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar();
        calendar.setHour(0);
        calendar.setMinute(0);
        calendar.setSecond(0);
        calendar.setTimezone(0);

        assertThrows(DomibusDateTimeException.class, () -> adapter.unmarshal(calendar));
    }

    @Test
    void requireDateTime_withNull_doesNotThrow() {
        assertDoesNotThrow(() -> XMLGregorianCalendarAdapter.requireDateTime(null));
    }

    @Test
    void marshal_producesDateTimeType() throws Exception {
        Date date = new Date();

        XMLGregorianCalendar result = adapter.marshal(date);

        assertNotNull(result);
        assertEquals(DatatypeConstants.DATETIME, result.getXMLSchemaType());
    }
}
