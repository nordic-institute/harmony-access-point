package eu.domibus.wildfly.server;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.server.ServerInfoService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DEPLOYMENT_CLUSTERED;

/**
 * {@inheritDoc}
 */
@Service
public class ServerInfoServiceImpl implements ServerInfoService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ServerInfoServiceImpl.class);

    public static final String SERVER_NAME = "jboss.server.name";
    public static final String NODE_NAME = "jboss.node.name";

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Override
    public String getServerName() {
        final String serverName = System.getProperty(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED) ? NODE_NAME : SERVER_NAME);
        LOG.debug("serverName={}", serverName);

        return serverName;
    }


}
