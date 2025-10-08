package eu.domibus.core.message.pull;

import eu.domibus.api.model.*;
import eu.domibus.core.ebms3.sender.retry.UpdateRetryLoggingService;
import eu.domibus.core.error.ErrorLogService;
import eu.domibus.core.message.MessageStatusDao;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageLogDefaultService;
import eu.domibus.core.message.nonrepudiation.UserMessageRawEnvelopeDao;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static eu.domibus.api.model.ProcessingType.PULL;
import static eu.domibus.api.model.ProcessingType.PUSH;

/**
 * @author Soumya Chandran
 * @since 4.2
 */
@SuppressWarnings("ConstantConditions")
@ExtendWith(JMockitExtension.class)
public class PullMessageStateServiceImplTest {

    @Tested
    PullMessageStateServiceImpl pullMessageStateService;

    @Injectable
    protected UserMessageRawEnvelopeDao rawEnvelopeLogDao;

    @Injectable
    protected UserMessageLogDefaultService userMessageLogDefaultService;

    @Injectable
    protected UpdateRetryLoggingService updateRetryLoggingService;

    @Injectable
    protected BackendNotificationService backendNotificationService;

    @Injectable
    protected UserMessageDao userMessageDao;

    @Injectable
    protected MessageStatusDao messageStatusDao;

    @Injectable
    protected ErrorLogService errorLogService;

    @Test
    public void expirePullMessageTest(@Injectable UserMessageLog userMessageLog) {

        final String messageId = "messageId";

        new Expectations(pullMessageStateService) {{
            userMessageLogDefaultService.findByMessageId(messageId, MSHRole.SENDING);
            result = userMessageLog;
            pullMessageStateService.sendFailed(userMessageLog, messageId);
            times = 1;
        }};
        pullMessageStateService.expirePullMessage(messageId);
        Assertions.assertNotNull(userMessageLog);

        new Verifications() {{
            rawEnvelopeLogDao.deleteUserMessageRawEnvelope(anyLong);
            times = 1;
        }};

    }

    @Test
    public void sendFailedTest(@Injectable UserMessageLog userMessageLog) {
        final String messageId = "messageId";

        UserMessage userMessage = new UserMessage();
        MSHRoleEntity mshRole = new MSHRoleEntity();
        mshRole.setRole(MSHRole.SENDING);
        userMessage.setMshRole(mshRole);
        userMessage.setPartyInfo(new PartyInfo());
        new Expectations() {{
            userMessageDao.findByMessageId(messageId, MSHRole.SENDING);
            result = userMessage;
        }};
        pullMessageStateService.sendFailed(userMessageLog, messageId);
        Assertions.assertNotNull(userMessage);

        new Verifications() {{
            updateRetryLoggingService.messageFailed(userMessage, userMessageLog, PULL);
            times = 1;
        }};
    }

    @Test
    public void sendFailedWithNullUserMessageTest(@Injectable UserMessageLog userMessageLog,
                                                  @Injectable UserMessage userMessage) {

        final String messageId = "messageId";

        new Expectations() {{
            userMessageDao.findByMessageId(messageId, MSHRole.SENDING);
            result = null;
        }};

        pullMessageStateService.sendFailed(userMessageLog, messageId);

        new Verifications() {{
            updateRetryLoggingService.messageFailed(userMessage, userMessageLog, PUSH);
            times = 0;
        }};
    }

    @Test
    public void sendFailedWithNullUserMessageLogTest() {

        final String messageId = "messageId";

        pullMessageStateService.sendFailed(null, messageId);

        new FullVerifications() {
        };
    }

    @Test
    public void resetTest(@Injectable UserMessageLog userMessageLog,
                          @Injectable UserMessage userMessage,
                          @Injectable MessageStatusEntity readyToPull) {

        pullMessageStateService.reset(userMessageLog, userMessage);

        new Verifications() {{
            userMessageLogDefaultService.updateUserMessageStatus(userMessage, userMessageLog, MessageStatus.READY_TO_PULL);
            times = 1;
            userMessageLogDefaultService.update(userMessageLog);
            times = 0;
        }};
    }

}
