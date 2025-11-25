package eu.domibus.tomcat.server;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.server.ServerInfoService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.management.*;
import java.lang.management.ManagementFactory;
import java.util.Set;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DEPLOYMENT_CLUSTERED;

/**
 * {@inheritDoc}
 */
@Service
public class ServerInfoServiceImpl implements ServerInfoService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ServerInfoServiceImpl.class);

    private static final String DOMIBUS_NODE_ID = "domibus.node.id";
    private static final String JMX_SERVER_NAME_ATTR = "name";

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Override
    public String getServerName() {
        //we are getting this using JMX
        //the value is set in server.xml - <Host> section
        String serverName = "localhost";
        final MBeanServer server = ManagementFactory.getPlatformMBeanServer();

        try {

            final ObjectName filterName = new ObjectName("Catalina:type=Host,host=*");
            Set<ObjectName> nameSet = server.queryNames(filterName, null);

            if (CollectionUtils.isNotEmpty(nameSet)) {
                final ObjectName objectName = nameSet.iterator().next();
                serverName = (String) server.getAttribute(objectName, JMX_SERVER_NAME_ATTR);
                LOG.debug("Get serverName=[{}]", serverName);
            }
        } catch (MalformedObjectNameException | ReflectionException |
                 InstanceNotFoundException | AttributeNotFoundException | MBeanException e) {
            LOG.warn("Unable to get server name using JMX: ", e);
        }

        if (domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)) {
            //we are appending the domibus.node.id defined in setenv.bat/sh file
            final String domibusNodeId = System.getProperty(DOMIBUS_NODE_ID);
            LOG.debug("Domibus node id=[{}]", domibusNodeId);
            serverName += domibusNodeId;
        }

        return serverName;
    }

    public int getServerPort() {
        try {
            final Integer serverPort = getPortUsingJmx();
            if (serverPort != null) {
                return serverPort;
            }
        } catch (Exception e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Unable to get server port using JMX: " + e.getMessage(), e);
        }
        LOG.debug("Unable to determine server port, returning default port 8080");
        return 8080; // we return the default port 8080
    }

    protected Integer getPortUsingJmx() throws MalformedObjectNameException, MBeanException, AttributeNotFoundException, InstanceNotFoundException, ReflectionException {
        MBeanServer mBeanServer = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = new ObjectName("Catalina:type=Connector,*");
        for (ObjectName objectName : mBeanServer.queryNames(name, null)) {
            String protocol = (String) mBeanServer.getAttribute(objectName, "protocol");
            if (protocol.contains("HTTP")) {
                return (Integer) mBeanServer.getAttribute(objectName, "port");
            }
        }
        return null;
    }
}
