package eu.domibus.core.message.dictionary;

import eu.domibus.api.model.MpcEntity;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.core.dao.BasicDao;
import jakarta.persistence.TypedQuery;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 5.0
 */
@Repository
public class MpcDao extends BasicDao<MpcEntity> {

    @Autowired
    protected DomainContextProvider domainProvider;

    public MpcDao() {
        super(MpcEntity.class);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public MpcEntity findOrCreateMpc(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }

        MpcEntity mpc = findMpc(value);
        if (mpc != null) {
            return mpc;
        }
        MpcEntity newMpc = new MpcEntity();
        newMpc.setValue(value);
        create(newMpc);
        return newMpc;
    }

    public MpcEntity findMpc(final String mpc) {
        final TypedQuery<MpcEntity> query = this.em.createNamedQuery("Mpc.findByValue", MpcEntity.class);
        query.setParameter("MPC", mpc);
        query.setParameter("DOMAIN", domainProvider.getCurrentDomain().getCode());
        List<MpcEntity> mpcs = query.getResultList();
        if(CollectionUtils.isEmpty(mpcs)) {
            return null;
        }
        return mpcs.getFirst();
    }

}
