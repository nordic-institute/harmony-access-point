package eu.domibus.core.message;

import eu.domibus.api.message.UserMessageException;
import eu.domibus.api.messaging.MessageNotFoundException;
import eu.domibus.api.model.*;
import eu.domibus.api.pmode.PModeService;
import eu.domibus.api.pmode.PModeServiceHelper;
import eu.domibus.api.pmode.domain.LegConfiguration;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.scheduler.DomibusQuartzStarter;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.Date;
import java.util.UUID;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MESSAGE_RESEND_MAX_MESSAGE_COUNT;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Soumya
 * @since 4.2.2
 */ // TODO IB if you have some time it would be good to delete this class and create an it test
@ExtendWith(JMockitExtension.class)
public class UserMessageDefaultRestoreServiceTest {

    @Tested
    UserMessageDefaultRestoreService restoreService;

    @Injectable
    PModeService pModeService;

    @Injectable
    PModeServiceHelper pModeServiceHelper;

    @Injectable
    MessageExchangeService messageExchangeService;

    @Injectable
    private UserMessageLogDefaultService userMessageLogDefaultService;

    @Injectable
    private UserMessageDao userMessageDao;

    @Injectable
    private PModeProvider pModeProvider;

    @Injectable
    private PullMessageService pullMessageService;

    @Injectable
    protected UserMessageDefaultService userMessageDefaultService;

    @Injectable
    private AuditService auditService;

    @Injectable
    private DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    private UserMessageRestoreDao userMessageRestoreDao;

    @Injectable
    private DomibusQuartzStarter domibusQuartzStarter;

    @Injectable
    private PlatformTransactionManager transactionManager;

    @Injectable
    private MessagesLogService messagesLogService;

    @Injectable
    private UserMessageLogDao userMessageLogDao;

    @Injectable
    private DateUtil dateUtil;


    @Test
    public void testMaxAttemptsConfigurationWhenNoLegIsFound() {
        final String legName = "leg1";

        new Expectations(restoreService) {{
            pModeService.getLegConfiguration(legName);
            result = null;

        }};

        final Integer maxAttemptsConfiguration = restoreService.getMaxAttemptsConfiguration(legName);
        assertEquals(1, (int) maxAttemptsConfiguration);
    }

    @Test
    public void testMaxAttemptsConfiguration(@Injectable final LegConfiguration legConfiguration) {
        final String legName = "leg1";
        final Integer pModeMaxAttempts = 5;

        new Expectations(restoreService) {{
            pModeService.getLegConfiguration(legName);
            result = legConfiguration;

            pModeServiceHelper.getMaxAttempts(legConfiguration);
            result = pModeMaxAttempts;

        }};

        final Integer maxAttemptsConfiguration = restoreService.getMaxAttemptsConfiguration(legName);
        assertEquals(pModeMaxAttempts, maxAttemptsConfiguration);
    }

    @Test
    public void testComputeMaxAttempts(@Injectable final UserMessageLog userMessageLog) {
        final String legName = "leg1";
        final Integer pModeMaxAttempts = 5;

        new Expectations(restoreService) {{
            restoreService.getMaxAttemptsConfiguration(legName);
            result = pModeMaxAttempts;

            userMessageLog.getSendAttemptsMax();
            result = pModeMaxAttempts;

        }};

        final Integer maxAttemptsConfiguration = restoreService.computeNewMaxAttempts(userMessageLog, legName);
        assertEquals(11, (int) maxAttemptsConfiguration);
    }

    @Test
    public void testRestoreMessageWhenMessageIsDeleted(@Injectable final UserMessageLog userMessageLog) {
        final String messageId = "1";

        new Expectations(restoreService) {{
            userMessageDefaultService.getFailedMessage(messageId);
            result = userMessageLog;

            userMessageLog.getMessageStatus();
            result = MessageStatus.DELETED;

        }};
        Assertions.assertThrows(UserMessageException.class,
                () -> restoreService.restoreFailedMessage(messageId));
    }

    @Test
    public void testRestorePushedMessage(@Injectable final UserMessageLog userMessageLog,
                                         @Injectable final MessageExchangeConfiguration messageExchangeConfiguration) throws EbMS3Exception {
        final String messageId = "1";
        final Integer prevMaxAttempts = 5;
        MessageStatusEntity messageStatusEntity = new MessageStatusEntity();
        messageStatusEntity.setMessageStatus(MessageStatus.SEND_ENQUEUED);
        UserMessage userMessage = new UserMessage();

        new Expectations(restoreService) {{
            userMessageDefaultService.getFailedMessage(messageId);
            result = userMessageLog;

            userMessageLog.getUserMessage();
            result = userMessage;

            userMessageLog.getProcessingType();
            result = ProcessingType.PUSH;

            messageExchangeService.getMessageStatusForProcessingType(ProcessingType.PUSH);
            result = messageStatusEntity;

            userMessageLog.getSendAttemptsMax();
            result = prevMaxAttempts;

            pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PUSH);
            result = messageExchangeConfiguration;

            userMessageLog.getMessageStatus();
            result = MessageStatus.SEND_ENQUEUED;
        }};

        restoreService.restoreFailedMessage(messageId);

