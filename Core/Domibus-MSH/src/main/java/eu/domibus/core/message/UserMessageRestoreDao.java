package eu.domibus.core.message;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.core.message.resend.MessageResendEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MESSAGE_RESEND_INTERNAL_SCHEDULING_JOB_MAX_MESSAGE_COUNT;

@Repository
public class UserMessageRestoreDao extends BasicDao<MessageResendEntity> {

    private static final String MESSAGE_ENTITY_ID = "MESSAGE_ENTITY_ID";

    protected DatabaseUtil databaseUtil;

    protected DomibusPropertyProvider domibusPropertyProvider;

    // TODO IB test
    @Autowired
    public UserMessageRestoreDao(final DatabaseUtil databaseUtil,
                                 final DomibusPropertyProvider domibusPropertyProvider) {
        super(MessageResendEntity.class);
        this.databaseUtil = databaseUtil;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    public List<Long> getMessagesToRestore() {
        final int maxCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGE_RESEND_INTERNAL_SCHEDULING_JOB_MAX_MESSAGE_COUNT);
        return em.createNamedQuery("MessageResendEntity.findAllMessageIds", Long.class)
                .setMaxResults(maxCount)
                .getResultList();
    }

    @Transactional
    public void delete(final Long entityId) {
        Query query = em.createNamedQuery("MessageResendEntity.delete");
        query.setParameter(MESSAGE_ENTITY_ID, entityId);
        query.executeUpdate();
    }
}
