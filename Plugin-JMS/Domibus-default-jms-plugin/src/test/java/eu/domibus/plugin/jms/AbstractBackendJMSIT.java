package eu.domibus.plugin.jms;

import eu.domibus.plugin.BackendConnector;
import eu.domibus.test.AbstractIT;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 4.0
 */
public abstract class AbstractBackendJMSIT extends AbstractIT {

    protected static final String JMS_NOT_QUEUE_NAME = "domibus.notification.jms";

    protected static final String JMS_BACKEND_IN_QUEUE_NAME = "domibus.backend.jms.inQueue";

    protected static final String JMS_BACKEND_OUT_QUEUE_NAME = "domibus.backend.jms.outQueue";

    protected static final String JMS_BACKEND_REPLY_QUEUE_NAME = "domibus.backend.jms.replyQueue";

    @Autowired
    protected JMSPluginImpl jmsPlugin;

    @Override
    protected List<BackendConnector<?, ?>> getBackendConnectors() {
        return Arrays.asList(jmsPlugin);
    }
}
