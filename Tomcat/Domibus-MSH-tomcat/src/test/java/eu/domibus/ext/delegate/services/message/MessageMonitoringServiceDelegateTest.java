package eu.domibus.ext.delegate.services.message;

import eu.domibus.api.message.UserMessageSecurityService;
import eu.domibus.api.message.attempt.MessageAttempt;
import eu.domibus.api.message.attempt.MessageAttemptService;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.pull.PullRequestSenderService;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.usermessage.UserMessageRestoreService;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.ext.delegate.mapper.MessageExtMapper;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
@ExtendWith(JMockitExtension.class)
public class MessageMonitoringServiceDelegateTest {

    public static final String ORIGINAL_USER = "originalUser";
    @Tested
    MessageMonitoringServiceDelegate messageMonitoringServiceDelegate;

    @Injectable
    UserMessageService userMessageService;

    @Injectable
    MessageExtMapper messageExtMapper;

    @Injectable
    PullRequestSenderService pullRequestSenderService;

    @Injectable
    MessageAttemptService messageAttemptService;

    @Injectable
    UserMessageSecurityService userMessageSecurityService;

    @Injectable
    AuthUtils authUtils;

    @Injectable
    UserMessageRestoreService restoreService;

    @Test
    public void testGetFailedMessages() {
        final String originalUserFromSecurityContext = "C4";

        new Expectations() {{
            authUtils.getOriginalUserOrNullIfAdmin();
            result = originalUserFromSecurityContext;
        }};

        messageMonitoringServiceDelegate.getFailedMessages();

        new Verifications() {{
            userMessageService.getFailedMessages(null, originalUserFromSecurityContext);
        }};
    }

    @Test
    public void testGetFailedMessagesForFinalRecipient() {
        final String finalRecipient = "C4";

        new Expectations() {{
            authUtils.getOriginalUserOrNullIfAdmin();
            result = ORIGINAL_USER;
        }};

        messageMonitoringServiceDelegate.getFailedMessages(finalRecipient);

        new Verifications() {{
            userMessageService.getFailedMessages(finalRecipient, ORIGINAL_USER);
        }};
    }

    @Test
    public void testGetFailedMessageInterval() {
        final String messageId = "1";

        messageMonitoringServiceDelegate.getFailedMessageInterval(messageId);

        new Verifications() {{
            userMessageSecurityService.checkMessageAuthorization(messageId, MSHRole.SENDING);
            userMessageService.getFailedMessageElapsedTime(messageId);
        }};
    }

    // TODO IB 1 fix this
    @Test
    public void testRestoreFailedMessagesDuringPeriod() throws Exception {

        final String originalUserFromSecurityContext = "C4";
        final String start = "2023-12-25T10:30:00Z";
        final String end = "2026-12-25T10:30:00Z";

        new Expectations() {{
            authUtils.getOriginalUserOrNullIfAdmin();
            result = originalUserFromSecurityContext;
        }};

        messageMonitoringServiceDelegate.restoreFailedMessagesDuringPeriod(start, end);

        new Verifications() {{
            restoreService.restoreFailedMessagesDuringPeriod(start, end, null, originalUserFromSecurityContext);
        }};
    }

    @Test
    public void testRestoreFailedMessage() {
        final String messageId = "1";

        messageMonitoringServiceDelegate.restoreFailedMessage(messageId);

        new Verifications() {{
            userMessageSecurityService.checkMessageAuthorization(messageId, MSHRole.SENDING);
            restoreService.restoreFailedMessage(messageId);
        }};
    }

    @Test
    public void testDeleteFailedMessage() {
        final String messageId = "1";

        messageMonitoringServiceDelegate.deleteFailedMessage(messageId);

        new Verifications() {{
            userMessageSecurityService.checkMessageAuthorization(messageId, MSHRole.SENDING);
            userMessageService.deleteFailedMessage(messageId);
        }};
    }

    @Test
    public void testGetAttemptsHistory() {
        final String messageId = "1";
        ArrayList<MessageAttempt> attemptsHistory = new ArrayList<>();

        new Expectations() {{
            messageAttemptService.getAttemptsHistory(messageId);
            result = attemptsHistory;
        }};

        messageMonitoringServiceDelegate.getAttemptsHistory(messageId);

        new Verifications() {{
            userMessageSecurityService.checkMessageAuthorization(messageId, MSHRole.SENDING);
            messageExtMapper.messageAttemptToMessageAttemptDTO(attemptsHistory);
        }};
    }

    @Test
    public void deleteMessagesDuringPeriod() {

        final String originalUserFromSecurityContext = "C4";

        new Expectations() {{
            authUtils.getOriginalUserOrNullIfAdmin();
            result = originalUserFromSecurityContext;
        }};

        messageMonitoringServiceDelegate.deleteMessagesDuringPeriod(1L, 2L);

        new Verifications() {{
            userMessageService.deleteMessagesNotInFinalStatusDuringPeriod(1L, 2L, originalUserFromSecurityContext);
        }};
    }

    @Test
    public void deleteMessageNotInFinalStatus() {
        final String messageId = "1";

        messageMonitoringServiceDelegate.deleteMessageNotInFinalStatus(messageId);

        new Verifications() {{
            userMessageSecurityService.checkMessageAuthorization(messageId);
            userMessageService.deleteMessageNotInFinalStatus(messageId, MSHRole.SENDING);
        }};
    }
}
