package eu.domibus.core.party;

import eu.domibus.common.model.configuration.BusinessProcesses;
import eu.domibus.common.model.configuration.PartyIdType;
import eu.domibus.common.model.parties.DynamicParty;
import eu.domibus.common.model.parties.DynamicPartyIdType;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;
import javax.persistence.TypedQuery;
import java.util.List;

@Repository
public class DynamicPartyDao extends BasicDao<DynamicParty> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicPartyDao.class);

    public DynamicPartyDao() {
        super(DynamicParty.class);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteByName(String name) {
        Query query = em.createNamedQuery("DynamicParty.deleteByName");
        query.setParameter("NAME", name);
        query.executeUpdate();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public List<DynamicParty> findDynamicParties() {
        final TypedQuery<DynamicParty> query = em.createNamedQuery("DynamicParty.findByName", DynamicParty.class);
        query.setParameter("NAME", null);

        List<DynamicParty> parties = query.getResultList();
        parties.forEach(party -> loadDynamicParty(party));
        return parties;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public DynamicParty findDynamicParty(String partyName) {
        final TypedQuery<DynamicParty> query = em.createNamedQuery("DynamicParty.findByName", DynamicParty.class);
        query.setParameter("NAME", partyName);

        List<DynamicParty> parties = query.getResultList();
        if (parties.size() == 0) {
            return null;
        }
        if (parties.size() > 1) {
            LOG.error("More than one dynamic party found with name [{}]: [{}]", partyName, parties);
        }
        return loadDynamicParty(parties.get(0));
    }

    private DynamicParty loadDynamicParty(DynamicParty dynamicParty) {
        dynamicParty.getInitiatorList().size();
        dynamicParty.getResponderList().size();
        dynamicParty.getIdentifiers().size();
        return dynamicParty;
    }

    @Override
    @Transactional
    public void flush() {
        super.flush();
    }

    @Transactional
    public void persistDynamicPartyIdType(BusinessProcesses businessProcesses, PartyIdType partyIdType) {
        DynamicPartyIdType dynamicPartyIdType = new DynamicPartyIdType();
        dynamicPartyIdType.setBusinessProcess(businessProcesses.getEntityId());
        dynamicPartyIdType.setName(partyIdType.getName());
        dynamicPartyIdType.setValue(partyIdType.getValue());
        em.persist(dynamicPartyIdType);

        // NOTE: make sure the partyIdType instance in the in-memory pmode has the entity id filled in
        partyIdType.setEntityId(dynamicPartyIdType.getEntityId());
    }
}
