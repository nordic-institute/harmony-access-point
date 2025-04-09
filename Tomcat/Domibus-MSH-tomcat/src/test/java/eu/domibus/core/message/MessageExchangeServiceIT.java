package eu.domibus.core.message;

import com.google.common.primitives.Longs;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.*;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.nonrepudiation.NonRepudiationService;
import eu.domibus.core.message.nonrepudiation.UserMessageRawEnvelopeDao;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.messaging.XmlProcessingException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class MessageExchangeServiceIT extends AbstractTomcatTestIT {

    public static final String MSG_ID = "msg1";
    @Autowired
    MessagesLogServiceImpl messagesLogService;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    MessageExchangeService messageExchangeService;

    @Autowired
    protected NonRepudiationService nonRepudiationService;

    @Autowired
    PullMessageService pullMessageService;

    @Autowired
    UserMessageRawEnvelopeDao userMessageRawEnvelopeDao;
    private List<Long> listMessage;

    @BeforeEach
    public void before() throws XmlProcessingException, IOException {
        uploadPMode(SERVICE_PORT);
        listMessage = new ArrayList<>();
    }

    @AfterEach
    void tearDown() {
        messageDaoTestUtil.deleteMessages(listMessage);
    }

    @Test
    public void findUserMessageById() {

        String testXMLEnvelope = "testXMLEnvelope";

        String msgId = MSG_ID + "findUserMessageById";
        UserMessageLog userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(msgId, new Date(), MSHRole.RECEIVING, MessageStatus.RECEIVED);
        listMessage.add(userMessageLog.getEntityId());
        nonRepudiationService.saveUserMessageRawEnvelope(testXMLEnvelope, userMessageLog.getEntityId());
        RawEnvelopeDto rawXmlByMessageId = userMessageRawEnvelopeDao.findRawXmlByMessageIdAndRole(msgId, MSHRole.RECEIVING);
        String rawXmlMessage = rawXmlByMessageId.getRawXmlMessage();
        Assertions.assertEquals(testXMLEnvelope, rawXmlMessage);

        UserMessageRaw byReference = messageDaoTestUtil.getUserMessageRaw(rawXmlByMessageId.getId());
        Assertions.assertArrayEquals(byReference.getRawXML(), testXMLEnvelope.getBytes(StandardCharsets.UTF_8));
        messageDaoTestUtil.deleteMessages(Longs.asList(userMessageLog.getEntityId()));

    }

    @Test
    public void getMessageStatus_PUSH() throws EbMS3Exception {

        UserMessageLog userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(MSG_ID + "getMessageStatus_PUSH", new Date(), MSHRole.SENDING, MessageStatus.SEND_FAILURE, false, true, "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC", new Date(), false);
        listMessage.add(userMessageLog.getEntityId());

        pModeProvider.findUserMessageExchangeContext(userMessageLog.getUserMessage(), MSHRole.SENDING, ProcessingType.PUSH);

        MessageStatusEntity messageStatus = messageExchangeService.getMessageStatusForProcessingType(ProcessingType.PUSH);

        Assertions.assertEquals(MessageStatus.SEND_ENQUEUED, messageStatus.getMessageStatus());
        messageDaoTestUtil.deleteMessages(Longs.asList(userMessageLog.getEntityId()));
    }

    @Test
    public void getMessageStatus_PULL() throws EbMS3Exception {

        UserMessageLog userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog(MSG_ID + "getMessageStatus_PULL", new Date(), MSHRole.SENDING, MessageStatus.SEND_FAILURE, false, true, "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull", new Date(), false);
        listMessage.add(userMessageLog.getEntityId());

        pModeProvider.findUserMessageExchangeContext(userMessageLog.getUserMessage(), MSHRole.SENDING, ProcessingType.PULL);

        MessageStatusEntity messageStatus = messageExchangeService.getMessageStatusForProcessingType(ProcessingType.PULL);

        Assertions.assertEquals(MessageStatus.READY_TO_PULL, messageStatus.getMessageStatus());
        messageDaoTestUtil.deleteMessages(Longs.asList(userMessageLog.getEntityId()));
    }

}
