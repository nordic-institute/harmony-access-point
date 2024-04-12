package eu.domibus.core.message.retention;

import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.MessageStatusEntity;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.common.MessageStatusChangeEvent;
import eu.domibus.common.NotificationType;
import eu.domibus.core.message.DeleteMessageAbstractIT;
import eu.domibus.core.message.MessageStatusDao;
import eu.domibus.core.message.PartInfoDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.plugin.BackendConnectorHelper;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.plugin.BackendConnector;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.*;
import org.junit.After;
import org.junit.Before;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.xml.sax.SAXException;

import javax.annotation.PostConstruct;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.soap.SOAPException;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

import static java.lang.Integer.MAX_VALUE;
import static org.junit.jupiter.api.Assertions.*;

@Disabled
public class MessageRetentionDefaultServiceIT extends DeleteMessageAbstractIT {

    public static final String MPC_URI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";

    @Autowired
    private UserMessageLogDao userMessageLogDao;

    @Autowired
    private PartInfoDao partInfoDao;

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
        deleteAllMessages();
    }

    @Test
    public void deleteExpiredNotDownloaded_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, 0, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "received", 10);
        //when
        service.deleteExpiredNotDownloadedMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertTrue(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have:\n" + getMessageDetails(initialMap, finalMap));
    }

    @Test
    public void deleteExpiredNotDownloaded_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE,MAX_VALUE,MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "received", 10);
        //when
        service.deleteExpiredNotDownloadedMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting the metadata to not be deleted but instead all data has been removed");
        assertMedatadaNotDeleted(initialMap, finalMap);
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(messageId);
    }

    private static void assertMedatadaNotDeleted(Map<String, Integer> initialMap, Map<String, Integer> finalMap) {
        assertDataNotDeletedInTable("tb_signal_message_log", 1, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_user_message", 1, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_part_info", 1, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_user_message_raw", 1, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_user_message_log", 1, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_part_properties", 2, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_message_properties", 2, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_signal_message", 1, initialMap, finalMap);
        assertDataNotDeletedInTable("tb_receipt", 1, initialMap, finalMap);
    }


    private static void assertDataNotDeletedInTable(String table, int expectedRecordCount, Map<String, Integer> initialMap, Map<String, Integer> finalMap) {
        assertEquals(                initialMap.getOrDefault(table, 0) + expectedRecordCount, (int) finalMap.getOrDefault(table, 0), "Expecting data to not be deleted from " + table);
    }

    @Test
    public void deleteExpiredDownloaded_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.DOWNLOADED);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "downloaded", 10);
        //when
        service.deleteExpiredDownloadedMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertTrue(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have:\n" + getMessageDetails(initialMap, finalMap));
    }

    @Test
    @Disabled("EDELIVERY-6896")
    public void deleteExpiredDownloaded_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.DOWNLOADED);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "downloaded", 10);

        Mockito.when(backendConnectorHelper.getRequiredNotificationTypeList(backendConnector)).thenReturn(Arrays.asList(NotificationType.MESSAGE_STATUS_CHANGE));

        //when
        service.deleteExpiredDownloadedMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting the metadata to not be deleted but instead all data has been removed");
        assertMedatadaNotDeleted(initialMap, finalMap);
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(messageId);

        Mockito.verify(backendConnector, Mockito.times(1))
                .messageStatusChanged(argCaptor.capture());
        MessageStatusChangeEvent event = argCaptor.getValue();
        assertEquals(eu.domibus.common.MessageStatus.DOWNLOADED, event.getFromStatus());
        assertEquals(eu.domibus.common.MessageStatus.DELETED, event.getToStatus());
        assertEquals(messageId, event.getMessageId());
    }


    @Test
    public void deleteExpiredSent_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        //when
        service.deleteExpiredSentMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertTrue(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have:\n" + getMessageDetails(initialMap, finalMap));
    }

    @Test
    public void deleteExpiredSent_deletesAll_ifIsNotDeleteMessageMetadataAndZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(false, 0, MAX_VALUE, MAX_VALUE, 0, 2,0);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.ACKNOWLEDGED);

        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "deleted", 10);

        //when
        service.deleteExpiredSentSuccessMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have");
    }


    @Test
    public void deleteExpiredSent_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil. makeMessageFieldOlder(messageId, "modificationTime", 10);
        //when
        service.deleteExpiredSentMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting the metadata to not be deleted but instead all data has been removed");
        assertMedatadaNotDeleted(initialMap, finalMap);
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(messageId);
    }

    @Test
    public void deleteExpiredSentSuccess_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, 2, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        //when
        service.deleteExpiredSentSuccessMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertTrue(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have:\n" + getMessageDetails(initialMap, finalMap));
    }

    @Test
    public void deleteExpiredSentSuccess_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, 2, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.ACKNOWLEDGED);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        //when
        service.deleteExpiredSentSuccessMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting the metadata to not be deleted but instead all data has been removed");
        assertMedatadaNotDeleted(initialMap, finalMap);
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(messageId);
    }

    @Test
    public void deleteExpiredSentFailure_deletesAll_ifIsDeleteMessageMetadataAndZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, 2);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.SEND_FAILURE);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        //when
        service.deleteExpiredSentFailureMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertTrue(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have:\n" + getMessageDetails(initialMap, finalMap));
    }

    @Test
    public void deleteExpiredSentFailure_deletesOnlyPayload_ifIsDeleteMessageMetadataAndNotZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, 2);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.SEND_FAILURE);

        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "deleted", 10);

        //when
        service.deleteExpiredSentFailureMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting the metadata to not be deleted but instead all data has been removed");
        assertMedatadaNotDeleted(initialMap, finalMap);
        messageRetentionDefaultServiceTestHelper.assertPayloadDeleted(messageId);
    }

    @Test
    public void deleteExpiredSent_deletesAll_ifIsDeleteMessageMetadataAndNonZeroOffset() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, MAX_VALUE, MAX_VALUE, MAX_VALUE, 0, 0, 2);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.SEND_FAILURE);

        messageDaoTestUtil.makeMessageFieldOlder(messageId, "modificationTime", 10);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "deleted", 10);

        //when
        service.deleteExpiredSentMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertFalse(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have");
    }

    @Test
    public void deleteExpiredPayloadDeleted_deletesAll_ifIsDeleteMessageMetadata() throws XmlProcessingException, IOException, SOAPException, ParserConfigurationException, SAXException {
        //given
        uploadPmodeWithCustomMpc(true, 0, MAX_VALUE, MAX_VALUE, 2, MAX_VALUE, MAX_VALUE);
        Map<String, Integer> initialMap = messageDBUtil.getTableCounts(tablesToExclude);
        String messageId = receiveMessageToDelete();
        setMessageStatus(messageId, MessageStatus.DELETED);
        messageDaoTestUtil.makeMessageFieldOlder(messageId, "deleted", 10);
        //when
        service.deleteExpiredPayloadDeletedMessages(MPC_URI, 100, false);
        //then
        Map<String, Integer> finalMap = messageDBUtil.getTableCounts(tablesToExclude);
        assertTrue(CollectionUtils.isEqualCollection(initialMap.entrySet(), finalMap.entrySet()),
                "Expecting all data to be deleted but instead we have:\n" + getMessageDetails(initialMap, finalMap));
    }

    private static String getMessageDetails(Map<String, Integer> initialMap, Map<String, Integer> finalMap) {
        return initialMap.entrySet().stream()
                .filter(mapEntry -> !Objects.equals(mapEntry.getValue(), finalMap.get(mapEntry.getKey())))
                .map(mapEntry -> String.format("table '%s' had %d rows and now it has %d", mapEntry.getKey(), mapEntry.getValue(), finalMap.get(mapEntry.getKey())))
                .collect(Collectors.joining("\n"));
    }

    private void setMessageStatus(String messageId, MessageStatus status) {
        UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(messageId);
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