        new FullVerifications() {{
            userMessageLogDefaultService.updateUserMessageStatus(userMessage, userMessageLog, MessageStatus.SEND_ENQUEUED);

            userMessageLog.setRestored(withAny(new Date()));
            userMessageLog.setFailed(null);
            userMessageLog.setNextAttempt(withAny(new Date()));
            userMessageLog.setSendAttemptsMax(prevMaxAttempts + 1);

            userMessageLogDefaultService.update(userMessageLog);
            userMessageDefaultService.scheduleSending(userMessage, userMessageLog);

        }};
    }

    @Test
    public void testRestorePulledMessage(@Injectable final UserMessageLog userMessageLog,
                                         @Injectable final UserMessage userMessage) {
        final String messageId = "1";
        final Integer prevMaxAttempts = 5;

        MessageStatusEntity messageStatusEntity = new MessageStatusEntity();
        messageStatusEntity.setMessageStatus(MessageStatus.READY_TO_PULL);

        new Expectations(restoreService) {{

            userMessageDefaultService.getFailedMessage(messageId);
            result = userMessageLog;

            userMessageLog.getProcessingType();
            result = ProcessingType.PULL;

            messageExchangeService.getMessageStatusForProcessingType(ProcessingType.PULL);
            result = messageStatusEntity;

            userMessageLog.getSendAttemptsMax();
            result = prevMaxAttempts;

        }};

        restoreService.restoreFailedMessage(messageId);

        new Verifications() {{
            userMessageLog.setRestored(withAny(new Date()));
            times = 1;
            userMessageLog.setFailed(null);
            times = 1;
            userMessageLog.setNextAttempt(withAny(new Date()));
            times = 1;
            userMessageLog.setSendAttemptsMax(prevMaxAttempts + 1);
            times = 1;

            userMessageLogDefaultService.update(userMessageLog);
            times = 1;

            userMessageDefaultService.scheduleSending(userMessage, userMessageLog);
            times = 0;

            pullMessageService.addPullMessageLock(userMessage, anyString /* some party id */, (eu.domibus.common.model.configuration.LegConfiguration) any, userMessageLog);
            times = 1;
        }};
    }

    @Test
    public void test_ResendFailedOrSendEnqueuedMessage_MessageNotFound() {
        final String messageId = UUID.randomUUID().toString();

        new Expectations() {{
            userMessageLogDefaultService.findByMessageId(messageId, MSHRole.SENDING);
            result = null;
        }};

        try {
            //tested method
            restoreService.resendEnqueuedFailedOrWaitingMessage(messageId);
            Assertions.fail("Exception expected");
        } catch (Exception e) {
            Assertions.assertEquals(MessageNotFoundException.class, e.getClass());
        }

        new FullVerifications() {
        };
    }

    @Test
    public void test_ResendFailedOrSendEnqueuedMessage_SendEnqueuedAndAudit(final @Injectable UserMessageLog userMessageLog) {
        final String messageId = UUID.randomUUID().toString();

        new Expectations(userMessageDefaultService) {{
            userMessageLogDefaultService.findByMessageId(messageId, MSHRole.SENDING);
            result = userMessageLog;

            userMessageLog.getMessageStatus();
            result = MessageStatus.SEND_ENQUEUED;
        }};

        //tested method
        restoreService.resendEnqueuedFailedOrWaitingMessage(messageId);

        new FullVerifications(userMessageDefaultService) {{
            UserMessageLog actualMessageLog;
            userMessageDefaultService.sendEnqueuedMessage(actualMessageLog = withCapture()); //method tested in UserMessageDefaultServiceTest.test_sendEnqueued
            Assertions.assertSame(userMessageLog, actualMessageLog);

            String actualMessageId;
            auditService.addMessageResentAudit(actualMessageId = withCapture());
            Assertions.assertEquals(messageId, actualMessageId);
        }};
    }

    @Test
    public void test_restoreFailedMessagesWithJob_NoMessages() throws Exception {
        HashMap<String, Object> filters = new HashMap<>();

        new Expectations() {{
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGE_RESEND_MAX_MESSAGE_COUNT);
            result = 30000;

            messagesLogService.findMessageEntityIds(MessageType.USER_MESSAGE, filters, anyInt);
            result = Collections.emptyList();
        }};

        String res = restoreService.restoreFailedMessagesWithJob(filters, MessageType.USER_MESSAGE);
        Assertions.assertEquals("No failed messages found to resend.", res);

        new Verifications() {{
            domibusQuartzStarter.triggerMessageResendJob();
            times = 0;
            
            userMessageRestoreDao.create((eu.domibus.core.message.resend.MessageResendEntity) any);
            times = 0;
        }};
    }

    @Test
    public void test_restoreFailedMessagesWithJob() throws Exception {
        HashMap<String, Object> filters = new HashMap<>();
        List<Long> ids = Arrays.asList(11L, 22L);

        new Expectations() {{
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGE_RESEND_MAX_MESSAGE_COUNT);
            result = 30000;

            messagesLogService.findMessageEntityIds(MessageType.USER_MESSAGE, filters, anyInt);
            result = ids;
        }};

        String res = restoreService.restoreFailedMessagesWithJob(filters, MessageType.USER_MESSAGE);
        Assertions.assertEquals("2 messages marked for resent. Please wait before submitting another resend request.", res);

        new Verifications() {{
            userMessageRestoreDao.create((eu.domibus.core.message.resend.MessageResendEntity) any);
            times = 2;

            domibusQuartzStarter.triggerMessageResendJob();
            times = 1;
        }};
    }
}
