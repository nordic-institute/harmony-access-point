package eu.domibus.core.clustering;

import eu.domibus.api.cluster.Command;
import eu.domibus.api.cluster.CommandProperty;
import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.messaging.MessageConstants;
import jakarta.jms.Topic;
import mockit.Mocked;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DEPLOYMENT_CLUSTERED;
import static org.mockito.Mockito.verify;

/**
 * @author Catalin Enache
 * @since 4.1
 */
@ExtendWith(MockitoExtension.class)
public class SignalServiceImplTest {

    @Mock
    protected JMSManager jmsManager;

    @Mock
    protected Topic clusterCommandTopic;

    @Mock
    protected DomainContextProvider domainContextProvider;

    @Mock
    protected DomibusConfigurationService domibusConfigurationService;

    @Mock
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Spy
    @InjectMocks
    SignalServiceImpl signalService;

    @Test
    public void testSignalTrustStoreUpdate_NoException_MessageSent(final @Mocked Domain domain) {
        //tested method
        signalService.signalTrustStoreUpdate(domain);
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(signalService).sendMessage(captor.capture());

        final Map<String, String> commandPropertiesActual = captor.getValue();
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertEquals(Command.RELOAD_TRUSTSTORE, commandPropertiesActual.get(Command.COMMAND));
        Assertions.assertEquals(domain.getCode(), commandPropertiesActual.get(MessageConstants.DOMAIN));
    }

    @Test
    public void testSignalPModeUpdate_NoException_MessageSent() {
        Mockito.when(domainContextProvider.getCurrentDomain()).thenReturn(DomainService.DEFAULT_DOMAIN);

        //tested method
        signalService.signalPModeUpdate();
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(signalService).sendMessage(captor.capture());

        final Map<String, String> commandPropertiesActual = captor.getValue();
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertEquals(Command.RELOAD_PMODE, commandPropertiesActual.get(Command.COMMAND));
        Assertions.assertEquals(domainContextProvider.getCurrentDomain().getCode(), commandPropertiesActual.get(MessageConstants.DOMAIN));
    }


    @Test
    public void testSignalLoggingSetLevel_NoException_MessageSent() {
        final String name = "eu.domibus";
        final String level = "INFO";


        //tested method
        signalService.signalLoggingSetLevel(name, level);
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(signalService).sendMessage(captor.capture());

        final Map<String, String> commandPropertiesActual = captor.getValue();
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertEquals(Command.LOGGING_SET_LEVEL, commandPropertiesActual.get(Command.COMMAND));
        Assertions.assertEquals(level, commandPropertiesActual.get(CommandProperty.LOG_LEVEL));
        Assertions.assertEquals(name, commandPropertiesActual.get(CommandProperty.LOG_NAME));
    }

    @Test
    public void testSignalResetLogging_NoException_MessageSent() {
        //tested method
        signalService.signalLoggingReset();
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(signalService).sendMessage(captor.capture());

        final Map<String, String> commandPropertiesActual = captor.getValue();
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertEquals(Command.LOGGING_RESET, commandPropertiesActual.get(Command.COMMAND));
    }


    @Test
    public void testSendMessage_NoException_MessageSent() {
        //tested method
        Map<String, String> commandProperties = new HashMap<>();

        Mockito.when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DEPLOYMENT_CLUSTERED)).thenReturn(true);

        signalService.sendMessage(commandProperties);
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(jmsManager).sendMessageToTopic(Mockito.any(), Mockito.any(), Mockito.anyBoolean());
    }

    @Test
    public void signalMessageFiltersUpdated() {
        Mockito.when(domainContextProvider.getCurrentDomain()).thenReturn(DomainService.DEFAULT_DOMAIN);

        //tested method
        signalService.signalMessageFiltersUpdated();
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(signalService).sendMessage(captor.capture());

        final Map<String, String> commandPropertiesActual = captor.getValue();
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertEquals(Command.MESSAGE_FILTER_UPDATE, commandPropertiesActual.get(Command.COMMAND));
    }

    @Test
    public void signalClearCaches() {
        Mockito.when(domainContextProvider.getCurrentDomainSafely()).thenReturn(DomainService.DEFAULT_DOMAIN);

        //tested method
        signalService.signalClearCaches();
        signalService.tlsMshCertificateListeners = new ArrayList<>();
        signalService.domibusCertificateListeners = new ArrayList<>();

        // Capture the argument of the doSomething function
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(signalService).sendMessage(captor.capture());

        final Map<String, String> commandPropertiesActual = captor.getValue();
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertNotNull(commandPropertiesActual);
        Assertions.assertEquals(Command.EVICT_CACHES, commandPropertiesActual.get(Command.COMMAND));
    }
}
