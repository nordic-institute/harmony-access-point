package eu.domibus.plugin.ws.webservice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class WSPluginDateUtilTest {

    private WSPluginDateUtil wsPluginDateUtil;
    private DatatypeFactory datatypeFactory;

    @BeforeEach
    void setUp() throws Exception {
        wsPluginDateUtil = new WSPluginDateUtil();
        datatypeFactory = DatatypeFactory.newInstance();
    }

    @Test
    void toLocalDateTime_withDateTime_returnsLocalDateTime() {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11T00:00:00Z");

        LocalDateTime result = wsPluginDateUtil.toLocalDateTime(calendar);

        assertNotNull(result);
        assertEquals(2016, result.getYear());
        assertEquals(3, result.getMonthValue());
        assertEquals(11, result.getDayOfMonth());
    }

    @Test
    void toLocalDateTime_withDateOnly_throwsException() {
        XMLGregorianCalendar calendar = datatypeFactory.newXMLGregorianCalendar("2016-03-11");

        assertThrows(IllegalArgumentException.class, () -> wsPluginDateUtil.toLocalDateTime(calendar));
    }

    @Test
    void toLocalDateTime_withNull_returnsNull() {
        assertNull(wsPluginDateUtil.toLocalDateTime(null));
    }
}
