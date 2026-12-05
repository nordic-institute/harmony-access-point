package eu.domibus.web.rest;

import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.common.MSHRole;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.ebms3.receiver.MSHWebservice;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.plugin.BackendConnector;
import eu.domibus.test.SoapMessageSecurityUtil;
import eu.domibus.test.common.SoapSampleUtil;
import eu.domibus.web.rest.ro.MessageLogRO;
import eu.domibus.web.rest.ro.MessageLogFilterRequestRO;
import eu.domibus.core.message.UserMessageRestoreDao;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.xml.soap.SOAPMessage;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * @author Ionut Breaz
 * @since 5.1
 */

class MessageResourceIT extends BaseResourceIT {

    @Autowired
    private MessageResource messageResource;

    @Autowired
    BackendConnectorProvider backendConnectorProvider;

    @Autowired
    SoapSampleUtil soapSampleUtil;

    @Autowired
    MSHWebservice mshWebservice;

    @Autowired
    SoapMessageSecurityUtil soapMessageSecurityUtil;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    UserMessageRestoreDao userMessageRestoreDao;

    private final String messageId = "43bb6883-77d2-4a41-bac4-52a485d50084@domibus.eu";
    private final String TEST_ENDPOINT_RESOURCE = "/rest/internal/admin/message";
    private final String TEST_ENDPOINT_RESTORE_MESSAGE = TEST_ENDPOINT_RESOURCE + "/restore";
    private final String TEST_ENDPOINT_RESTORE_SELECTED_FAILED_MESSAGES = TEST_ENDPOINT_RESOURCE + "/failed/restore/selected";
    private final String TEST_ENDPOINT_RESTORE_FILTERED_FAILED_MESSAGES = TEST_ENDPOINT_RESOURCE + "/failed/restore/filtered";

    @BeforeEach
    void before() throws Exception {
        super.setUp();
        uploadPMode();
        BackendConnector backendConnector = Mockito.mock(BackendConnector.class);
        Mockito.when(backendConnectorProvider.getBackendConnector(Mockito.any(String.class))).thenReturn(backendConnector);

        String filename = "SOAPMessage2.xml";
        SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(filename, messageId);
        soapMessageSecurityUtil.setEbms3MessagingWithSecurityProfileMetadata(soapMessage);

        mshWebservice.invoke(soapMessage);
    }

