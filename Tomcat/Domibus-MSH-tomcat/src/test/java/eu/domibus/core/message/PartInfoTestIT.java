package eu.domibus.core.message;

import com.google.common.primitives.Longs;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.*;
import eu.domibus.api.util.DateUtil;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.handler.MessageSubmitter;
import eu.domibus.test.ITTestsService;
import eu.domibus.test.common.SubmissionUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;

import static eu.domibus.api.ebms3.model.Ebms3Property.MIME_TYPE;
import static eu.domibus.api.model.MessageStatus.RECEIVED;
import static eu.domibus.messaging.MessageConstants.COMPRESSION_PROPERTY_KEY;
import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class PartInfoTestIT extends AbstractTomcatTestIT {
    public static final String MPC = "UserMessageLogDaoITMpc";

    @Autowired
    ITTestsService itTestsService;

    @Autowired
    PartInfoDao partInfoDao;

    @Autowired
    protected SubmissionUtil submissionUtil;

    @Autowired
    MessageSubmitter messageSubmitter;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    DateUtil dateUtil;

    @Autowired
    BackendConnectorProvider backendConnectorProvider;

    private Date before;
    private Date timeT;
    private Date after;
    private Date old;

    private final String deletedNoProperties = randomUUID().toString();
    private final String deletedWithProperties = randomUUID().toString();
    private final String receivedNoProperties = randomUUID().toString();
    private final String receivedWithProperties = randomUUID().toString();
    private final String downloadedNoProperties = randomUUID().toString();
    private final String downloadedWithProperties = randomUUID().toString();
    private final String waitingForRetryNoProperties = randomUUID().toString();
    private final String waitingForRetryWithProperties = randomUUID().toString();
    private final String sendFailureNoProperties = randomUUID().toString();
    private final String sendFailureWithProperties = randomUUID().toString();
    private final String testDate = randomUUID().toString();
    private long maxEntityId;
    private UserMessageLog msg1;
    private UserMessageLog msg2;
    private UserMessageLog msg3;
    private UserMessageLog msg4;
    private UserMessageLog msg5, msg6, msg7, msg8, msg9, msg10, msg11, msg12, msg13, msg14;

    @BeforeEach
    public void before() throws IOException, XmlProcessingException {
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);

        uploadPMode();
        addMessages();
    }

    private void addMessages() {

        before = dateUtil.fromString("2019-01-01T12:00:00Z");
        timeT = dateUtil.fromString("2020-01-01T12:00:00Z");
        after = dateUtil.fromString("2021-01-01T12:00:00Z");
        old = Date.from(before.toInstant().minusSeconds(60 * 60 * 24)); // one day older than "before"

        msg1 = messageDaoTestUtil.createUserMessageAndUserMessageLog("msg1-" + UUID.randomUUID(), timeT);
        msg2 = messageDaoTestUtil.createUserMessageAndUserMessageLog("msg2-" + randomUUID(), timeT);
        msg3 = messageDaoTestUtil.createUserMessageAndUserMessageLog("msg3-" + UUID.randomUUID(), old);

        msg4 = messageDaoTestUtil.createUserMessageAndUserMessageLog(testDate, Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant()), MSHRole.RECEIVING, MessageStatus.NOT_FOUND, true, MPC, new Date());

        msg5 = messageDaoTestUtil.createUserMessageAndUserMessageLog(deletedNoProperties, timeT, MSHRole.SENDING, MessageStatus.DELETED, false, MPC, new Date());
        msg6 = messageDaoTestUtil.createUserMessageAndUserMessageLog(receivedNoProperties, timeT, MSHRole.SENDING, RECEIVED, false, MPC, new Date());
        msg7 = messageDaoTestUtil.createUserMessageAndUserMessageLog(downloadedNoProperties, timeT, MSHRole.SENDING, MessageStatus.DOWNLOADED, false, MPC, new Date());
        msg8 = messageDaoTestUtil.createUserMessageAndUserMessageLog(waitingForRetryNoProperties, timeT, MSHRole.SENDING, MessageStatus.WAITING_FOR_RETRY, false, MPC, new Date());
        msg9 = messageDaoTestUtil.createUserMessageAndUserMessageLog(sendFailureNoProperties, timeT, MSHRole.SENDING, MessageStatus.SEND_FAILURE, false, MPC, new Date());
        msg10 = messageDaoTestUtil.createUserMessageAndUserMessageLog(deletedWithProperties, timeT, MSHRole.SENDING, MessageStatus.DELETED, "sender1", "recipient1");
        msg11 = messageDaoTestUtil.createUserMessageAndUserMessageLog(receivedWithProperties, timeT, MSHRole.SENDING, RECEIVED, "sender1", "recipient1");
        msg12 = messageDaoTestUtil.createUserMessageAndUserMessageLog(downloadedWithProperties, timeT, MSHRole.SENDING, MessageStatus.DOWNLOADED, "sender1", "recipient1");
        msg13 = messageDaoTestUtil.createUserMessageAndUserMessageLog(waitingForRetryWithProperties, timeT, MSHRole.SENDING, MessageStatus.WAITING_FOR_RETRY, "sender1", "recipient1");
        msg14 = messageDaoTestUtil.createUserMessageAndUserMessageLog(sendFailureWithProperties, timeT, MSHRole.SENDING, MessageStatus.SEND_FAILURE, "sender1", "recipient1");
    }

    @AfterEach
    void tearDown() {
        messageDaoTestUtil.deleteMessages(Longs.asList(msg1.getEntityId(),
                msg2.getEntityId(),
                msg3.getEntityId(),
                msg4.getEntityId(),
                msg5.getEntityId(),
                msg6.getEntityId(),
                msg7.getEntityId(),
                msg8.getEntityId(),
                msg9.getEntityId(),
                msg10.getEntityId(),
                msg11.getEntityId(),
                msg12.getEntityId(),
                msg13.getEntityId(),
                msg14.getEntityId()));
    }

    @Test
    public void testPartInfoWhenSend() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        final String messageId = messageSubmitter.submit(submission, "mybackend");

        final UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(messageId);
        assertNotNull(userMessageLog);

        List<PartInfo> partInfos = partInfoDao.findPartInfoByUserMessageEntityId(userMessageLog.getEntityId());
        assertEquals(1, partInfos.size());
        Set<PartProperty> partProperties = partInfos.get(0).getPartProperties();
        assertEquals(2, partProperties.size());
        List<PartProperty> partPropertiesList = new ArrayList<>(partProperties);
        assertEquals(MIME_TYPE, partPropertiesList.get(0).getName());
        assertEquals(COMPRESSION_PROPERTY_KEY, partPropertiesList.get(1).getName());
    }

    @Test
    public void findUserMessageById() throws Exception {

        itTestsService.receiveMessage("msg1");

        final UserMessageLog userMessageLog = userMessageLogDao.findByMessageId("msg1");
        List<PartInfo> partInfos = partInfoDao.findPartInfoByUserMessageEntityId(userMessageLog.getEntityId());
        assertEquals(1, partInfos.size());
        Set<PartProperty> partProperties = partInfos.get(0).getPartProperties();
        assertEquals(2, partProperties.size());
        List<PartProperty> partPropertiesList = new ArrayList<>(partProperties);
        PartProperty partProperty1 = partPropertiesList.get(0);
        assertEquals("description", partProperty1.getName());
        PartProperty partProperty2 = partPropertiesList.get(1);
        assertEquals(MIME_TYPE, partProperty2.getName());

        messageDaoTestUtil.deleteMessages(Longs.asList(userMessageLog.getEntityId()));
    }

}
