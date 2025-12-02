package eu.domibus.tomcat.server;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.management.*;

@ExtendWith(MockitoExtension.class)
public class ServerInfoServiceImplTest {

    @InjectMocks
    @Spy
    ServerInfoServiceImpl serverInfoService;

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
}
