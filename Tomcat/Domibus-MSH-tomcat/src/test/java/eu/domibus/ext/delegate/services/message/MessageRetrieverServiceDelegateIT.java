package eu.domibus.ext.delegate.services.message;

import eu.domibus.test.AbstractIT;
import eu.domibus.test.ITTestsService;
import eu.domibus.api.plugin.BackendConnectorService;
import eu.domibus.common.ErrorResult;
import eu.domibus.common.MSHRole;
import eu.domibus.common.MessageStatus;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.messaging.DuplicateMessageException;
import eu.domibus.messaging.MessageNotFoundException;
import eu.domibus.plugin.BackendConnector;
import eu.domibus.plugin.Submission;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional
public class MessageRetrieverServiceDelegateIT extends AbstractIT {
    private static final String MESS_ID = UUID.randomUUID().toString();
    private static final String MESS_1 = "msg_ack_100";

    @Autowired
    private MessageRetrieverServiceDelegate messageRetrieverServiceDelegate;

    @Autowired
    ITTestsService itTestsService;

    @Autowired
    BackendConnectorProvider backendConnectorProvider;

    @Configuration
    static class ContextConfiguration {
        @Primary
        @Bean
        public BackendConnectorService backendConnectorProvider() {
            return Mockito.mock(BackendConnectorService.class);
        }
    }

    @Test
    public void testDownloadMessageAuthUserNok() {
        try {
            messageRetrieverServiceDelegate.checkMessageAuthorization(MESS_ID);
            Assertions.fail("It should throw AuthenticationException");
        } catch (eu.domibus.api.messaging.MessageNotFoundException adEx) {
            assertTrue(adEx.getMessage().contains("[DOM_009]:Message [" + MESS_ID + "] does not exist"));
        }
    }

    @Test
    public void testGetStatus() throws MessageNotFoundException, DuplicateMessageException {

        // When
        final MessageStatus status = messageRetrieverServiceDelegate.getStatus("not_found");
        Assertions.assertEquals(MessageStatus.NOT_FOUND, status);

    }

    @Test
    public void testGetStatus_found() throws MessageNotFoundException, DuplicateMessageException {

        // When
        final MessageStatus status = messageRetrieverServiceDelegate.getStatus(MESS_1);

        Assertions.assertEquals(MessageStatus.ACKNOWLEDGED, status);
    }

    @Test
    public void testGetStatus_mshrole_found() throws MessageNotFoundException {

        // When
        final MessageStatus status = messageRetrieverServiceDelegate.getStatus(MESS_1, MSHRole.RECEIVING);

        Assertions.assertEquals(MessageStatus.ACKNOWLEDGED, status);
    }

    @Test
    public void testGetStatus_found2() throws MessageNotFoundException {

        // When
        final MessageStatus status = messageRetrieverServiceDelegate.getStatus(230412100000000001L);

        Assertions.assertEquals(MessageStatus.ACKNOWLEDGED, status);
    }

    @Test
    public void download() throws MessageNotFoundException {

        // When
        final Submission msg = messageRetrieverServiceDelegate.downloadMessage(230412100000000001L, false);

        Assertions.assertNotNull(msg);
    }

    @Test
    public void download2() throws MessageNotFoundException {

        // When
        final Submission msg = messageRetrieverServiceDelegate.downloadMessage(MESS_1, false);

        Assertions.assertNotNull(msg);
    }

    @Test
    public void download3() throws MessageNotFoundException {
        // When
        Assertions.assertThrows(MessageNotFoundException.class, () -> messageRetrieverServiceDelegate.downloadMessage(230412100000000001L));
        //expecting error: Could not find message with entity id [230412100000000001] in status RECEIVED. Current status is [ACKNOWLEDGED]
    }

    @Test
    public void download4() throws MessageNotFoundException {
        // When
        Assertions.assertThrows(MessageNotFoundException.class, () -> messageRetrieverServiceDelegate.downloadMessage(MESS_1));
        //Could not find message with entity id [230412100000000001] in status RECEIVED. Current status is [ACKNOWLEDGED]
    }

    @Test
    public void markMessageAsDownloaded() throws Exception {
        final String messageId = "cos-23";
        uploadPMode();
        BackendConnector backendConnector = Mockito.mock(BackendConnector.class);
        Mockito.when(backendConnectorProvider.getBackendConnector(Mockito.any(String.class))).thenReturn(backendConnector);


        itTestsService.receiveMessage(messageId);

        // When
        messageRetrieverServiceDelegate.markMessageAsDownloaded(messageId);
    }

    @Test
    public void browseMessage() throws MessageNotFoundException {

        // When
        final Submission msg = messageRetrieverServiceDelegate.browseMessage(MESS_1, MSHRole.RECEIVING);

        Assertions.assertNotNull(msg);
    }

    @Test
    public void browseMessage2() throws MessageNotFoundException {

        // When
        final Submission msg = messageRetrieverServiceDelegate.browseMessage(230412100000000001L);

        Assertions.assertNotNull(msg);
    }

    @Test
    public void browseMessage3() throws MessageNotFoundException {

        // When
        final Submission msg = messageRetrieverServiceDelegate.browseMessage(MESS_1);

        Assertions.assertNotNull(msg);
    }

    @Test
    public void getErrorsForMessage() throws MessageNotFoundException, DuplicateMessageException {

        // When
        List<? extends ErrorResult> errorsForMessage = messageRetrieverServiceDelegate.getErrorsForMessage(MESS_1);

        Assertions.assertEquals(0, errorsForMessage.size());
    }
    @Test
    public void getErrorsForMessage2() throws MessageNotFoundException {

        // When
        List<? extends ErrorResult> errorsForMessage = messageRetrieverServiceDelegate.getErrorsForMessage(MESS_1, MSHRole.RECEIVING);

        Assertions.assertEquals(0, errorsForMessage.size());
    }


}
