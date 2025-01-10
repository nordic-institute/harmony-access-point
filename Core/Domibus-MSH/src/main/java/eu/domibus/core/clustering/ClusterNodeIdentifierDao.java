package eu.domibus.core.clustering;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.common.JPAConstants;
import org.apache.commons.lang3.RandomUtils;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.PersistenceException;
import javax.persistence.TypedQuery;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
@Repository
public class ClusterNodeIdentifierDao {

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;

    public ClusterNodeIdentifierEntity findByNodeName(String nodeName) {
        final TypedQuery<ClusterNodeIdentifierEntity> namedQuery = em.createNamedQuery("ClusterNodeIdentifierEntity.findByNodeName",
                ClusterNodeIdentifierEntity.class);
        namedQuery.setParameter("NODE_NAME", nodeName);
        return namedQuery.getResultList().stream().findFirst().orElse(null);
    }

    public void create(final ClusterNodeIdentifierEntity entity) {
        em.persist(entity);
        em.flush();
    }

    public int getMaxId() {
        final TypedQuery<ClusterNodeIdentifierEntity> namedQuery = em.createNamedQuery("ClusterNodeIdentifierEntity.getMaxId",
                ClusterNodeIdentifierEntity.class);
        ClusterNodeIdentifierEntity res = namedQuery.getResultList().stream().findFirst().orElse(null);
        if (res == null) {
            return 0;
        }
        return res.getNodeId();
    }

    public void detach(ClusterNodeIdentifierEntity entity) {
        em.detach(entity);
    }

//    @Transactional(propagation = Propagation.REQUIRES_NEW)
//    public Integer tryCreate(ClusterNodeIdentifierEntity entity, int attemptNo) {
//        try {
//            int nodeId = getNewId();
//            entity.setNodeId(nodeId);
//            create(entity);
//            return nodeId;
//        } catch (PersistenceException | DataIntegrityViolationException ex) {
//            // ignore the exception only if the unique constraint was violated; throw in other cases
//            if (ex.getCause() instanceof ConstraintViolationException) {
//                final String constraintName = ((ConstraintViolationException) ex.getCause()).getConstraintName();
//                if (StringUtils.containsIgnoreCase(constraintName, ".UK_CLUSTER")) {
//                    if (attemptNo > 10) {
//                        throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not insert node id [" + entity.getNodeId() + "] for node [" + entity.getNodeName() + "] because it already exists. Giving up.", ex);
//                    }
////                    LOG.info("Could not insert node id [{}] for node [{}] because it already exists. Retrying [{}] time.", entity.getNodeId(), entity.getNodeName(), attemptNo + 1, ex);
//                    detach(entity);
//                    return tryCreate(entity, attemptNo + 1);
//                }
//            }
//            throw ex;
//        }
//    }
//
//    private int getNewId() {
////        return clusterNodeIdentifierDao.getMaxId() + 1;
//        double max = Math.pow(2, 4);
//        return RandomUtils.nextInt(0, (int) max);
//    }
}
