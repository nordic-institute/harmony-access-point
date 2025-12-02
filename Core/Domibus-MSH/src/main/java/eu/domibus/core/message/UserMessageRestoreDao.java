package eu.domibus.core.message;

import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.core.message.resend.MessageResendEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;
import java.util.List;

@Repository
public class UserMessageRestoreDao extends BasicDao<MessageResendEntity> {

    private static final String MESSAGE_ENTITY_ID = "MESSAGE_ENTITY_ID";

    @Autowired
    protected DatabaseUtil databaseUtil;

    public UserMessageRestoreDao() {
        super(MessageResendEntity.class);
    }

    public List<Long> findAllMessagesToRestore(){
        return em.createNamedQuery("MessageResendEntity.findAllMessageIds", Long.class).getResultList();
    }

    @Transactional
    public void delete(final Long entityId) {
        Query query = em.createNamedQuery("MessageResendEntity.delete");
        query.setParameter(MESSAGE_ENTITY_ID, entityId);
        query.executeUpdate();
    }
}
