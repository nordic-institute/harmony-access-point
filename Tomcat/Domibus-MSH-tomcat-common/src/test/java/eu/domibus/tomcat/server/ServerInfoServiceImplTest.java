package eu.domibus.tomcat.server;

import eu.domibus.api.property.DomibusPropertyProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.management.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DEPLOYMENT_CLUSTERED;

@ExtendWith(MockitoExtension.class)
public class ServerInfoServiceImplTest {

    private static final String DOMIBUS_NODE_ID_PROPERTY = "domibus.node.id";

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @InjectMocks
    @Spy
    ServerInfoServiceImpl serverInfoService;

    @AfterEach
    public void clearNodeIdProperty() {
        System.clearProperty(DOMIBUS_NODE_ID_PROPERTY);
    }

    @Test
    public void getServerPortWhenJmxCallSucceeds() throws ReflectionException, MalformedObjectNameException, AttributeNotFoundException, InstanceNotFoundException, MBeanException {
        Mockito.when(serverInfoService.getPortUsingJmx()).thenReturn(8090);
        Assertions.assertEquals(8090, serverInfoService.getServerPort());
    }

    @Test
    public void getServerPortWhenJmxPortCannotBeFoundCallFails() throws ReflectionException, MalformedObjectNameException, AttributeNotFoundException, InstanceNotFoundException, MBeanException {
        Mockito.when(serverInfoService.getPortUsingJmx()).thenReturn(null);
        Assertions.assertEquals(8080, serverInfoService.getServerPort());
    }

    @Test
    public void getServerNameWhenNotClustered_returnsJmxHostUnchanged() {
        Mockito.doReturn("localhost").when(serverInfoService).lookupJmxHostName();
        Mockito.when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)).thenReturn(false);

        Assertions.assertEquals("localhost", serverInfoService.getServerName());
    }

    @Test
    public void getServerNameWhenClusteredAndHostIsLocalhostAndNodeIdSet_appendsNodeId() {
        Mockito.doReturn("localhost").when(serverInfoService).lookupJmxHostName();
        Mockito.when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)).thenReturn(true);
        System.setProperty(DOMIBUS_NODE_ID_PROPERTY, "N1");

        Assertions.assertEquals("localhostN1", serverInfoService.getServerName());
    }

    @Test
    public void getServerNameWhenClusteredAndHostIsLocalhostAndNodeIdUnset_returnsHostUnchanged() {
        Mockito.doReturn("localhost").when(serverInfoService).lookupJmxHostName();
        Mockito.when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)).thenReturn(true);
        // domibus.node.id is absent to exercise the null-safe guard

        Assertions.assertEquals("localhost", serverInfoService.getServerName());
    }

    @Test
    public void getServerNameWhenClusteredAndHostIsCustom_doesNotAppendNodeId() {
        Mockito.doReturn("ap-node-1").when(serverInfoService).lookupJmxHostName();
        Mockito.when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)).thenReturn(true);
        System.setProperty(DOMIBUS_NODE_ID_PROPERTY, "N1");

        Assertions.assertEquals("ap-node-1", serverInfoService.getServerName());
    }
}
