package eu.domibus.core.message.nonrepudiation;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.SignalMessage;
import eu.domibus.api.model.UserMessage;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.message.signal.SignalMessageDao;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;
import java.util.List;

/**
 * @author François Gautier
 * @since 5.0
 */
public class SignalMessageRawServiceIT extends AbstractTomcatTestIT {

    public static final String RAW_XML = "TEST";
    private static final String MESSAGE_ID = "msg1";

    @Autowired
    private SignalMessageRawService signalMessageRawService;

    @Autowired
    private MessageDaoTestUtil messageDaoTestUtil;
    @Autowired
    private SignalMessageDao signalMessageDao;
    @Autowired
    protected SignalMessageRawEnvelopeDao signalMessageRawEnvelopeDao;

    /**
     * Cleanup by message id, raw envelope first, in one transaction, as in
     * SaveRawEnvelopeInterceptorTestIT.
     */
    @AfterEach
    public void deleteOwnMessage() {
        UserMessage persisted = userMessageDao.findByMessageId(MESSAGE_ID);
        if (persisted == null) {
            return;
        }
        List<Long> ownIds = List.of(persisted.getEntityId());
        executeInTransaction(() -> {
            signalMessageRawEnvelopeDao.deleteMessages(ownIds);
            messageDaoTestUtil.deleteMessages(ownIds);
        });
    }

    @Test
    public void SignalFoundNoRaw() {
        messageDaoTestUtil.createSignalMessageLog(MESSAGE_ID, new Date());
        SignalMessage msg1 = signalMessageDao.findByUserMessageIdWithUserMessage("msg1", MSHRole.SENDING);

        signalMessageRawService.saveSignalMessageRawService(RAW_XML, msg1.getEntityId());

        Assertions.assertEquals(RAW_XML, signalMessageRawEnvelopeDao.findSignalMessageByUserMessageId("msg1", MSHRole.SENDING).getRawXmlMessage());
    }
}
