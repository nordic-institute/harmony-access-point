
package eu.domibus.core.pmode;


import eu.domibus.common.model.configuration.Process;
import eu.domibus.common.model.configuration.*;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.Query;
import javax.persistence.TypedQuery;
import java.util.List;
import java.util.Random;

/**
 * @author Christian Koch, Stefan Mueller
 */
@Repository
public class ConfigurationDAO extends BasicDao<Configuration> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ConfigurationDAO.class);

    public ConfigurationDAO() {
        super(Configuration.class);
    }

    @Transactional
    public boolean configurationExists() {
        final TypedQuery<Long> query = this.em.createNamedQuery("Configuration.count", Long.class);

        return query.getSingleResult() != 0;
    }

    public Configuration read() {
        final TypedQuery<Configuration> query = this.em.createNamedQuery("Configuration.getConfiguration", Configuration.class);
        return query.getSingleResult();
    }

    @Transactional
    public Configuration readEager() {
        final TypedQuery<Configuration> query = this.em.createNamedQuery("Configuration.getConfiguration", Configuration.class);

        final List<Configuration> configurationList = query.getResultList();
        if (CollectionUtils.isEmpty(configurationList)) {
            LOG.debug("PMode configuration not found");
            return null;
        }
        if (CollectionUtils.size(configurationList) > 1) {
            throw new ConfigurationException("Only one configuration is allowed");
        }

        final Configuration configuration = configurationList.get(0);

        for (final Mpc mpc : configuration.getMpcs()) {
            mpc.getName(); //This is just top avoid the compiler optimizing this away
        }
        final BusinessProcesses businessProcesses = configuration.getBusinessProcesses();

        for (final Process process : businessProcesses.getProcesses()) {
            process.getInitiatorParties().size();
            process.getInitiatorParties().stream().forEach(party -> party.getIdentifiers().size());

            process.getResponderParties().size();
            process.getResponderParties().stream().forEach(party -> party.getIdentifiers().size());

            process.getLegs().size();
            // change PersistentSet with HashSet
            process.detachParties();
        }

        businessProcesses.getRoles().size();

        businessProcesses.getProperties().size();
        businessProcesses.getSecurities().size();
        businessProcesses.getActions().size();
        if (businessProcesses.getPayloads() != null) {
            businessProcesses.getPayloads().size();
        }
        businessProcesses.getProcesses().size();
        businessProcesses.getParties().size();
        for (final Party p : businessProcesses.getParties()) {
            p.getIdentifiers().size();
        }

        businessProcesses.getAgreements().size();
        businessProcesses.getAs4ConfigReceptionAwareness().size();
        businessProcesses.getAs4Reliability().size();
        businessProcesses.getErrorHandlings().size();
        businessProcesses.getLegConfigurations().size();
        businessProcesses.getMepBindings().size();
        businessProcesses.getMeps().size();
        businessProcesses.getPartyIdTypes().size();

        if (businessProcesses.getPayloadProfiles() != null) {
            for (final PayloadProfile payloadProfile : businessProcesses.getPayloadProfiles()) {
                payloadProfile.getPayloads().size();
            }
        }
        for (final PropertySet propertySet : businessProcesses.getPropertySets()) {
            propertySet.getProperties().size();
        }
        businessProcesses.getRoles().size();
        businessProcesses.getServices().size();
        return configuration;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    //TODO: EDELIVERY-14161 PMode update instead of wipe
    public void updateConfiguration(final Configuration configuration) {
        if (this.configurationExists()) {
            Configuration entity = this.read();
            this.delete(entity);
            // we need this here because, when we add a party, after persisting, we call refresh,
            // which, in turn, calls readEager, which fails on unique constraint violation if we already had some parties in the table
            // because it seems that hibernate does not delete the existing parties before trying to insert the new ones
            flush();
        }
        this.create(configuration);
        flush();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void persist(Configuration configuration) {
        LOG.trace("Persisting configuration instance [{}]", configuration);

        // make sure an UPDATE statement will be generated even when only adding children(ex: party):
        configuration.setVersionSupport("v" + new Random().nextDouble());

        // we need to retrieve the updated 'version' value from the db, otherwise the optimistic locking will not triggerred:
        Configuration updatedConfiguration = em.merge(configuration);
        em.flush();
        configuration.setVersion(updatedConfiguration.getVersion());

        LOG.trace("Persisted configuration instance [{}]", configuration);
    }
}
