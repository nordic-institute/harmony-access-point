package eu.domibus.core.party;

import eu.domibus.common.model.configuration.PartyIdType;
import eu.domibus.common.model.parties.DynamicParty;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;
import java.util.List;
import java.util.stream.Collectors;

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
        List<DynamicParty> parties = this.findAll().stream()
                .filter(dynamicParty -> BooleanUtils.isTrue(dynamicParty.isDynamic()))
                .collect(Collectors.toList());
        parties.forEach(party -> {
            party.getInitiatorList().size();
            party.getResponderList().size();
            party.getIdentifiers().size();
        });
        return parties;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public DynamicParty findDynamicParty(String partyName) {
        return this.findAll().stream()
                .filter(dynamicParty -> StringUtils.equalsIgnoreCase(dynamicParty.getName(), partyName))
                .findFirst().orElse(null);
    }

    @Override
    @Transactional
    public void flush() {
        super.flush();
    }

    @Transactional
    public void persistDynamicPartyIdType(PartyIdType partyIdType) {
        em.persist(partyIdType);
    }
}
