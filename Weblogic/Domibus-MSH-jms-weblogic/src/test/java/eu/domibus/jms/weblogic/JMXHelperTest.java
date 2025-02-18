package eu.domibus.jms.weblogic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JMXHelperTest {


    private JMXHelper jmxHelper;

    @BeforeEach
    void setUp() {
        jmxHelper = new JMXHelper();
    }

    @Test
    void name() {
        String adminUrl = "t3s://domibus-test-cluster-cls:1143";
        String host = jmxHelper.getHost(adminUrl);
        String port = jmxHelper.getPort(adminUrl);

        assertEquals("1143", port);
        assertEquals("domibus-test-cluster-cls", host);
    }
}