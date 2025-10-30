package eu.domibus.core.message.retention;

import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.common.MessageStatusChangeEvent;
import eu.domibus.common.NotificationType;
import eu.domibus.core.message.DeleteMessageAbstractIT;
import eu.domibus.core.message.MessageStatusDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.plugin.BackendConnectorHelper;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.plugin.BackendConnector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.lang.Integer.MAX_VALUE;
import static org.junit.jupiter.api.Assertions.*;

public class MessageRetentionDefaultServiceIT extends DeleteMessageAbstractIT {

    public static final String MPC_URI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";
    public static final String MPC_URI_CASE_INSENSITIVE = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMpc";
    private final String msgId = UUID.randomUUID() + "@domibus.eu";

    @Autowired
    private UserMessageLogDao userMessageLogDao;

    @Autowired
    private MessageStatusDao messageStatusDao;

    @Autowired
    MessageRetentionDefaultServiceTestHelper messageRetentionDefaultServiceTestHelper;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    private MessageRetentionDefaultService service;

    @Autowired
    BackendConnectorHelper backendConnectorHelper;

    ArgumentCaptor<MessageStatusChangeEvent> argCaptor = ArgumentCaptor.forClass(MessageStatusChangeEvent.class);

    BackendConnector backendConnector = Mockito.mock(BackendConnector.class);

    @BeforeEach
    public void setupInfrastructure() {
        Mockito.when(backendConnectorProvider.getBackendConnector(Mockito.any(String.class)))
                .thenReturn(backendConnector);
    }

    @AfterEach
    public void clean() {
        itTestsService.deleteAllMessages(msgId);
    }

