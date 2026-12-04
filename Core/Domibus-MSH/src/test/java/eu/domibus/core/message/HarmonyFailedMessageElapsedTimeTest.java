package eu.domibus.core.message;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.MessageStatusEntity;
import eu.domibus.api.model.UserMessageLog;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * The floor of the failed-elapsed answer. The failure moment is read back from a whole-second
 * column and an engine that rounds stores it up to half a second ahead of the clock, while the
 * answer is a duration and never goes below zero. The embedded store of the integration suite
 * keeps the fraction, so this case is the only thing that goes red for the bare subtraction.
 */
@ExtendWith(MockitoExtension.class)
class HarmonyFailedMessageElapsedTimeTest {

    private static final String MESSAGE_ID = "1";

    @Mock
    UserMessageLogDefaultService userMessageLogService;

    @InjectMocks
    UserMessageDefaultService userMessageDefaultService;

    @Test
    void aFailureStoredAheadOfTheClockAnswersZero() {
        when(userMessageLogService.findByMessageId(MESSAGE_ID, MSHRole.SENDING))
                .thenReturn(logOfAFailureAt(DateUtils.addSeconds(new Date(), 30)));

        assertEquals(0L, userMessageDefaultService.getFailedMessageElapsedTime(MESSAGE_ID),
                "the elapsed time of a failure stored ahead of the clock");
    }

    private UserMessageLog logOfAFailureAt(Date failedDate) {
        MessageStatusEntity sendFailure = new MessageStatusEntity();
        sendFailure.setMessageStatus(MessageStatus.SEND_FAILURE);

        UserMessageLog userMessageLog = new UserMessageLog();
        userMessageLog.setMessageStatus(sendFailure);
        userMessageLog.setFailed(failedDate);
        return userMessageLog;
    }
}
