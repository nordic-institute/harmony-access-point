package eu.domibus.core.message;

import eu.domibus.core.dao.BasicDao;
import eu.domibus.core.message.resend.MessageResendEntity;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;
import java.util.List;

@Repository
public class UserMessageRestoreDao extends BasicDao<MessageResendEntity> {

    private static final String ENTITY_ID = "ENTITY_ID";

    public UserMessageRestoreDao() {
        super(MessageResendEntity.class);
    }

    public List<Long>  findAllMessagesToRestore(){
        return em.createNamedQuery("MessageResendEntity.findAllMessageIds", Long.class).getResultList();
    }

    // TODO IB 1 test this
    @Transactional
    public void delete(final Long entityId) {
        Query query = em.createNamedQuery("MessageResendEntity.delete");
        query.setParameter(ENTITY_ID, entityId);
        query.executeUpdate();
    }
}
