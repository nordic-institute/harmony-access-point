package eu.domibus.core.party;

import eu.domibus.common.model.configuration.Process;
import eu.domibus.common.model.configuration.*;
import eu.domibus.common.model.parties.*;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.PersistenceException;
import javax.persistence.Query;
import javax.persistence.TypedQuery;
import java.util.List;

@Repository
public class DynamicPartyDao extends BasicDao<DynamicParty> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicPartyDao.class);

    public DynamicPartyDao() {
        super(DynamicParty.class);
    }

    @Transactional
    public void deleteByName(String name) {
        Query query = em.createNamedQuery("DynamicParty.deleteByName");
        query.setParameter("NAME", name);
        query.executeUpdate();
    }

    @Transactional
    public List<DynamicParty> findDynamicParties() {
        final TypedQuery<DynamicParty> query = em.createNamedQuery("DynamicParty.findByName", DynamicParty.class);
        query.setParameter("NAME", null);

        List<DynamicParty> parties = query.getResultList();
        parties.forEach(party -> loadDynamicParty(party));
        return parties;
    }

    @Transactional
    public DynamicParty findDynamicParty(String partyName) {
        final TypedQuery<DynamicParty> query = em.createNamedQuery("DynamicParty.findByName", DynamicParty.class);
        query.setParameter("NAME", partyName);

        List<DynamicParty> parties = query.getResultList();
        if (parties.size() == 0) {
            LOG.debug("No dynamic party found with name [{}]", partyName);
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

    // new transaction intentionally so that we avoid silent rollback of broader encompassing transaction because of DataIntegrityViolationException
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistDynamicParty(Configuration configuration, Party party) {
        // check if the party already exists in the database: this can happen if the dynamic discovery was triggered due to the change of the endpoint
        DynamicParty dynamicParty = findDynamicParty(party.getName());
        if (dynamicParty != null) {
            LOG.info("Party [{}] already exists in the database. Updating.", party.getName());
            dynamicParty.getIdentifiers().clear();
//            dynamicParty.getInitiatorList().clear();
//            dynamicParty.getResponderList().clear();
        } else {
            LOG.info("Creating dynamic party [{}]", party.getName());
            dynamicParty = new DynamicParty();
        }
        dynamicParty.setEndpoint(party.getEndpoint());
        dynamicParty.setName(party.getName());
        dynamicParty.setUserName(party.getUserName());
        dynamicParty.setPassword(party.getPassword());
        dynamicParty.setDynamic(party.isDynamic());
        dynamicParty.setBusinessProcess(configuration.getBusinessProcesses().getEntityId());

        for (Identifier identifier : party.getIdentifiers()) {
            DynamicIdentifier dynamicIdentifier = new DynamicIdentifier();
            dynamicIdentifier.setPartyId(identifier.getPartyId());
            dynamicIdentifier.setPartyIdType(identifier.getPartyIdType().getEntityId());
            dynamicIdentifier.setPartyIdTypeValue(identifier.getPartyIdType().getValue());
            dynamicParty.getIdentifiers().add(dynamicIdentifier);
        }

        for (Process process : configuration.getBusinessProcesses().getProcesses()) {
            for (Party iParty : process.getInitiatorParties()) {
                if (iParty.getName().equals(party.getName())) {
                    DynamicInitiatorParty initiator = new DynamicInitiatorParty();
                    initiator.setProcess(process.getEntityId());
                    initiator.setParty(dynamicParty);
                    if(dynamicParty.getInitiatorList().stream().noneMatch(p -> p.getProcess().equals(initiator.getProcess()))) {
                        dynamicParty.getInitiatorList().add(initiator);
                    }
                }
            }
            for (Party rParty : process.getResponderParties()) {
                if (rParty.getName().equals(party.getName())) {
                    DynamicResponderParty responder = new DynamicResponderParty();
                    responder.setProcess(process.getEntityId());
                    responder.setParty(dynamicParty);
                    if(dynamicParty.getResponderList().stream().noneMatch(p -> p.getProcess().equals(responder.getProcess()))) {
                        dynamicParty.getResponderList().add(responder);
                    }
                }
            }
        }

        try {
            update(dynamicParty);
            // make sure the dynamic party is persisted before signaling other nodes (as they'll need to retrieve it from the db);
            // NOTE: Hibernate doesn't "know" that the DynamicParty entity and the Party entity both share the same
            // physical representation, but the underlying datasource knows.
            flush();
        } catch (PersistenceException | DataIntegrityViolationException e) {
            // ignore the exception only if the unique constraint was violated; throw in other cases
            if (e.getCause() instanceof ConstraintViolationException) {
                final String constraintName = ((ConstraintViolationException) e.getCause()).getConstraintName();

                // possible unique constraint names:
                // - test_domain1.uk_pm_party_name_INDEX_A (in h2)
                // - TB_PM_PARTY.UK_PM_PARTY_NAME (in mysql)
                // (TB_PM_PARTY_IDENTIFIER doesn't have a unique constraint for now)
                if (StringUtils.containsIgnoreCase(constraintName, ".UK")) {
                    LOG.warn("Could not persist party [{}] because it is already saved.", party.getName(), e);
                    return;
                }
            }

            throw e;
        }
    }
}