    @Test
    void checkCanDownload_OK() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/message/exists")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .param("messageId", messageId)
                        .param("mshRole", MSHRole.RECEIVING.name())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        Assertions.assertNotNull(content);
        Assertions.assertEquals("", content);
    }

    @Test
    void checkCanDownload_non_existing_message() throws Exception {
        String nonexistentMessageId = "msg_ack_100_XXX";
        MvcResult result = mockMvc.perform(get("/rest/internal/user/message/exists")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .param("messageId", nonexistentMessageId)
                        .param("mshRole", MSHRole.RECEIVING.name())
                )
                .andExpect(status().is4xxClientError())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        Assertions.assertNotNull(content);
        Assertions.assertTrue(content.contains("No message found for message id"));
        Assertions.assertTrue(content.contains("[DOM_001]"));
        Assertions.assertTrue(content.contains(nonexistentMessageId));
    }

    @Test
    void downloadUserMessage_OK() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/message/download")
                        .contentType("text/html; charset=UTF-8")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .param("messageId", messageId)
                        .param("mshRole", MSHRole.RECEIVING.name())
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect(header().string("Content-Disposition", "attachment; filename=" + messageId + ".zip"))
                .andExpect(content().contentTypeCompatibleWith("application/zip"))
                .andReturn();


        String content = result.getResponse().getContentAsString();
        Assertions.assertNotNull(content);
    }

    @Test
    void downloadEnvelopes_OK() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/message/envelopes")
                        .contentType("text/html; charset=UTF-8")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .param("messageId", messageId)
                        .param("mshRole", MSHRole.RECEIVING.name())
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect(header().string("Content-Disposition", "attachment; filename=message_envelopes_" + messageId + ".zip"))
                .andExpect(content().contentTypeCompatibleWith("application/zip"))
                .andReturn();


        String content = result.getResponse().getContentAsString();
        Assertions.assertNotNull(content);
    }

    @Test
    void resend_failed_message_ok() throws Exception {
        Date currentDate = new Date();
        UserMessageLog failedMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, eu.domibus.api.model.MSHRole.SENDING, MessageStatus.SEND_FAILURE, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        String failedId = failedMessageLog.getUserMessage().getMessageId();
        Date initialScheduled = failedMessageLog.getScheduled();

        try {
            mockMvc.perform(put(TEST_ENDPOINT_RESTORE_MESSAGE)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .param("messageId", failedId)
                    )
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();

            Date scheduled = userMessageLogDao.findByMessageId(failedId).getScheduled();
            assertNotNull(scheduled);
            assertNotEquals(initialScheduled, scheduled);
        } finally {
            itTestsService.deleteAllMessages(failedId);
        }
    }

    @Test
    void resend_waiting_for_retry_message_ok() throws Exception {
        Date currentDate = new Date();
        UserMessageLog wfrMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, eu.domibus.api.model.MSHRole.SENDING, MessageStatus.WAITING_FOR_RETRY, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        String wfrId = wfrMessageLog.getUserMessage().getMessageId();
        Date initialScheduled = wfrMessageLog.getScheduled();


        String previousDelayValue = domibusPropertyProvider.getProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES);
        try {
            // Delay is considered from the last modification, which is actually now
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, "0");
            mockMvc.perform(put(TEST_ENDPOINT_RESTORE_MESSAGE)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .param("messageId", wfrId)
                    )
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();

            Date scheduled = userMessageLogDao.findByMessageId(wfrId).getScheduled();
            assertNotNull(scheduled);
            assertNotEquals(initialScheduled, scheduled);
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, previousDelayValue);
            itTestsService.deleteAllMessages(wfrId);
        }
    }

    /**
     * What a configured zero means when the stored moment is ahead of the present. An engine that
     * rounds a fractional timestamp to the second keeps a modification time later than the instant
     * that wrote it, so a zero delay has to mean no waiting at all and not a wait until a moment
     * that has not arrived. A positive delay keeps blocking before its own expiry, which is the
     * half that says the guard was disabled and not broken. The moment is written by a bulk update
     * because the audit callback overwrites it on any entity update.
     */
    @Test
    void aZeroDelayResendsEvenWhenTheStoredModificationTimeIsAhead() throws Exception {
        UserMessageLog messageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), new Date(), eu.domibus.api.model.MSHRole.SENDING, MessageStatus.WAITING_FOR_RETRY, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        String resendId = messageLog.getUserMessage().getMessageId();
        long resendEntityId = messageLog.getEntityId();
        Date ahead = new Date(System.currentTimeMillis() + 30000);
        executeInTransaction(() -> em.createQuery("update UserMessageLog uml set uml.modificationTime = :moment where uml.entityId = :id")
                .setParameter("moment", ahead)
                .setParameter("id", resendEntityId)
                .executeUpdate());

        String previousDelayValue = domibusPropertyProvider.getProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES);
        try {
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, "1");
            MvcResult blocked = mockMvc.perform(put(TEST_ENDPOINT_RESTORE_MESSAGE)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .param("messageId", resendId)
                    )
                    .andExpect(status().is5xxServerError())
                    .andReturn();
            assertTrue(blocked.getResponse().getContentAsString().matches(".*You have to wait.*minutes before resending the message.*"));

            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, "0");
            mockMvc.perform(put(TEST_ENDPOINT_RESTORE_MESSAGE)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .param("messageId", resendId)
                    )
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, previousDelayValue);
            itTestsService.deleteAllMessages(resendId);
        }
    }

    @Test
    void resend_waiting_for_retry_message_error() throws Exception {
        Date currentDate = new Date();
        UserMessageLog wfrMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, eu.domibus.api.model.MSHRole.SENDING, MessageStatus.WAITING_FOR_RETRY, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        String wfrId = wfrMessageLog.getUserMessage().getMessageId();

        try {
            MvcResult result = mockMvc.perform(put(TEST_ENDPOINT_RESTORE_MESSAGE)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .param("messageId", wfrId)
                    )
                    .andExpect(status().is5xxServerError())
                    .andReturn();

            String resultString = result.getResponse().getContentAsString();
            assertTrue(resultString.matches(".*You have to wait.*minutes before resending the message.*"));
        } finally {
            itTestsService.deleteAllMessages(wfrId);
        }
    }

    @Test
    void resend_enqueued_message_ok() throws Exception {
        UserMessageLog enqueuedMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(1).toInstant()), eu.domibus.api.model.MSHRole.SENDING, MessageStatus.SEND_ENQUEUED, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        String enqueuedId = enqueuedMessageLog.getUserMessage().getMessageId();
        Date initialScheduled = enqueuedMessageLog.getScheduled();

        String previousDelayValue = domibusPropertyProvider.getProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES);
        try {
            // Delay is considered from the last modification, which is actually now
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, "0");
            mockMvc.perform(put(TEST_ENDPOINT_RESTORE_MESSAGE)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .param("messageId", enqueuedId)
                    )
                    .andExpect(status().is2xxSuccessful())
                    .andReturn();

            Date scheduled = userMessageLogDao.findByMessageId(enqueuedId).getScheduled();
            assertNotNull(scheduled);
            assertNotEquals(initialScheduled, scheduled);
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES, previousDelayValue);
            itTestsService.deleteAllMessages(enqueuedId);
        }
    }


    @Test
    void resend_selected_failed_messages_ok() throws Exception {
        Date currentDate = new Date();
        UserMessageLog failedMessageLog1 = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, eu.domibus.api.model.MSHRole.SENDING, MessageStatus.SEND_FAILURE, true, MessageDaoTestUtil.DEFAULT_MPC, null);
        UserMessageLog failedMessageLog2 = messageDaoTestUtil.createUserMessageAndUserMessageLog(UUID.randomUUID().toString(), currentDate, eu.domibus.api.model.MSHRole.SENDING, MessageStatus.SEND_FAILURE, true, MessageDaoTestUtil.DEFAULT_MPC, null);

        String failedId1 = failedMessageLog1.getUserMessage().getMessageId();
        String failedId2 = failedMessageLog2.getUserMessage().getMessageId();

        Date initialScheduled1 = failedMessageLog1.getScheduled();
        Date initialScheduled2 = failedMessageLog2.getScheduled();

        try {
            MessageLogRO ro1 = new MessageLogRO();
            ro1.setMessageId(failedId1);
            MessageLogRO ro2 = new MessageLogRO();
            ro2.setMessageId(failedId2);
            List<MessageLogRO> body = Arrays.asList(ro1, ro2);

            mockMvc.perform(put(TEST_ENDPOINT_RESTORE_SELECTED_FAILED_MESSAGES)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .content(asJsonString(body))
                            .contentType(MediaType.APPLICATION_JSON)
                    )
                    .andExpect(status().is2xxSuccessful())
                    .andExpect(jsonPath("$.totalSelected").value(2))
                    .andExpect(jsonPath("$.restoredCount").value(2))
                    .andReturn();

            Date scheduled1 = userMessageLogDao.findByMessageId(failedId1).getScheduled();
            assertNotNull(scheduled1);
            assertNotEquals(initialScheduled1, scheduled1);

            Date scheduled2 = userMessageLogDao.findByMessageId(failedId2).getScheduled();
            assertNotNull(scheduled2);
            assertNotEquals(initialScheduled2, scheduled2);
        } finally {
            itTestsService.deleteAllMessages(failedId1, failedId2);
        }
    }

    @Test
    void resend_all_failed_messages_filtered_ok() throws Exception {
        Date currentDate = new Date();
        String originalSender = "os-" + UUID.randomUUID();
        String finalRecipient = "fr-" + UUID.randomUUID();
        List<UserMessageLog> created = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            created.add(
                    messageDaoTestUtil.createUserMessageAndUserMessageLog(
                            UUID.randomUUID().toString(),
                            currentDate,
                            eu.domibus.api.model.MSHRole.SENDING,
                            MessageStatus.SEND_FAILURE,
                            true,
                            MessageDaoTestUtil.DEFAULT_MPC,
                            null,
                            originalSender,
                            finalRecipient,
                            false)
            );
        }

        try {
            MessageLogFilterRequestRO request = new MessageLogFilterRequestRO();
            request.setFinalRecipient(finalRecipient);

            mockMvc.perform(put(TEST_ENDPOINT_RESTORE_FILTERED_FAILED_MESSAGES)
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrfCookie())
                            .content(asJsonString(request))
                            .contentType(MediaType.APPLICATION_JSON)
                    )
                    .andExpect(status().is2xxSuccessful())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON_VALUE))
                    .andExpect(jsonPath("$.message").value("10 messages marked for resent. Please wait before submitting another resend request."))
                    .andExpect(jsonPath("$.totalMessagesToResend").value(10))
                    .andExpect(jsonPath("$.markedCount").value(10))
                    .andExpect(jsonPath("$.failedCount").value(0))
                    .andExpect(jsonPath("$.moreThanMax").value(false))
                    .andExpect(jsonPath("$.jobTriggered").value(true))
                    .andReturn();

            List<Long> toRestore = userMessageRestoreDao.getMessagesToRestore();
            for (UserMessageLog uml : created) {
                Long id = uml.getUserMessage().getEntityId();
                assertTrue(toRestore.contains(id));
            }
        } finally {
            String[] ids = created.stream().map(uml -> uml.getUserMessage().getMessageId()).toArray(String[]::new);
            itTestsService.deleteAllMessages(ids);
        }
    }
}
