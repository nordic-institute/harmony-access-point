
package eu.domibus.core.ebms3.sender.retry;

import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.UserMessageDefaultService;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.pull.MessagingLockDao;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.messaging.MessageConstants;
import mockit.Expectations;
import mockit.FullVerifications;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Ioana Dragusanu,
 * @author Catalin Enache
 * @author Cosmin Baciu
 * @since 4.1
 */
@ExtendWith(JMockitExtension.class)
public class RetryDefaultServiceTest {

    public static final String MESSAGE_ID_1 = "queued123@domibus.eu";
    public static final String MESSAGE_ID_2 = "queued456@domibus.eu";
    public static final String MESSAGE_ID_3 = "queued789@domibus.eu";

    private static List<String> QUEUED_MESSAGEIDS = Arrays.asList(MESSAGE_ID_1, MESSAGE_ID_2, MESSAGE_ID_3);

    @Tested
    private RetryDefaultService retryService;

    @Injectable
    TsidUtil tsidUtil;

    @Injectable
    DateUtil dateUtil;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    UserMessageDefaultService userMessageService;

    @Injectable
    private UserMessageLogDao userMessageLogDao;

    @Injectable
    private PullMessageService pullMessageService;

    @Injectable
    private MessagingLockDao messagingLockDao;

    @Injectable
    PModeProvider pModeProvider;

    @Injectable
    UpdateRetryLoggingService updateRetryLoggingService;

    private List<JmsMessage> getQueuedMessages() {
        List<JmsMessage> jmsMessages = new ArrayList<>();
        for (String messageId : QUEUED_MESSAGEIDS) {
            JmsMessage jmsMessage = new JmsMessage();
            jmsMessage.setProperty(MessageConstants.MESSAGE_ID, messageId);
            jmsMessages.add(jmsMessage);
        }
        return jmsMessages;
    }

    @Test
    public void getMessagesNotAlreadyQueuedWithNoAlreadyQueuedMessagesTest() {
        List<Long> retryMessageIds = Arrays.asList(123L, 456L, 789L);

        new Expectations(retryService) {{
            pModeProvider.getMaxRetryTimeout(ProcessingType.PUSH);
            result = 12;
            userMessageLogDao.findRetryMessages(anyLong, anyLong, anyInt);
            result = new ArrayList<>(retryMessageIds);
        }};

        List<Long> result = retryService.getMessagesNotAlreadyScheduled();
        assertEquals(3, result.size());

        assertEquals(result, retryMessageIds);
    }

    @Test
    public void doEnqueueMessageWithExpiredMessage(@Injectable UserMessageLog userMessageLog,
                                                   @Injectable ProcessingType processingType,
                                                   @Injectable LegConfiguration legConfiguration) throws EbMS3Exception {
        String messageId = "123";
        long messageEntityId = 123L;


        UserMessage userMessage = new UserMessage();
        userMessage.setMessageId(messageId);
        userMessage.setSourceMessage(false);

        new Expectations() {{
            userMessageService.getMessageEntity(messageEntityId);
            result = userMessage;

            userMessageLogDao.findByEntityId(messageEntityId);
            result = userMessageLog;

            userMessageLog.getMessageStatus();
            result = eu.domibus.api.model.MessageStatus.WAITING_FOR_RETRY;

            updateRetryLoggingService.failIfInvalidConfig(userMessage, userMessageLog, legConfiguration);
            result = false;

            updateRetryLoggingService.failIfExpired(userMessage, userMessageLog, legConfiguration);
            result = true;

            userMessageLogDao.findByEntityId(messageEntityId);
            result = userMessageLog;

            userMessageLog.getProcessingType();
            result = processingType;

            pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, processingType);
            result = new MessageExchangeConfiguration("OAE", "blue_gw", "red_gw", "service", "action", "leg");

            pModeProvider.getLegConfigurationByName("leg");
            result = legConfiguration;

            userMessageLog.getScheduled();
            result = Boolean.FALSE;
        }};

        retryService.doEnqueueMessage(messageEntityId);

        new FullVerifications() {{
            userMessageService.scheduleSending(userMessage, userMessageLog);
            times = 0;
        }};
    }

    @Test
    public void doEnqueueMessage(@Injectable UserMessageLog userMessageLog,
                                 @Injectable ProcessingType processingType,
                                 @Injectable LegConfiguration legConfiguration) throws EbMS3Exception {
        String messageId = "123";
        long messageEntityId = 123L;

        UserMessage userMessage = new UserMessage();
        userMessage.setMessageId(messageId);
        userMessage.setSourceMessage(false);
        new Expectations() {{
            userMessageService.getMessageEntity(messageEntityId);
            result = userMessage;

            userMessageLog.getMessageStatus();
            result = eu.domibus.api.model.MessageStatus.WAITING_FOR_RETRY;

            updateRetryLoggingService.failIfInvalidConfig(userMessage, userMessageLog, legConfiguration);
            result = false;

            updateRetryLoggingService.failIfExpired(userMessage, userMessageLog, legConfiguration);
            result = false;

            userMessageLogDao.findByEntityId(messageEntityId);
            result = userMessageLog;

            userMessageLog.getProcessingType();
            result = processingType;

            pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, processingType);
            result = new MessageExchangeConfiguration("OAE", "blue_gw", "red_gw", "service", "action", "leg");

            pModeProvider.getLegConfigurationByName("leg");
            result = legConfiguration;

            userMessage.isSourceMessage();
            result = false;

            userMessageLog.getScheduled();
            result = Boolean.FALSE;

        }};

        retryService.doEnqueueMessage(messageEntityId);

        new FullVerifications() {{
            userMessageService.scheduleSending(userMessage, userMessageLog);
        }};
    }

}
