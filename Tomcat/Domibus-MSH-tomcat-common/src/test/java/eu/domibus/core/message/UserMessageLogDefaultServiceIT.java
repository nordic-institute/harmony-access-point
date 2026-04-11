package eu.domibus.core.message;

import com.google.common.primitives.Longs;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.common.MessageDaoTestUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;
import java.util.UUID;

public class UserMessageLogDefaultServiceIT extends AbstractTomcatTestIT {

    @Autowired
    UserMessageLogDefaultService userMessageLogDefaultService;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    private UserMessageLog userMessageLog;

    @BeforeEach
    public void setUp() throws Exception {
        userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog("UserMessageLogDefaultServiceIT-" + UUID.randomUUID(), new Date());
    }

    @AfterEach
    public void tearDown() throws Exception {
        messageDaoTestUtil.deleteMessages(Longs.asList(userMessageLog.getEntityId()));
    }

    @Test
    public void setWAITING_FOR_RECEIPT() {
        Assertions.assertEquals(MessageStatus.RECEIVED, userMessageLogDefaultService.getMessageStatus(userMessageLog.getEntityId()));

        userMessageLogDefaultService.updateUserMessageStatus(userMessageLog.getUserMessage(), userMessageLog, MessageStatus.WAITING_FOR_RECEIPT);
        userMessageLogDefaultService.update(userMessageLog);

        Assertions.assertEquals(MessageStatus.WAITING_FOR_RECEIPT, userMessageLogDefaultService.getMessageStatus(userMessageLog.getEntityId()));
    }

    @Test
    public void setFAILED() {
        Assertions.assertEquals(MessageStatus.RECEIVED, userMessageLogDefaultService.getMessageStatus(userMessageLog.getEntityId()));

        userMessageLogDefaultService.updateUserMessageStatus(userMessageLog.getUserMessage(), userMessageLog, MessageStatus.SEND_FAILURE);
        userMessageLogDefaultService.update(userMessageLog);

        Assertions.assertEquals(MessageStatus.SEND_FAILURE, userMessageLogDefaultService.getMessageStatus(userMessageLog.getEntityId()));
        UserMessageLog byId = userMessageLogDefaultService.findById(userMessageLog.getEntityId());
        Assertions.assertNull(byId.getDeleted());
        Assertions.assertNotNull(byId.getFailed());
    }
}
