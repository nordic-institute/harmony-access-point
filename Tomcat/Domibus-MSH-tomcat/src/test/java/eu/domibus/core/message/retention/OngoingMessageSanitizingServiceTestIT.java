package eu.domibus.core.message.retention;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.EArchiveBatchUserMessage;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

/**
 * @author Cosmin Baciu
 * @since 5.1.4
 */
public class OngoingMessageSanitizingServiceTestIT extends AbstractTomcatTestIT {

    @Autowired
    OngoingMessageSanitizingService ongoingMessageSanitizingService;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    UserMessageLogDao userMessageLogDao;

    @Autowired
    private DateUtil dateUtil;

    @Autowired
    TsidUtil tsidUtil;

    @BeforeEach
    public void setup() {
        deleteAllMessages();
    }

    @AfterEach
    public void clean() {
        deleteAllMessages();
    }

    @Test
    public void findOngoingMessagesWhichAreNotProcessedAnymoreWhenNoOngoingMessagesFound() throws XmlProcessingException, IOException, SQLException {
//        Server.createWebServer("-web", "-webAllowOthers", "-webPort", "8082").start();

        //persist the change the database
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("retention_downloaded=\"0\"", "retention_downloaded=\"10\"");
        toReplace.put("retention_undownloaded=\"0\"", "retention_undownloaded=\"10\"");
        uploadPMode(SERVICE_PORT, toReplace);

        UserMessageLog userMessageLog1 = messageDaoTestUtil.createUserMessageAndUserMessageLog(
                "msg1@domibus.eu",
                new Date(),
                MSHRole.SENDING,
                MessageStatus.SEND_ENQUEUED,
                false,
                true,
                "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC",
                null,
                false);
        UserMessageLog userMessageLog2 = messageDaoTestUtil.createUserMessageAndUserMessageLog(
                "msg2@domibus.eu",
                new Date(), MSHRole.SENDING,
                MessageStatus.WAITING_FOR_RETRY,
                false,
                true,
                "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC",
                null,
                false);

        final List<EArchiveBatchUserMessage> ongoingMessagesWhichAreNotProcessedAnymore = ongoingMessageSanitizingService.findOngoingMessagesWhichAreNotProcessedAnymore();
        assertEquals(0, ongoingMessagesWhichAreNotProcessedAnymore.size());
    }

    @Test
    public void findOngoingMessagesWhichAreNotProcessedAnymoreWhenOngoingMessagesFound() throws XmlProcessingException, IOException, SQLException {
//        Server.createWebServer("-web", "-webAllowOthers", "-webPort", "8082").start();

        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("retention_downloaded=\"0\"", "retention_downloaded=\"10\"");
        toReplace.put("retention_undownloaded=\"0\"", "retention_undownloaded=\"10\"");
        uploadPMode(SERVICE_PORT, toReplace);

        //we change the id pk so that the UserMessage and UserMessageLog appear to be received on 24 March 2024 which is a date in the past older than the PMode retention time
        final Date messageReceivedDate = createDate(2024, 2, 2, 0, 0);

        UserMessageLog userMessageLog1 = messageDaoTestUtil.createUserMessageAndUserMessageLog(
                "msg1@domibus.eu",
                messageReceivedDate,
                MSHRole.SENDING,
                MessageStatus.SEND_ENQUEUED,
                false,
                true,
                "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC",
                null,
                false);

        //we change the id pk so that the UserMessage and UserMessageLog appear to be received on 24 March 2024 which is a date in the past older than the PMode retention time
        final Date date1 = createDate(2024, 2, 2, 0, 1);
        final long newIdPk1 = tsidUtil.dateToTsid(date1);
        messageDaoTestUtil.updateUserMessageAndUserMessageLogPrimaryKey(userMessageLog1.getEntityId(), newIdPk1);

        UserMessageLog userMessageLog2 = messageDaoTestUtil.createUserMessageAndUserMessageLog(
                "msg2@domibus.eu",
                messageReceivedDate,
                MSHRole.SENDING,
                MessageStatus.WAITING_FOR_RETRY,
                false,
                true,
                "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC",
                null,
                false);

        //we change the id pk so that the UserMessage and UserMessageLog appear to be received on 24 March 2024 which is a date in the past older than the PMode retention time
        final Date date2 = createDate(2024, 2, 2, 0, 2);
        final long newIdPk2 = tsidUtil.dateToTsid(date2);
        messageDaoTestUtil.updateUserMessageAndUserMessageLogPrimaryKey(userMessageLog2.getEntityId(), newIdPk2);

        final List<EArchiveBatchUserMessage> ongoingMessagesWhichAreNotProcessedAnymore = ongoingMessageSanitizingService.findOngoingMessagesWhichAreNotProcessedAnymore();
        assertEquals(2, ongoingMessagesWhichAreNotProcessedAnymore.size());
    }

    protected Date createDate(int year, int month, int day, int hour, int minute) {
        Date date = DateUtils.setYears(dateUtil.getUtcDate(), year);
        date = DateUtils.setMonths(date, month);
        date = DateUtils.setDays(date, day);
        date = DateUtils.setHours(date, hour);
        date = DateUtils.setMinutes(date, minute);

        return date;
    }
}
