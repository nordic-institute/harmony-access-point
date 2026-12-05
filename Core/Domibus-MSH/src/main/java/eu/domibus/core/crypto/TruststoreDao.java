package eu.domibus.core.crypto;

import eu.domibus.core.dao.BasicDao;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@Repository
public class TruststoreDao extends BasicDao<TruststoreEntity> {

    public TruststoreDao() {
        super(TruststoreEntity.class);
    }

    public TruststoreEntity findByNameSafely(String name) {
        TypedQuery<TruststoreEntity> q = em.createNamedQuery("Truststore.findByName", TruststoreEntity.class);
        q.setParameter("NAME", name);
        return DataAccessUtils.singleResult(q.getResultList());
    }

    public boolean existsWithName(String name) {
        Query q = em.createNamedQuery("Truststore.countByName", Long.class);
        q.setParameter("NAME", name);
        return (Long) q.getSingleResult() > 0;
    }

    @Transactional
    public void deleteByName(String name) {
        Query query = em.createNamedQuery("Truststore.deleteByName");
        query.setParameter("NAME", name);
        query.executeUpdate();
    }

}
