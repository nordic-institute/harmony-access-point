package eu.domibus.plugin.ws.message;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;


/**
 * @author Catalin Enache
 * @since 5.0
 */
@Service
public class WSMessageLogServiceImpl implements WSMessageLogService {

    @Autowired
    WSMessageLogDao wsMessageLogDao;


    @Override
    public void create(WSMessageLogEntity wsMessageLogEntity) {
        wsMessageLogDao.create(wsMessageLogEntity);
    }

    @Override
    public WSMessageLogEntity findByMessageId(String messageId) {
        return wsMessageLogDao.findByMessageId(messageId);
    }

    public WSMessageLogEntity findByMessageEntityId(Long messageEntityId) {
        return wsMessageLogDao.findByMessageEntityId(messageEntityId);
    }

    @Override
    public void delete(WSMessageLogEntity wsMessageLogEntity) {
        wsMessageLogDao.delete(wsMessageLogEntity);
    }

    @Override
    public int deleteByMessageId(String messageId) {
        return wsMessageLogDao.deleteByMessageId(messageId);
    }

    @Override
    public void deleteByMessageIds(Collection<String> messageIds) {
        wsMessageLogDao.deleteByMessageIds(messageIds);
    }

    @Override
    public List<WSMessageLogEntity> findAllWithFilter(String messageId, Long messageEntityId, String fromPartyId, String conversationId, String referenceMessageId, String originalSender, String finalRecipient, LocalDateTime receivedFrom, LocalDateTime receivedTo, int maxPendingMessagesRetrieveCount) {
        return wsMessageLogDao.findAllWithFilter(messageId, messageEntityId, fromPartyId, conversationId, referenceMessageId, originalSender,
                finalRecipient, receivedFrom, receivedTo, maxPendingMessagesRetrieveCount);
    }

}
