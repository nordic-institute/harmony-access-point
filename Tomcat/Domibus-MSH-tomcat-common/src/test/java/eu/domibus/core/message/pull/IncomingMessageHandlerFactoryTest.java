package eu.domibus.core.message.pull;

import eu.domibus.api.model.PartInfo;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.message.MessageExchangeConfiguration;
import jakarta.xml.soap.SOAPMessage;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class IncomingMessageHandlerFactoryTest {

    @Mock
    EbMS3MessageBuilder messageBuilder;

    @Mock
    SecurityProfileHelper securityProfileHelper;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    private SecurityProfileConfiguration securityProfileConfiguration;

    @InjectMocks
    IncomingPullRequestHandler incomingPullRequestHandler;

    @Test
    void prepareNoMessageResponse_setsPmodeKeyInExchangeContext() throws Exception {
        // Arrange: CXF current message + exchange
        Message cxfMessage = mock(Message.class);
        Exchange exchange = mock(Exchange.class);
        when(cxfMessage.getExchange()).thenReturn(exchange);

        // Arrange: PullContext + parties
        PullContext pullContext = mock(PullContext.class);
        Party initiator = mock(Party.class);
        Party responder = mock(Party.class);

        when(pullContext.getInitiator()).thenReturn(initiator);
        when(pullContext.getResponder()).thenReturn(responder);
        when(initiator.getName()).thenReturn("init");
        when(responder.getName()).thenReturn("resp");

        // Arrange: messageBuilder stub (avoid NPE and make method complete)
        SOAPMessage soap = mock(SOAPMessage.class);
        when(messageBuilder.getSoapMessage(any())).thenReturn(soap);

        try (MockedStatic<PhaseInterceptorChain> mocked = mockStatic(PhaseInterceptorChain.class)) {
            mocked.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(cxfMessage);

            // Act
            incomingPullRequestHandler.prepareNoMessageResponse(pullContext, "ref-123");

            // Assert: verify the exact value put into the exchange
            // We compute expected value the same way production code does.
            MessageExchangeConfiguration expectedCfg = new MessageExchangeConfiguration(null, "init", "resp", null, null, null);
            String expectedPmodeKey = expectedCfg.getPmodeKey();

            verify(exchange).put(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, expectedPmodeKey);
        }
    }

    @Test
    void shouldSkipAllValidationWhenPropertyIsFalse() {
        when(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        )).thenReturn(Boolean.FALSE);

        incomingPullRequestHandler.validateBodyPayloads("msg-1", List.of(mock(PartInfo.class)), securityProfileConfiguration);

        verify(domibusPropertyProvider, times(1)).getBooleanProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        );
        verifyNoInteractions(securityProfileHelper);
    }

    @Test
    void shouldThrowFaultWhenSoapBodyEncryptionIsEnabledEvenIfNoPayloads() {
        String messageId = "msg-2";

        when(domibusPropertyProvider.getBooleanProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        )).thenReturn(Boolean.TRUE);

        when(securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration)).thenReturn(true);

        Fault fault = assertThrows(Fault.class, () ->
                incomingPullRequestHandler.validateBodyPayloads(messageId, Collections.emptyList(), securityProfileConfiguration)
        );

        assertNotNull(fault.getCause(), "Fault should wrap the underlying EbMS3 exception");
        verify(securityProfileHelper, times(1)).isSoapBodyEncryptionEnabled(securityProfileConfiguration);
    }

    @Test
    void shouldReturnWhenPayloadListIsNullOrEmptyAndEncryptionDisabled() {
        when(domibusPropertyProvider.getBooleanProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        )).thenReturn(Boolean.TRUE);

        when(securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration)).thenReturn(false);

        assertDoesNotThrow(() ->
                incomingPullRequestHandler.validateBodyPayloads("msg-3", null, securityProfileConfiguration)
        );

        assertDoesNotThrow(() ->
                incomingPullRequestHandler.validateBodyPayloads("msg-3b", Collections.emptyList(), securityProfileConfiguration)
        );

        verify(securityProfileHelper, times(2)).isSoapBodyEncryptionEnabled(securityProfileConfiguration);
    }

    @Test
    void shouldNotThrowWhenAllPayloadsAreNotInBody() {
        when(domibusPropertyProvider.getBooleanProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        )).thenReturn(Boolean.TRUE);

        when(securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration)).thenReturn(false);

        PartInfo p1 = mock(PartInfo.class);
        PartInfo p2 = mock(PartInfo.class);

        when(p1.isInBody()).thenReturn(false);
        when(p2.isInBody()).thenReturn(false);

        assertDoesNotThrow(() ->
                incomingPullRequestHandler.validateBodyPayloads("msg-4", List.of(p1, p2), securityProfileConfiguration)
        );
    }

    @Test
    void shouldThrowFaultWhenAnyPayloadIsInBody() {
        String messageId = "msg-5";

        when(domibusPropertyProvider.getBooleanProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        )).thenReturn(Boolean.TRUE);

        when(securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration)).thenReturn(false);

        PartInfo inBody = mock(PartInfo.class);
        when(inBody.isInBody()).thenReturn(true);
        when(inBody.getHref()).thenReturn("cid:payload-1");

        PartInfo notInBody = mock(PartInfo.class);
        when(notInBody.isInBody()).thenReturn(false);

        Fault fault = assertThrows(Fault.class, () ->
                incomingPullRequestHandler.validateBodyPayloads(messageId, List.of(notInBody, inBody), securityProfileConfiguration)
        );

        assertNotNull(fault.getCause(), "Fault should wrap the underlying EbMS3 exception");

        // Optional stable check: message text (only if present in cause message in your Domibus version)
        String causeMsg = fault.getCause().getMessage();
        if (causeMsg != null) {
            assertTrue(causeMsg.contains("SOAP Body must be empty"), "Expected AS4 empty SOAP body message");
        }
    }

    @Test
    void shouldTreatNullPropertyAsEnabledAndProceed() {
        // BooleanUtils.isFalse(null) == false => validation continues
        when(domibusPropertyProvider.getBooleanProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED
        )).thenReturn(null);

        when(securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration)).thenReturn(false);

        PartInfo p = mock(PartInfo.class);
        when(p.isInBody()).thenReturn(false);

        assertDoesNotThrow(() ->
                incomingPullRequestHandler.validateBodyPayloads("msg-6", List.of(p), securityProfileConfiguration)
        );

        verify(securityProfileHelper, times(1)).isSoapBodyEncryptionEnabled(securityProfileConfiguration);
    }
}
