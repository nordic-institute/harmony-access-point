package eu.domibus.core.message.retention;

import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.common.JPAConstants;
import eu.domibus.core.message.PartInfoDao;
import eu.domibus.core.message.UserMessageLogDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Service
public class MessageRetentionDefaultServiceTestHelper {

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;

    @Autowired
    private UserMessageLogDao userMessageLogDao;

    @Autowired
    private PartInfoDao partInfoDao;

    @Transactional
    public void assertPayloadDeleted(String messageId) {
        UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(messageId);
        em.refresh(userMessageLog);
        assertEquals(MessageStatus.DELETED, userMessageLog.getMessageStatus(),"Expecting change of status of message");
        long entityId = userMessageLog.getEntityId();
        List<PartInfo> partInfoList = partInfoDao.findPartInfoByUserMessageEntityId(entityId);
        partInfoList.forEach(partInfo -> {
            em.refresh(partInfo);
            assertNull(partInfo.getBinaryData(), "Expecting payload to be deleted");
        });
    }
}
