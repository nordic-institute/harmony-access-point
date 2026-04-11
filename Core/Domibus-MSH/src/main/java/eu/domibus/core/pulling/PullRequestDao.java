package eu.domibus.core.pulling;

import eu.domibus.common.JPAConstants;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

/**
 * @author Thomas Dussart
 * @since 5.0
 */

@Repository("pullRequestDAO")
public class PullRequestDao {

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;

    @Transactional(propagation = Propagation.REQUIRED)
    public void savePullRequest(PullRequest pullRequest) {
        em.persist(pullRequest);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deletePullRequest(String pullRequestUUID) {
        Query query = this.em.createNamedQuery("PullRequest.delete");
        query.setParameter("UUID",pullRequestUUID);
        query.executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public Long countPendingPullRequest() {
        final TypedQuery<Long> query = this.em.createNamedQuery("PullRequest.count", Long.class);
        return query.getSingleResult();
    }
}
