package eu.domibus.core.clustering;

import eu.domibus.common.JPAConstants;
import eu.domibus.core.dao.BasicDao;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import jakarta.persistence.TypedQuery;
import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 4.0.1
 */
@Repository
public class CommandDao extends BasicDao<CommandEntity> {
    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;

    public CommandDao() {
        super(CommandEntity.class);
    }

    @Override
    public void delete(CommandEntity entity) {
        entity.getCommandProperties().clear();
        em.flush();
        super.delete(entity);
    }

    public List<CommandEntity> findCommandsByServerName(String serverName) {
        final TypedQuery<CommandEntity> namedQuery = em.createNamedQuery("CommandEntity.findByServerName", CommandEntity.class);
        namedQuery.setParameter("SERVER_NAME", serverName);
        return namedQuery.getResultList();
    }
}