    @Test
    public void deleteExpiredNotDownloaded_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE, MAX_VALUE);

        receiveMessageToDelete(msgId);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "received", 10);
        //when
        service.deleteExpiredNotDownloadedMessages(MPC_URI, 100, false);
        //then
        assertNull(userMessageLogDao.findByMessageId(msgId));
    }

    @Test
    public void deleteExpiredNotDownloaded_deletesAll_MPC_URI_CASE_INSENSITIVE() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE, MAX_VALUE);

        receiveMessageToDelete(msgId);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "received", 10);
        //when
        service.deleteExpiredNotDownloadedMessages(MPC_URI_CASE_INSENSITIVE, 100, false);
        //then
        assertNull(userMessageLogDao.findByMessageId(msgId));
    }

    @Test
    public void deleteExpiredNotDownloaded_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE, MAX_VALUE);

        receiveMessageToDelete(msgId);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "received", 10);
        //when
        service.deleteExpiredNotDownloadedMessages(MPC_URI, 100, false);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);
    }

    @Test
    public void deleteExpiredDownloaded_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.DOWNLOADED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "downloaded", 10);
        //when
        service.deleteExpiredDownloadedMessages(MPC_URI, 100, false);
        //then

        assertNull(userMessageLogDao.findByMessageId(msgId));
    }

    @Test
    public void deleteExpiredDownloaded_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.DOWNLOADED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "downloaded", 10);

        Mockito.when(backendConnectorHelper.getRequiredNotificationTypeList(backendConnector))
                .thenReturn(List.of(NotificationType.MESSAGE_STATUS_CHANGE));

        //when
        service.deleteExpiredDownloadedMessages(MPC_URI, 100, false);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));

        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);

        Mockito.verify(backendConnector, Mockito.times(1))
                .messageStatusChanged(argCaptor.capture());
        MessageStatusChangeEvent event = argCaptor.getValue();
        assertEquals(eu.domibus.common.MessageStatus.DOWNLOADED, event.getFromStatus());
        assertEquals(eu.domibus.common.MessageStatus.DELETED, event.getToStatus());
        assertEquals(msgId, event.getMessageId());
    }


    @Test
    public void deleteExpiredSent_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, 0, 0);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        //when
        service.deleteExpiredSentMessages(MPC_URI, 100, false);
        //then

        assertNull(userMessageLogDao.findByMessageId(msgId));

    }

    @Test
    public void deleteExpiredSent_deletesAll_ifIsNotDeleteMessageMetadataAndZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(false, 0, MAX_VALUE, MAX_VALUE, 0, 2, 0);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.ACKNOWLEDGED);

        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "deleted", 10);

        //when
        service.deleteExpiredSentSuccessMessages(MPC_URI, 100, false, 2);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);
    }


    @Test
    public void deleteExpiredSent_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, 0, 0);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        //when
        service.deleteExpiredSentMessages(MPC_URI, 100, false);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));

        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);
    }

    @Test
    public void deleteExpiredSentSuccess_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, 2, MAX_VALUE);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        //when
        service.deleteExpiredSentSuccessMessages(MPC_URI, 100, false, 2);
        //then

        assertNull(userMessageLogDao.findByMessageId(msgId));

    }

    @Test
    public void deleteExpiredSentSuccess_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, 2, MAX_VALUE);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        //when
        service.deleteExpiredSentSuccessMessages(MPC_URI, 100, false, 2);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));

        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);
    }

    @Test
    public void deleteExpiredSentFailure_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, 2);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.SEND_FAILURE);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        //when
        service.deleteExpiredSentFailureMessages(MPC_URI, 100, false, 2);
        //then

        assertNull(userMessageLogDao.findByMessageId(msgId));

    }

    @Test
    public void deleteExpiredSentFailure_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, 2);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.SEND_FAILURE);

        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "deleted", 10);

        //when
        service.deleteExpiredSentFailureMessages(MPC_URI, 100, false, 2);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);
    }

    @Test
    public void deleteExpiredSent_deletesAll_ifIsDeleteMessageMetadataAndNonZeroOffset() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, 0, 0);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.SEND_FAILURE);

        messageDaoTestUtil.makeMessageFieldOlder(msgId, "modificationTime", 10);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "deleted", 10);

        //when
        service.deleteExpiredSentMessages(MPC_URI, 100, false);
        //then

        assertNotNull(userMessageLogDao.findByMessageId(msgId));
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(msgId);
    }

    @Test
    public void deleteExpiredPayloadDeleted_deletesAll_ifIsDeleteMessageMetadata() throws Exception {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, 0, 0);

        receiveMessageToDelete(msgId);
        setMessageStatus(msgId, MessageStatus.DELETED);
        messageDaoTestUtil.makeMessageFieldOlder(msgId, "deleted", 10);
        //when
        service.deleteExpiredPayloadDeletedMessages(MPC_URI, 100, false);
        //then

        assertNull(userMessageLogDao.findByMessageId(msgId));

    }

    private void setMessageStatus(String msgId, MessageStatus status) {
        UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(msgId);
        userMessageLog.setMessageStatus(messageStatusDao.findOrCreate(status));
        userMessageLogDao.update(userMessageLog);
    }

    private void uploadPmodeWithCustomMpc(boolean isDeleteMessageMetadata, int metadataOffset, int undownloaded, int downloaded, int sent, int sentSuccess, int sentFailure) throws IOException, XmlProcessingException {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("MPC_PLACEHOLDER",
                "<mpc name=\"defaultMpc\"" +
                        " qualifiedName=\"" + MPC_URI + "\"" +
                        " enabled=\"true\"" +
                        " default=\"true\"" +
                        " retention_downloaded=\"" + downloaded + "\"" +
                        " retention_undownloaded=\"" + undownloaded + "\"" +
                        " retention_sent=\"" + sent + "\"" +
                        " delete_message_metadata=\"" + isDeleteMessageMetadata + "\"" +
                        " retention_metadata_offset=\"" + metadataOffset + "\"" +
                        " retention_sent_success=\"" + sentSuccess + "\"" +
                        " retention_sent_failure=\"" + sentFailure + "\"" +
                        "/>");
        uploadPMode(SERVICE_PORT, "dataset/pmode/PMode_custom_mpc.xml", toReplace);
    }

}
