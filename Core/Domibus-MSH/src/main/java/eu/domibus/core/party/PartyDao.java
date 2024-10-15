package eu.domibus.core.party;

import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;

@Repository
public class PartyDao extends BasicDao<Party> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PartyDao.class);

    public PartyDao() {
        super(Party.class);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteByName(String name) {
        Query query = em.createNamedQuery("Party.deleteByName");
        query.setParameter("NAME", name);
        query.executeUpdate();
    }
}