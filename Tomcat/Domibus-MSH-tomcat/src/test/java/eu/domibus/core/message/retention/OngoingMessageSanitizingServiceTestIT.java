package eu.domibus.core.message.retention;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.EArchiveBatchUserMessage;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.XmlProcessingException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ONGOING_MESSAGES_SANITIZING_WORKER_DELAY_HOURS;

/**
 * @author Cosmin Baciu
 * @since 5.1.4
 */
public class OngoingMessageSanitizingServiceTestIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(OngoingMessageSanitizingServiceTestIT.class);

    @Autowired
    OngoingMessageSanitizingService ongoingMessageSanitizingService;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    TsidUtil tsidUtil;

    private long counter = 1;

    private final List<String> listMessageIdsToDelete = new ArrayList<>();

    @AfterEach
    public void clean() {
        itTestsService.deleteAllMessages(listMessageIdsToDelete.toArray(new String[0]));
    }

    @Test
    public void findOngoingMessagesWhichAreNotProcessedAnymoreWhenNoOngoingMessagesFound() throws XmlProcessingException, IOException {
        //persist the change the database
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("retention_downloaded=\"0\"", "retention_downloaded=\"10\"");
        toReplace.put("retention_undownloaded=\"0\"", "retention_undownloaded=\"10\"");
        uploadPMode(SERVICE_PORT, toReplace);
        messageDaoTestUtil.createUserMessageAndUserMessageLog(
                "msg1@domibus.eu",
                new Date(),
                MessageStatus.SEND_ENQUEUED);
        listMessageIdsToDelete.add("msg1@domibus.eu");

        messageDaoTestUtil.createUserMessageAndUserMessageLog(
                "msg2@domibus.eu",
                new Date(),
                MessageStatus.WAITING_FOR_RETRY);
        listMessageIdsToDelete.add("msg2@domibus.eu");

        final List<EArchiveBatchUserMessage> ongoingMessagesWhichAreNotProcessedAnymore = ongoingMessageSanitizingService.findOngoingMessagesWhichAreNotProcessedAnymore();
        Assertions.assertEquals(0, ongoingMessagesWhichAreNotProcessedAnymore.size());
    }

    @Test
    public void findOngoingMessagesWhichAreNotProcessedAnymoreWhenOngoingMessagesFound_extendedDelay() throws XmlProcessingException, IOException {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("retention_downloaded=\"0\"", "retention_downloaded=\"10\"");
        toReplace.put("retention_undownloaded=\"0\"", "retention_undownloaded=\"10\"");
        uploadPMode(SERVICE_PORT, toReplace);

        domibusPropertyProvider.setProperty(DOMIBUS_ONGOING_MESSAGES_SANITIZING_WORKER_DELAY_HOURS, "3");

        createMessage("msg1_found@domibus.eu",  Date.from(LocalDate.of(2024, 2, 20).atStartOfDay().toInstant(ZoneOffset.UTC)), MessageStatus.SEND_ENQUEUED);
        createMessage("msg2_found@domibus.eu",  Date.from(LocalDate.of(2024, 2, 20).atStartOfDay().toInstant(ZoneOffset.UTC)), MessageStatus.WAITING_FOR_RETRY);

        createMessage("msg1_Notfound@domibus.eu",  Date.from(LocalDateTime.now().minusMinutes(5).toInstant(ZoneOffset.UTC)), MessageStatus.SEND_ENQUEUED);
        createMessage("msg2_Notfound@domibus.eu",  Date.from(LocalDateTime.now().minusMinutes(120).toInstant(ZoneOffset.UTC)), MessageStatus.SEND_ENQUEUED);

        final List<EArchiveBatchUserMessage> ongoingMessagesWhichAreNotProcessedAnymore = ongoingMessageSanitizingService.findOngoingMessagesWhichAreNotProcessedAnymore();
        Assertions.assertEquals(2, ongoingMessagesWhichAreNotProcessedAnymore.size());
    }

    @Test
    public void findOngoingMessagesWhichAreNotProcessedAnymoreWhenOngoingMessagesFound_reducedDelay() throws XmlProcessingException, IOException {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("retention_downloaded=\"0\"", "retention_downloaded=\"10\"");
        toReplace.put("retention_undownloaded=\"0\"", "retention_undownloaded=\"10\"");
        uploadPMode(SERVICE_PORT, toReplace);


        createMessage("msg1_found@domibus.eu",  Date.from(LocalDate.of(2024, 2, 20).atStartOfDay().toInstant(ZoneOffset.UTC)), MessageStatus.SEND_ENQUEUED);
        createMessage("msg2_found@domibus.eu",  Date.from(LocalDate.of(2024, 2, 20).atStartOfDay().toInstant(ZoneOffset.UTC)), MessageStatus.WAITING_FOR_RETRY);
        createMessage("msg3_found@domibus.eu",  Date.from(LocalDateTime.now().minusMinutes(120).toInstant(ZoneOffset.UTC)), MessageStatus.SEND_ENQUEUED);

        createMessage("msg1_Notfound@domibus.eu",  Date.from(LocalDateTime.now().minusMinutes(5).toInstant(ZoneOffset.UTC)), MessageStatus.SEND_ENQUEUED);

        final List<EArchiveBatchUserMessage> ongoingMessagesWhichAreNotProcessedAnymore = ongoingMessageSanitizingService.findOngoingMessagesWhichAreNotProcessedAnymore();
        Assertions.assertEquals(3, ongoingMessagesWhichAreNotProcessedAnymore.size());
    }

    private void createMessage(String messageId, Date receivedDate, MessageStatus waitingForRetry) {
        UserMessageLog userMessageLog2 = messageDaoTestUtil.createUserMessageAndUserMessageLog(
                messageId,
                receivedDate,
                waitingForRetry);
        long idPk =  tsidUtil.dateToTsid(receivedDate) + counter++;
        LOG.info("ID_PK generated: [{}]", idPk);
        messageDaoTestUtil.updateUserMessageAndUserMessageLogPrimaryKey(userMessageLog2.getEntityId(), idPk);
        listMessageIdsToDelete.add(messageId);
    }
}