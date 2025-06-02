package eu.domibus.core.message;


import eu.domibus.plugin.BackendConnector;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.UUID;

/**
 * @author idragusa
 * @since 5.0
 */
public class DeleteReceivedMessageIT extends DeleteMessageAbstractIT {
    /**
     * Test to delete a received message
     */
    @Test
    public void testReceiveDeleteMessage() throws Exception {
        BackendConnector backendConnector = Mockito.mock(BackendConnector.class);
        Mockito.when(backendConnectorProvider.getBackendConnector(Mockito.any(String.class))).thenReturn(backendConnector);

        uploadPMode(SERVICE_PORT);
        String messageId = receiveMessageToDelete(UUID.randomUUID() + "@domibus.eu");

        itTestsService.deleteAllMessages(messageId);
    }
}
